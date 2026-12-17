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
package org.neodymium.ai.pipeline.steps;

import com.codeborne.selenide.Condition;
import com.codeborne.selenide.SelenideElement;
import com.codeborne.selenide.ex.ElementNotFound;
import com.codeborne.selenide.impl.Alias;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonObject;
import com.xceptance.neodymium.ai.console.InteractiveConsoleEngine;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.client.ChatMessage;
import org.neodymium.ai.client.ChatMessage.Role;
import org.neodymium.ai.client.LlmRegistry;
import org.neodymium.ai.client.LlmRequest;
import org.neodymium.ai.client.LlmResponse;
import org.neodymium.ai.client.MockLlmProvider;
import org.neodymium.ai.client.SutAttachment;
import org.neodymium.ai.client.TokenUsage;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.event.ExecutionEventBus;
import org.neodymium.ai.event.InteractiveConsoleListener;
import org.neodymium.ai.event.structural.ActionExecutedEvent;
import org.neodymium.ai.event.structural.StateCapturedEvent;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.executor.MockTargetExecutor;
import org.neodymium.ai.executor.TargetExecutor;
import org.neodymium.ai.executor.selenide.BrowserSutState;
import org.neodymium.ai.executor.selenide.HoverStateManager;
import org.neodymium.ai.model.ContextLevel;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.prompt.LlmSanitizerHelper;
import org.neodymium.ai.prompt.SanitizedPayload;
import org.neodymium.ai.tool.guard.CompositeToolInterceptor;
import org.neodymium.ai.tool.guard.InterceptionVerdict;
import org.neodymium.ai.tool.guard.NavigationProvenanceInterceptor;
import org.neodymium.ai.tool.guard.ToolCallPlaceholderGuard;
import org.neodymium.ai.tool.guard.ToolInterceptor;
import org.neodymium.ai.pipeline.AgentThrashingException;
import org.neodymium.ai.pipeline.ConclusiveFailureException;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.pipeline.InvalidAgentResponseException;
import org.neodymium.ai.pipeline.PipelineException;
import org.neodymium.ai.pipeline.StepStats;
import org.neodymium.ai.pipeline.StepTimeoutExceededException;
import org.neodymium.ai.pipeline.StepTurnLimitExceededException;
import org.neodymium.ai.pipeline.TokenBudgetExceededException;
import org.neodymium.ai.tool.AiTool;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolContext;
import org.neodymium.ai.tool.ToolDefinition;
import org.neodymium.ai.tool.ToolRegistry;
import org.neodymium.ai.tool.ToolResult;
import org.neodymium.ai.executor.selenide.frame.FrameContextManager;
import org.neodymium.ai.tool.browser.BrowserToolProvider;
import org.neodymium.ai.tool.guard.QualityJudgeToolInterceptor;
import org.openqa.selenium.NoSuchFrameException;
import org.openqa.selenium.NoSuchSessionException;
import org.openqa.selenium.NoSuchWindowException;
import org.openqa.selenium.UnhandledAlertException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.WebElement;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import org.neodymium.ai.client.ReasoningEffort;
import org.neodymium.ai.config.AiConfiguration;

/**
 * Unit tests validating {@link AgentToolLoopStep} execution, dynamic intent-based scoping,
 * and all six explicit stop criteria.
 *
 * @author AI-generated: Gemini 3.7 Flash
 * @author Xceptance GmbH 2026
 */
public class AgentToolLoopStepTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ToolRegistry registry;

    private ExecutionContext context;

    @BeforeEach
    public void setUp()
    {
        this.registry = new ToolRegistry();
        this.context = new ExecutionContext(null);
    }

    @Test
    public void testStopCriterion1GoalAccomplished() throws Exception
    {
        // Register mock custom tool
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_click", "Clicks mock target", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Clicked target");
            }
        });

        // Register complete_step tool
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Goal reached");
            }
        });

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("{\"thought\":\"clicking element\",\"tool_call\":{\"name\":\"mock_click\",\"arguments\":{}}}", new TokenUsage(10, 10, 20), "mock");
            }
            return new LlmResponse("{\"thought\":\"finished\",\"tool_call\":{\"name\":\"complete_step\",\"arguments\":{\"summary\":\"Clicked and verified\"}}}", new TokenUsage(10, 10, 20), "mock");
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click the button");

        step.execute(this.context);

        Assertions.assertEquals("Clicked and verified", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        final List<?> calls = (List<?>) this.context.getTransientData().get(AgentToolLoopStep.KEY_EXECUTED_TOOL_CALLS);
        Assertions.assertNotNull(calls);
        Assertions.assertEquals(1, calls.size());
    }

    @Test
    public void testStopCriterion2AssertionFailureFailsImmediately()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_something", "Asserts condition", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                throw new AssertionError("Text 'Cart (1)' was not found on page");
            }
        });

        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse("{\"thought\":\"asserting cart count\",\"tool_call\":{\"name\":\"assert_something\",\"arguments\":{}}}", new TokenUsage(10, 10, 20), "mock");

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);

        final AssertionError thrown = Assertions.assertThrows(AssertionError.class, () -> step.execute(this.context));
        Assertions.assertTrue(thrown.getMessage().contains("Text 'Cart (1)' was not found"));
    }

    @Test
    public void testStopCriterion3ThrashingBreakerAbortsAfterThreeIdenticalCalls()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("repeated_action", "Does something repeatedly", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Repeated outcome");
            }
        });

        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse("{\"thought\":\"retrying same call\",\"tool_call\":{\"name\":\"repeated_action\",\"arguments\":{\"id\":\"item-1\"}}}", new TokenUsage(10, 10, 20), "mock");

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);

        final AgentThrashingException thrown = Assertions.assertThrows(AgentThrashingException.class, () -> step.execute(this.context));
        Assertions.assertEquals("repeated_action", thrown.getToolName());
        Assertions.assertEquals(3, thrown.getConsecutiveCalls());
    }

    @Test
    public void testStopCriterion4TokenBudgetLimitPropagates()
    {
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            throw new TokenBudgetExceededException(TokenBudgetExceededException.BudgetType.INPUT, 5000, 4000);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);

        final TokenBudgetExceededException thrown = Assertions.assertThrows(TokenBudgetExceededException.class, () -> step.execute(this.context));
        Assertions.assertEquals(5000, thrown.getConsumedTokens());
        Assertions.assertEquals(4000, thrown.getBudgetLimit());
    }

    @Test
    public void testTokenBudgetExceededInCompoundStepPartitionsExecutedActionsAndSetsDurations() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_fill", "Fills input", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Filled input");
            }
        });

        final PlaybookStep parent = new PlaybookStep("Locate promo code input:");
        parent.setStartTimeMs(System.currentTimeMillis() - 100);
        final PlaybookStep sub1 = new PlaybookStep("Type FREEGIFT");
        final PlaybookStep sub2 = new PlaybookStep("Verify discount applied");
        parent.setSubSteps(List.of(sub1, sub2));
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, parent);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Locate promo code input");
        this.context.getTransientData().put(ExecutionContext.KEY_INTERNAL_MILESTONES, List.of("Type FREEGIFT", "Verify discount applied"));

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("{\"thought\":\"typing\",\"tool_call\":{\"name\":\"browser_fill\",\"arguments\":{\"selector\":\"#promo\",\"text\":\"FREEGIFT\"}}}", new TokenUsage(10, 10, 20), "mock");
            }
            throw new TokenBudgetExceededException(TokenBudgetExceededException.BudgetType.TOTAL, 105000, 100000);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        Assertions.assertThrows(TokenBudgetExceededException.class, () -> step.execute(this.context));

        // Verify that despite the TokenBudgetExceededException, actions remain on parent and durations were assigned
        Assertions.assertNotNull(parent.getActions());
        Assertions.assertEquals(1, parent.getActions().size());
        Assertions.assertEquals("TYPE", parent.getActions().get(0).getType());
        Assertions.assertNotNull(parent.getDurationMs());
        Assertions.assertTrue(parent.getDurationMs() > 0);
        Assertions.assertNotNull(sub1.getDurationMs());
        Assertions.assertTrue(sub1.getDurationMs() > 0);
        Assertions.assertNotNull(sub2.getDurationMs());
        Assertions.assertTrue(sub2.getDurationMs() > 0);
    }

    @Test
    public void testStopCriterion5TimeoutExceededThrowsPipelineException()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("slow_action", "Takes long time", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx) throws Exception
            {
                Thread.sleep(1200);
                return ToolResult.success(call.callId(), "Slow action done");
            }
        });

        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse("{\"thought\":\"calling slow action\",\"tool_call\":{\"name\":\"slow_action\",\"arguments\":{}}}", new TokenUsage(10, 10, 20), "mock");

        // Set timeout to 1 second
        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 1);

        final StepTimeoutExceededException thrown = Assertions.assertThrows(StepTimeoutExceededException.class, () -> step.execute(this.context));
        Assertions.assertEquals(1, thrown.getTimeoutSeconds());
        Assertions.assertTrue(thrown.getElapsedSeconds() >= 1);
    }

    @Test
    public void testStopCriterion5PlaybookStepCustomTimeoutOverridesDefaultTimeout()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("slow_action", "Takes long time", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx) throws Exception
            {
                Thread.sleep(1200);
                return ToolResult.success(call.callId(), "Slow action done");
            }
        });

        // First turn calls slow_action, second turn completes
        final AtomicInteger turnCounter = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turnCounter.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("{\"thought\":\"calling slow action\",\"tool_call\":{\"name\":\"slow_action\",\"arguments\":{}}}", new TokenUsage(10, 10, 20), "mock");
            }
            return new LlmResponse("{\"thought\":\"finished\",\"tool_call\":{\"name\":\"complete_step\",\"arguments\":{\"status\":\"SUCCESS\"}}}", new TokenUsage(10, 10, 20), "mock");
        };

        // Construct loop step with default timeout of 1 second
        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 1);

        // Without PlaybookStep override, this would fail in 1s.
        // With PlaybookStep custom timeout: 5s, it must succeed!
        final PlaybookStep pbStep = new PlaybookStep("Click rotate button (timeout: 5s)");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, pbStep);

        Assertions.assertDoesNotThrow(() -> step.execute(this.context));
    }

    @Test
    public void testStopCriterion5PlaybookStepCustomTimeoutExceededScalesSubStepsAndCeilDiv()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("slow_action", "Takes long time", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx) throws Exception
            {
                Thread.sleep(1200);
                return ToolResult.success(call.callId(), "Slow action done");
            }
        });

        final AtomicInteger counter = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse(String.format("{\"thought\":\"calling slow action\",\"tool_call\":{\"name\":\"slow_action\",\"arguments\":{\"step\":%d}}}",
                        counter.incrementAndGet()), new TokenUsage(10, 10, 20), "mock");

        // Construct loop step with default timeout of 60 seconds
        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 60);

        // Step has 1000ms custom timeout (1 second). Tool takes 1200ms -> should exceed 1s timeout
        final PlaybookStep pbStep = new PlaybookStep("Perform action (timeout: 1000ms)");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, pbStep);

        final StepTimeoutExceededException thrown = Assertions.assertThrows(StepTimeoutExceededException.class, () -> step.execute(this.context));
        Assertions.assertEquals(1, thrown.getTimeoutSeconds());

        // Test ceiling division & sub-step scaling: 1200ms (ceils to 2s) with 3 sub-steps -> effective timeout is 6s
        final PlaybookStep compoundStep = new PlaybookStep("Compound action (timeout: 1200ms)");
        compoundStep.getSubSteps().add(new PlaybookStep("Sub 1"));
        compoundStep.getSubSteps().add(new PlaybookStep("Sub 2"));
        compoundStep.getSubSteps().add(new PlaybookStep("Sub 3"));
        Assertions.assertEquals(1200L, compoundStep.getTimeoutMs());

        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, compoundStep);
        final StepTimeoutExceededException compoundThrown = Assertions.assertThrows(StepTimeoutExceededException.class, () ->
        {
            // Execute enough slow turns (6 turns * 1.2s = 7.2s > 6s) to exceed compound timeout
            step.execute(this.context);
        });
        Assertions.assertEquals(6, compoundThrown.getTimeoutSeconds());
    }

    @Test
    public void testStopCriterion6FatalEnvironmentFailureThrowsPipelineException()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("crashed_action", "Crashes browser", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                throw new WebDriverException("Session not found: browser disconnected");
            }
        });

        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse("{\"thought\":\"calling crashed action\",\"tool_call\":{\"name\":\"crashed_action\",\"arguments\":{}}}", new TokenUsage(10, 10, 20), "mock");

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);

        final PipelineException thrown = Assertions.assertThrows(PipelineException.class, () -> step.execute(this.context));
        Assertions.assertTrue(thrown.getMessage().contains("Fatal environment failure"));
        Assertions.assertTrue(thrown.getCause() instanceof WebDriverException);
    }

    @Test
    public void testNativeToolCallExecutionAndTurnContext() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_type", "Types text", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\",\"action\":\"type\",\"value\":\"admin\"}");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Finished");
            }
        });

        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Type username");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                // Turn 1: initial SYSTEM + USER messages
                Assertions.assertEquals(2, req.messages().size());
                Assertions.assertEquals(Role.SYSTEM, req.messages().get(0).role());
                Assertions.assertEquals(Role.USER, req.messages().get(1).role());
                Assertions.assertTrue(req.tools().stream().anyMatch(d -> "mock_type".equals(d.name())));

                // Return native ToolCall in LlmResponse
                final ToolCall call = new ToolCall("call-1", "mock_type", MAPPER.createObjectNode().put("value", "admin"));
                return new LlmResponse("Typing username admin", new TokenUsage(10, 10, 20), "mock", List.of(call));
            }
            else
            {
                // Turn 2: SYSTEM, USER, ASSISTANT, TOOL
                Assertions.assertEquals(4, req.messages().size());
                Assertions.assertEquals(Role.ASSISTANT, req.messages().get(2).role());
                Assertions.assertTrue(req.messages().get(2).hasToolCalls());
                Assertions.assertEquals("mock_type", req.messages().get(2).toolCalls().get(0).toolName());

                Assertions.assertEquals(Role.TOOL, req.messages().get(3).role());
                Assertions.assertEquals("call-1", req.messages().get(3).toolCallId());
                Assertions.assertTrue(req.messages().get(3).content().contains("\"status\":\"SUCCESS\""));

                // Return complete_step tool call
                final ToolCall completeCall = new ToolCall("call-2", "complete_step", MAPPER.createObjectNode().put("summary", "Finished typing"));
                return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock", List.of(completeCall));
            }
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Finished typing", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        final List<?> calls = (List<?>) this.context.getTransientData().get(AgentToolLoopStep.KEY_EXECUTED_TOOL_CALLS);
        Assertions.assertNotNull(calls);
        Assertions.assertEquals(1, calls.size());
    }

    @Test
    public void testTurnAwareZeroDomForNavigateIntent() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "open https://example.com");

        final AgentLoopLlmCaller caller = (req, ctx) -> {
            // Assert that Turn 1 User message contains zero DOM elements
            Assertions.assertEquals(2, req.messages().size());
            final String userContent = req.messages().get(1).content();
            Assertions.assertFalse(userContent.contains("### Current Page State & Interactive Elements:"));
            return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock", List.of(new ToolCall("c-1", "complete_step", MAPPER.createObjectNode().put("summary", "Navigated"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Navigated", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    @Test
    public void testTurnAwareDomLightForInteractiveIntent() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<button id='submit-btn'>Submit</button>", Collections.emptyList(), "DOM_LIGHT"));
        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click Submit");

        final AgentLoopLlmCaller caller = (req, ctx) -> {
            // Assert that Turn 1 User message contains DOM Light representation
            Assertions.assertEquals(2, req.messages().size());
            final String userContent = req.messages().get(1).content();
            Assertions.assertTrue(userContent.contains("### Current Page State & Interactive Elements:"));
            Assertions.assertTrue(userContent.contains("<button id='submit-btn'>Submit</button>"));
            return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock", List.of(new ToolCall("c-1", "complete_step", MAPPER.createObjectNode().put("summary", "Clicked"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Clicked", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    @Test
    public void testCompoundInstructionMilestonesTracking() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_type", "Types text", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Enter First Name and Last Name");
        this.context.getTransientData().put(ExecutionContext.KEY_INTERNAL_MILESTONES, List.of("Enter First Name", "Enter Last Name"));

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                // Verify milestones injected into user prompt
                final String firstMsg = req.messages().get(1).content();
                Assertions.assertTrue(firstMsg.contains("1. Enter First Name"));
                Assertions.assertTrue(firstMsg.contains("2. Enter Last Name"));

                // Turn 1: execute first milestone
                return new LlmResponse("Type first name", new TokenUsage(10, 10, 20), "mock", List.of(new ToolCall("c-1", "mock_type", MAPPER.createObjectNode().put("target", "#first"))));
            }
            else if (t == 2)
            {
                // Turn 2: execute second milestone
                return new LlmResponse("Type last name", new TokenUsage(10, 10, 20), "mock", List.of(new ToolCall("c-2", "mock_type", MAPPER.createObjectNode().put("target", "#last"))));
            }
            else
            {
                // Turn 3: complete step after both milestones executed
                return new LlmResponse("Complete now", new TokenUsage(10, 10, 20), "mock", List.of(new ToolCall("c-3", "complete_step", MAPPER.createObjectNode().put("summary", "Both entered"))));
            }
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Both entered", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        final List<?> calls = (List<?>) this.context.getTransientData().get(AgentToolLoopStep.KEY_EXECUTED_TOOL_CALLS);
        Assertions.assertNotNull(calls);
        Assertions.assertEquals(2, calls.size());
    }

    @Test
    public void testMilestonePrematureCompletionChallengedAndConfirmed() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_type", "Types text", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Enter First Name and Last Name");
        this.context.getTransientData().put(ExecutionContext.KEY_INTERNAL_MILESTONES, List.of("Enter First Name", "Enter Last Name"));

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                // Turn 1: execute first milestone
                return new LlmResponse("Type first name", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-1", "mock_type", MAPPER.createObjectNode().put("target", "#first"))));
            }
            else if (t == 2)
            {
                // Turn 2: prematurely complete step before second milestone
                return new LlmResponse("Complete early", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-2", "complete_step", MAPPER.createObjectNode().put("summary", "Done with first"))));
            }
            else
            {
                // Verify that Turn 3 received the rejection tool response
                final List<ChatMessage> messages = req.messages();
                final ChatMessage lastMsg = messages.get(messages.size() - 1);
                Assertions.assertTrue(lastMsg.content().contains("Cannot complete step yet: this compound instruction has 2 milestones"));

                // Turn 3: confirm completion consecutively
                return new LlmResponse("Confirm done", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-3", "complete_step", MAPPER.createObjectNode().put("summary", "Confirmed complete"))));
            }
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Confirmed complete", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        final List<?> calls = (List<?>) this.context.getTransientData().get(AgentToolLoopStep.KEY_EXECUTED_TOOL_CALLS);
        Assertions.assertNotNull(calls);
        Assertions.assertEquals(1, calls.size());
    }

    @Test
    public void testMilestonePrematureCompletionChallengedAndCompleted() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_type", "Types text", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Enter First Name and Last Name");
        this.context.getTransientData().put(ExecutionContext.KEY_INTERNAL_MILESTONES, List.of("Enter First Name", "Enter Last Name"));

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Type first name", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-1", "mock_type", MAPPER.createObjectNode().put("target", "#first"))));
            }
            else if (t == 2)
            {
                return new LlmResponse("Complete early", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-2", "complete_step", MAPPER.createObjectNode().put("summary", "Premature"))));
            }
            else if (t == 3)
            {
                // Challenge received, execute second milestone
                return new LlmResponse("Type last name", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-3", "mock_type", MAPPER.createObjectNode().put("target", "#last"))));
            }
            else
            {
                // Turn 4: complete after second milestone
                return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-4", "complete_step", MAPPER.createObjectNode().put("summary", "All done"))));
            }
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("All done", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        final List<?> calls = (List<?>) this.context.getTransientData().get(AgentToolLoopStep.KEY_EXECUTED_TOOL_CALLS);
        Assertions.assertNotNull(calls);
        Assertions.assertEquals(2, calls.size());
    }

    @Test
    public void testFormattedAgentCallLoggingWithThinkingAndMultiArgs() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_fill_form", "Fills form inputs", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\",\"message\":\"Form populated\"}");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Finished");
            }
        });

        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Fill customer form");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                final ObjectNode args = MAPPER.createObjectNode();
                args.put("firstName", "Mario");
                args.put("lastName", "Meier");
                args.put("email", "mario@example.com");
                return new LlmResponse("", new TokenUsage(120, 25, 145, 50), "gemini-3.7-flash",
                        List.of(new ToolCall("call-1", "mock_fill_form", args)),
                        "Form fields are visible at inputs #first, #last, #email. Invoking mock_fill_form.");
            }
            return new LlmResponse("Done", new TokenUsage(30, 5, 35, 10), "gemini-3.7-flash",
                    List.of(new ToolCall("call-2", "complete_step", MAPPER.createObjectNode().put("summary", "Form filled"))),
                    "All fields verified.");
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Form filled", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        final List<?> executed = (List<?>) this.context.getTransientData().get(AgentToolLoopStep.KEY_EXECUTED_TOOL_CALLS);
        Assertions.assertNotNull(executed);
        Assertions.assertEquals(1, executed.size());
    }

    @Test
    public void testFormattedAgentCallLoggingWithQueryDomAndInspect() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_query_dom", "Queries DOM", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                final ObjectNode res = MAPPER.createObjectNode();
                res.put("status", "SUCCESS");
                res.put("action", "query_dom");
                final var matches = res.putArray("matches");
                matches.addObject().put("selector", "h2#title").put("text", "Order Placed");
                matches.addObject().put("selector", "div#details").put("text", "Details text");
                return ToolResult.success(call.callId(), res.toString());
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_inspect", "Inspects element", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                final ObjectNode res = MAPPER.createObjectNode();
                res.put("status", "SUCCESS");
                res.put("target", "div#details");
                res.put("text", "Order Number: 12345\nTotal Paid: $27.58");
                return ToolResult.success(call.callId(), res.toString());
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_take_screenshot", "Captures screenshot", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                final ObjectNode res = MAPPER.createObjectNode();
                res.put("status", "SUCCESS");
                res.put("action", "screenshot");
                res.put("width", 1500);
                res.put("height", 857);
                res.put("sizeBytes", 49123);
                return ToolResult.success(call.callId(), res.toString());
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Finished");
            }
        });

        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Verify order placed and capture screenshot");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("", new TokenUsage(100, 20, 120, 40), "gemini-3.7-flash",
                        List.of(new ToolCall("call-1", "browser_query_dom", MAPPER.createObjectNode().put("text", "Order Placed"))),
                        "Searching for order confirmation in DOM");
            }
            if (t == 2)
            {
                return new LlmResponse("", new TokenUsage(110, 25, 135, 45), "gemini-3.7-flash",
                        List.of(new ToolCall("call-2", "browser_inspect", MAPPER.createObjectNode().put("selector", "div#details"))),
                        "Inspecting details element");
            }
            if (t == 3)
            {
                return new LlmResponse("", new TokenUsage(120, 30, 150, 50), "gemini-3.7-flash",
                        List.of(new ToolCall("call-3", "browser_take_screenshot", MAPPER.createObjectNode().put("fullPage", false))),
                        "Taking confirmation screenshot");
            }
            return new LlmResponse("Done", new TokenUsage(40, 10, 50, 15), "gemini-3.7-flash",
                    List.of(new ToolCall("call-4", "complete_step", MAPPER.createObjectNode().put("summary", "Order verified and captured"))),
                    "All assertions completed successfully");
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Order verified and captured", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        final List<?> executed = (List<?>) this.context.getTransientData().get(AgentToolLoopStep.KEY_EXECUTED_TOOL_CALLS);
        Assertions.assertNotNull(executed);
        Assertions.assertEquals(3, executed.size());
    }

    @Test
    public void testTurn1UsesPredictedContextLevel() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<div class='visual-layout'>Banner</div>", Collections.emptyList(), "DOM_VISUAL"));
        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.VISUAL);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Verify banner layout (visual)");

        final StepStats stats = new StepStats("Verify banner layout (visual)", System.currentTimeMillis());
        this.context.getTransientData().put("KEY_CURRENT_STEP_STATS", stats);

        final AgentLoopLlmCaller caller = (req, ctx) -> {
            Assertions.assertEquals(2, req.messages().size());
            final String userContent = req.messages().get(1).content();
            Assertions.assertTrue(userContent.contains("### Current Page State & Interactive Elements:"));
            Assertions.assertTrue(userContent.contains("<div class='visual-layout'>Banner</div>"));
            Assertions.assertTrue(userContent.contains("### Visual Inspection Directive:"));
            Assertions.assertTrue(req.messages().get(0).content().contains("5. VISUAL CHECKS:"));
            return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock", List.of(new ToolCall("c-1", "complete_step", MAPPER.createObjectNode().put("summary", "Banner layout verified"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Banner layout verified", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        Assertions.assertTrue(stats.getContextLevels().contains("VISUAL"));
    }

    @Test
    public void testVisualAssertionFiltersDomAndMutatingTools() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("Page URL: https://example.com\nPage Title: Test\n", Collections.emptyList(), "h1"));
        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.VISUAL);

        final PlaybookStep visualStep = new PlaybookStep("There is a green checkmark in the middle of the screen (visual).");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, visualStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "There is a green checkmark in the middle of the screen .");
        this.context.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", "There is a green checkmark in the middle of the screen (visual).");

        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final List<String> toolNames = req.tools().stream().map(ToolDefinition::name).toList();
            Assertions.assertTrue(toolNames.contains("complete_step"));
            Assertions.assertTrue(toolNames.contains("screenshot"));
            Assertions.assertTrue(toolNames.contains("inspect_visual"));
            Assertions.assertTrue(toolNames.contains("scroll"));
            Assertions.assertFalse(toolNames.contains("request_context"));

            // Must NOT contain mutating tools
            Assertions.assertFalse(toolNames.contains("click"));
            Assertions.assertFalse(toolNames.contains("fill"));
            Assertions.assertFalse(toolNames.contains("type"));
            Assertions.assertFalse(toolNames.contains("select"));
            Assertions.assertFalse(toolNames.contains("press_key"));
            Assertions.assertFalse(toolNames.contains("navigate"));

            // Must NOT contain DOM query / text matching tools
            Assertions.assertFalse(toolNames.contains("query_dom"));
            Assertions.assertFalse(toolNames.contains("assert_text"));
            Assertions.assertFalse(toolNames.contains("inspect"));
            Assertions.assertFalse(toolNames.contains("request_context"));

            final String userContent = req.messages().get(1).content();
            Assertions.assertTrue(userContent.contains("There is a green checkmark in the middle of the screen . (visual)"));
            Assertions.assertTrue(userContent.contains("### Visual Inspection Directive:"));

            return new LlmResponse("Verified", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("c-vis", "complete_step", MAPPER.createObjectNode().put("summary", "Green checkmark verified"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(null, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Green checkmark verified", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    @Test
    public void testVisualAssertionExcessiveScrollingTerminatesConclusively() throws Exception
    {
        final ObjectNode scrollSchema = MAPPER.createObjectNode();
        scrollSchema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("scroll", "Scrolls page", scrollSchema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });

        final PlaybookStep visualStep = new PlaybookStep("Verify footer banner (visual).");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, visualStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Verify footer banner .");
        this.context.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", "Verify footer banner (visual).");

        final AtomicInteger turnCounter = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turnCounter.incrementAndGet();
            return new LlmResponse("Scroll " + t, new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("c-scroll-" + t, "scroll", MAPPER.createObjectNode().put("yOffset", t * 100))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        final ConclusiveFailureException ex = Assertions.assertThrows(ConclusiveFailureException.class, () -> step.execute(this.context));
        Assertions.assertTrue(ex.getMessage().contains("Visual verification exceeded maximum scroll repositioning attempts"));
    }

    @Test
    public void testTurn1DomPrunedInSubsequentTurns() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_click", "Clicks element", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Clicked");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<button id='btn'>Click Me</button>", List.of(new SutAttachment("image/png", "screenshot", "dummyBase64")), "DOM_LIGHT"));
        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click button");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                // Turn 1 receives initial DOM and attachments
                final String userContent = req.messages().get(1).content();
                Assertions.assertTrue(userContent.contains("<button id='btn'>Click Me</button>"));
                Assertions.assertFalse(req.attachments().isEmpty());
                return new LlmResponse("", new TokenUsage(100, 20, 120), "mock",
                        List.of(new ToolCall("call-1", "mock_click", MAPPER.createObjectNode().put("selector", "#btn"))));
            }
            if (t == 2)
            {
                // Turn 2 MUST have pruned the expired DOM from the Turn 1 user message
                final String turn1MsgContent = req.messages().get(1).content();
                Assertions.assertFalse(turn1MsgContent.contains("<button id='btn'>Click Me</button>"),
                        "Turn 1 DOM must be pruned from conversation context on Turn 2!");
                Assertions.assertTrue(turn1MsgContent.contains("[Initial page state omitted after Turn 1 — use browser tools for current page state]"));
                Assertions.assertTrue(req.attachments().isEmpty(),
                        "Attachments must be cleared on Turn 2!");
                return new LlmResponse("Done", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-2", "complete_step", MAPPER.createObjectNode().put("summary", "Button clicked"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Button clicked", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        Assertions.assertEquals(2, turn.get());
    }

    @Test
    public void testTurn2PrunesDomOnVisualObservationTurnAndAllowsContextRequest() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_element_state", "Asserts state", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Visible");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<button id='country-btn'>🇺🇸</button>", List.of(new SutAttachment("image/png", "screenshot", "dummyBase64")), "DOM_LIGHT"));
        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Validate that United States as country is selected.");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                final String userContent = req.messages().get(1).content();
                Assertions.assertTrue(userContent.contains("<button id='country-btn'>🇺🇸</button>"));
                Assertions.assertFalse(req.attachments().isEmpty());
                return new LlmResponse("", new TokenUsage(100, 20, 120), "mock",
                        List.of(new ToolCall("call-1", "assert_element_state", MAPPER.createObjectNode().put("selector", "#country-btn"))));
            }
            if (t == 2)
            {
                // Turn 2 MUST prune the heavy Turn 1 DOM to save tokens
                final String turn1MsgContent = req.messages().get(1).content();
                Assertions.assertFalse(turn1MsgContent.contains("<button id='country-btn'>🇺🇸</button>"),
                        "Turn 1 DOM must be pruned on Turn 2 to prevent token explosion!");
                Assertions.assertTrue(turn1MsgContent.contains("[Initial page state omitted after Turn 1"),
                        "Turn 1 message must indicate DOM was omitted!");

                // Turn 2 latest message contains observation prompt advising request_context / query_dom
                final String turn2MsgContent = req.messages().get(req.messages().size() - 1).content();
                Assertions.assertTrue(turn2MsgContent.contains("request_context") || turn2MsgContent.contains("query_dom"),
                        "Turn 2 prompt must inform model it can request context if needed!");

                return new LlmResponse("Done", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-2", "complete_step", MAPPER.createObjectNode().put("summary", "Country verified"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Country verified", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        Assertions.assertEquals(2, turn.get());
    }

    @Test
    public void testTurn2ContextEscalationViaRequestContext() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_element_state", "Asserts state", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Visible");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("request_context", "Requests DOM", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.builder(call.callId(), ToolResult.Status.SUCCESS)
                        .withContent("{\"status\":\"SUCCESS\",\"level\":\"STANDARD\"}")
                        .withVariable("requestedContextLevel", "STANDARD")
                        .build();
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<button id='country-btn'>🇺🇸</button>", List.of(new SutAttachment("image/png", "screenshot", "dummyBase64")), "DOM_LIGHT"));
        executor.enqueueState(new BrowserSutState("<div id='full-cart'><span>Cart Total</span></div>", List.of(new SutAttachment("image/png", "screenshot", "dummyBase64_3")), "STANDARD"));
        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Validate that United States as country is selected.");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("", new TokenUsage(100, 20, 120), "mock",
                        List.of(new ToolCall("call-1", "assert_element_state", MAPPER.createObjectNode().put("selector", "#country-btn"))));
            }
            if (t == 2)
            {
                // In Turn 2, LLM asks for fresh DOM
                return new LlmResponse("", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-2", "request_context", MAPPER.createObjectNode().put("level", "STANDARD"))));
            }
            if (t == 3)
            {
                // In Turn 3, fresh DOM should be injected into the latest user message
                final String latestMsgContent = req.messages().get(req.messages().size() - 1).content();
                Assertions.assertTrue(latestMsgContent.contains("<div id='full-cart'><span>Cart Total</span></div>"),
                        "Turn 3 must contain fresh DOM after request_context was called!");
                return new LlmResponse("Done", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-3", "complete_step", MAPPER.createObjectNode().put("summary", "Cart verified with fresh DOM"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Cart verified with fresh DOM", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        Assertions.assertEquals(3, turn.get());
    }

    @Test
    public void testTurn2ReceivesLightweightObservationAndAttachmentFromTargetExecutor() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_click", "Clicks element", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Clicked");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        // Enqueue Turn 1 state: button with screenshot attachment
        executor.enqueueState(new BrowserSutState("<button id='btn'>Submit</button>", List.of(new SutAttachment("image/png", "screenshot", "turn1Base64")), "DOM_LIGHT"));
        // Enqueue Turn 2 state: confirmation page with zip code and fresh screenshot
        executor.enqueueState(new BrowserSutState("<div data-ai='zip'>Shipping Zip Code: 12345</div>", List.of(new SutAttachment("image/png", "screenshot", "turn2Base64")), "DOM_STANDARD"));

        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Submit order and check zip code");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                // Turn 1 receives initial DOM
                final String userContent = req.messages().get(1).content();
                Assertions.assertTrue(userContent.contains("<button id='btn'>Submit</button>"));
                Assertions.assertFalse(req.attachments().isEmpty());
                Assertions.assertEquals("turn1Base64", req.attachments().get(0).base64Data());
                return new LlmResponse("", new TokenUsage(100, 20, 120), "mock",
                        List.of(new ToolCall("call-1", "mock_click", MAPPER.createObjectNode().put("selector", "#btn"))));
            }
            if (t == 2)
            {
                // Turn 2 receives lightweight observation note and fresh attachment, and Turn 1 DOM is pruned
                final String turn1MsgContent = req.messages().get(1).content();
                Assertions.assertFalse(turn1MsgContent.contains("<button id='btn'>Submit</button>"),
                        "Turn 1 DOM must be pruned from conversation context on Turn 2!");
                Assertions.assertTrue(turn1MsgContent.contains("[Initial page state omitted after Turn 1 — use browser tools for current page state]"));

                // The conversation must have the new user message containing lightweight observation without full DOM dump
                final List<ChatMessage> messages = req.messages();
                final ChatMessage latestUserMsg = messages.get(messages.size() - 1);
                Assertions.assertEquals(Role.USER, latestUserMsg.role());
                Assertions.assertTrue(latestUserMsg.content().contains("Note: The requested action has been executed"),
                        "Turn 2 user message must contain lightweight post-action observation prompt!");
                Assertions.assertFalse(latestUserMsg.content().contains("Shipping Zip Code: 12345"),
                        "Turn 2 should omit expensive structural DOM in favor of lightweight observation!");

                Assertions.assertFalse(req.attachments().isEmpty());
                Assertions.assertEquals("turn2Base64", req.attachments().get(0).base64Data(),
                        "Turn 2 must receive fresh attachments from the latest SUT state!");

                return new LlmResponse("Done", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-2", "complete_step", MAPPER.createObjectNode().put("summary", "Order submitted and zip verified"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Order submitted and zip verified", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        Assertions.assertEquals(2, turn.get());
    }

    @Test
    public void testBrowserRequestContextEscalatesActiveLevel() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        BrowserToolProvider.registerBrowserTools(this.registry);

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<div id='lean'>Lean DOM</div>", Collections.emptyList(), "DOM_LIGHT"));
        executor.enqueueState(new BrowserSutState("<div id='rich'>Rich DOM with all computed styles</div>", Collections.emptyList(), "DOM_RICH"));

        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.LEAN);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Inspect complex DOM layout");

        final StepStats stats = new StepStats("Inspect complex DOM layout", System.currentTimeMillis());
        this.context.getTransientData().put("KEY_CURRENT_STEP_STATS", stats);

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("", new TokenUsage(100, 20, 120), "mock",
                        List.of(new ToolCall("call-ctx-1", "browser_request_context", MAPPER.createObjectNode().put("level", "RICH"))));
            }
            if (t == 2)
            {
                // On Turn 2, activeContextLevel must have escalated to RICH
                final ContextLevel activeLevel = (ContextLevel) this.context.getTransientData().get(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL);
                Assertions.assertEquals(ContextLevel.RICH, activeLevel, "ContextLevel must be escalated to RICH after browser_request_context");

                return new LlmResponse("Done", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-complete-2", "complete_step", MAPPER.createObjectNode().put("summary", "Rich context inspected"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Rich context inspected", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        Assertions.assertEquals(2, turn.get());
        Assertions.assertTrue(stats.getContextLevels().contains("RICH"), "StepStats must record the escalated RICH context level");
    }

    @Test
    public void testDefaultContextLevelIsLean() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<div data-ai='zip'>Shipping Zip Code: 12345</div>", Collections.emptyList(), "DOM_LEAN"));
        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Assert shipping zip code is 12345");

        final StepStats stats = new StepStats("Assert shipping zip code is 12345", System.currentTimeMillis());
        this.context.getTransientData().put("KEY_CURRENT_STEP_STATS", stats);

        final ContextLevel expectedDefault = AiConfiguration.getInstance().getContextLevel();
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final ContextLevel activeLevel = (ContextLevel) this.context.getTransientData().get(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL);
            Assertions.assertEquals(expectedDefault, activeLevel, "Default context level must match configured default");
            return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("c-1", "complete_step", MAPPER.createObjectNode().put("summary", "Zip verified"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Zip verified", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        Assertions.assertTrue(stats.getContextLevels().contains(expectedDefault.name()));
    }

    @Test
    public void testStepTurnLimitBreachThrowsException()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("loop_action", "Action that loops", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "OK");
            }
        });

        final AtomicInteger turnCounter = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turnCounter.incrementAndGet();
            return new LlmResponse("Action " + t, new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("c-" + t, "loop_action", MAPPER.createObjectNode().put("count", t))));
        };

        // maxTurns = 3
        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30, 3, 100_000);
        final StepTurnLimitExceededException thrown = Assertions.assertThrows(StepTurnLimitExceededException.class, () -> step.execute(this.context));
        Assertions.assertEquals(3, thrown.getMaxTurns());
        Assertions.assertEquals(4, thrown.getTurn());
    }

    @Test
    public void testStepTokenBudgetBreachThrowsException()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("token_action", "Consumes tokens", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "OK");
            }
        });

        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse("Heavy turn", new TokenUsage(600, 600, 1200), "mock",
                        List.of(new ToolCall("c-1", "token_action", MAPPER.createObjectNode())));

        // maxTokens = 1000
        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30, 15, 1000);
        final TokenBudgetExceededException thrown = Assertions.assertThrows(TokenBudgetExceededException.class, () -> step.execute(this.context));
        Assertions.assertEquals(TokenBudgetExceededException.BudgetType.TOTAL, thrown.getBudgetType());
        Assertions.assertEquals(1200, thrown.getConsumedTokens());
        Assertions.assertEquals(1000, thrown.getBudgetLimit());
    }

    @Test
    public void testStepTokenBudgetGraceAllowedForCompletingTurn() throws PipelineException
    {
        // 1100 tokens consumed vs 1000 limit (within 20% grace limit = 1200)
        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse("Finishing step", new TokenUsage(550, 550, 1100), "mock",
                        List.of(new ToolCall("c-1", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30, 15, 1000);
        Assertions.assertDoesNotThrow(() -> step.execute(this.context));
    }

    @Test
    public void testStepTokenBudgetGraceExceededEvenIfProposesCompletion()
    {
        // 1250 tokens consumed vs 1000 limit (> 20% grace limit = 1200)
        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse("Finishing step over grace", new TokenUsage(625, 625, 1250), "mock",
                        List.of(new ToolCall("c-1", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30, 15, 1000);
        final TokenBudgetExceededException thrown = Assertions.assertThrows(TokenBudgetExceededException.class, () -> step.execute(this.context));
        Assertions.assertEquals(TokenBudgetExceededException.BudgetType.TOTAL, thrown.getBudgetType());
        Assertions.assertEquals(1250, thrown.getConsumedTokens());
        Assertions.assertEquals(1000, thrown.getBudgetLimit());
    }

    @Test
    public void testStepTokenBudgetGraceEnforcedIfCompletingTurnFailsToComplete()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("failing_token_action", "Fails", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.error(call.callId(), "Action failed");
            }
        });

        // Proposes [failing_token_action, complete_step] with 1100 tokens (<= 1200 grace)
        // Since failing_token_action fails, coProposedComplete is not executed and turn loop finishes without completing step.
        // End-of-turn budget check must throw TokenBudgetExceededException.
        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse("Attempt action and finish", new TokenUsage(550, 550, 1100), "mock",
                        List.of(
                                new ToolCall("c-1", "failing_token_action", MAPPER.createObjectNode()),
                                new ToolCall("c-2", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))
                        ));

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30, 15, 1000);
        final TokenBudgetExceededException thrown = Assertions.assertThrows(TokenBudgetExceededException.class, () -> step.execute(this.context));
        Assertions.assertEquals(TokenBudgetExceededException.BudgetType.TOTAL, thrown.getBudgetType());
        Assertions.assertEquals(1100, thrown.getConsumedTokens());
        Assertions.assertEquals(1000, thrown.getBudgetLimit());
    }

    @Test
    public void testBatchedToolCallsTruncatedToSingleActionPerTurn() throws PipelineException
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final List<String> executed = new ArrayList<>();
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("batched_action_1", "First action", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executed.add("action_1");
                return ToolResult.success(call.callId(), "OK 1");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("batched_action_2", "Second action", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executed.add("action_2");
                return ToolResult.success(call.callId(), "OK 2");
            }
        });

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                // Model proposes 2 batched tool calls in turn 1
                return new LlmResponse("Batch propose", new TokenUsage(10, 10, 20), "mock",
                        List.of(
                                new ToolCall("c-1", "batched_action_1", MAPPER.createObjectNode()),
                                new ToolCall("c-2", "batched_action_2", MAPPER.createObjectNode())
                        ));
            }
            else
            {
                // Turn 2: complete step
                return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-3", "complete_step", MAPPER.createObjectNode().put("summary", "Finished"))));
            }
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        // Strict 1 tool call per turn: only batched_action_1 was executed; batched_action_2 was discarded
        Assertions.assertEquals(List.of("action_1"), executed);
        final List<?> calls = (List<?>) this.context.getTransientData().get(AgentToolLoopStep.KEY_EXECUTED_TOOL_CALLS);
        Assertions.assertNotNull(calls);
        Assertions.assertEquals(1, calls.size());
    }

    @Test
    public void testStepWarnsOnceOnMissingToolCallBeforeFailing() throws PipelineException
    {
        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                // Turn 1: text only, no tool call
                return new LlmResponse("I am thinking about what to do...", new TokenUsage(10, 10, 20), "mock");
            }
            else
            {
                // Turn 2: self-corrects after warning and calls complete_step
                return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-1", "complete_step", MAPPER.createObjectNode().put("summary", "Self-corrected"))));
            }
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals(2, turn.get());
        final String summary = (String) this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY);
        Assertions.assertEquals("Self-corrected", summary);
    }

    @Test
    public void testStepThrowsInvalidAgentResponseExceptionOnRepeatedMissingToolCalls()
    {
        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            return new LlmResponse("Turn " + t + ": still just rambling without tools.", new TokenUsage(10, 10, 20), "mock");
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);

        final InvalidAgentResponseException thrown = Assertions.assertThrows(
                InvalidAgentResponseException.class,
                () -> step.execute(this.context)
        );

        Assertions.assertEquals(2, turn.get());
        Assertions.assertEquals(2, thrown.getTurn());
        Assertions.assertTrue(thrown.getRawResponse().contains("Turn 2"));
    }

    @Test
    public void testTurn2ZeroDomNavigateDoesNotIncludeStructuralDom() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_navigate", "Navigates to URL", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\",\"action\":\"navigate\",\"url\":\"https://example.com\"}");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<div id='fullDom'>Huge DOM</div>", Collections.emptyList(), "DOM_STANDARD"));

        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Open https://example.com");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-nav", "browser_navigate", MAPPER.createObjectNode().put("url", "https://example.com"))));
            }
            if (t == 2)
            {
                final List<ChatMessage> messages = req.messages();
                final ChatMessage toolMsg = messages.get(messages.size() - 2);
                Assertions.assertEquals(Role.TOOL, toolMsg.role());
                Assertions.assertTrue(toolMsg.content().contains("\"status\":\"SUCCESS\""));

                final ChatMessage latestMsg = messages.get(messages.size() - 1);
                Assertions.assertEquals(Role.USER, latestMsg.role());
                Assertions.assertTrue(latestMsg.content().contains("Note: The requested action has been executed."));

                for (final ChatMessage msg : messages)
                {
                    if (msg.content() != null)
                    {
                        Assertions.assertFalse(msg.content().contains("Huge DOM"),
                                "Turn 2 for pure NAVIGATE must not include structural DOM tree!");
                        Assertions.assertFalse(msg.content().contains("=== Structural DOM Tree ==="),
                                "Turn 2 for pure NAVIGATE must not include structural DOM header!");
                    }
                }

                return new LlmResponse("Done", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-complete", "complete_step", MAPPER.createObjectNode().put("summary", "Opened site"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals(2, turn.get());
        Assertions.assertEquals("Opened site", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        Assertions.assertEquals(AiConfiguration.getInstance().getContextLevel(), this.context.getTransientData().get(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL));
    }

    @Test
    public void testTurn2CompoundMilestoneNavigateIncludesDom() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_navigate", "Navigates to URL", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\",\"action\":\"navigate\",\"url\":\"https://example.com\"}");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_click", "Clicks element", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\",\"action\":\"click\"}");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<div>Blank before nav</div>", Collections.emptyList(), "DOM_LIGHT"));
        executor.enqueueState(new BrowserSutState("<a id='login'>Login</a>", Collections.emptyList(), "DOM_LIGHT"));

        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Open https://example.com and click Login");
        this.context.getTransientData().put(ExecutionContext.KEY_INTERNAL_MILESTONES, List.of("Open https://example.com", "Click Login"));

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-nav", "browser_navigate", MAPPER.createObjectNode().put("url", "https://example.com"))));
            }
            if (t == 2)
            {
                final List<ChatMessage> messages = req.messages();
                final ChatMessage latestUserMsg = messages.get(messages.size() - 1);
                Assertions.assertEquals(Role.USER, latestUserMsg.role());
                Assertions.assertTrue(latestUserMsg.content().contains("<a id='login'>Login</a>"),
                        "Turn 2 for compound NAVIGATE with remaining milestones must include structural DOM!");
                Assertions.assertTrue(latestUserMsg.content().contains("### Compound Milestones To Complete:"));

                return new LlmResponse("", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-click", "mock_click", MAPPER.createObjectNode().put("selector", "#login"))));
            }
            if (t == 3)
            {
                return new LlmResponse("Done", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-complete", "complete_step", MAPPER.createObjectNode().put("summary", "Logged in"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals(3, turn.get());
        Assertions.assertEquals("Logged in", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    @Test
    public void testPolicyViolationThrowsAssertionErrorImmediately()
    {
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click checkout button");

        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse("{\"thought\":\"violating policy\",\"tool_call\":{\"name\":\"browser_click\",\"arguments\":{\"selector\":\"#checkout\"}}}",
                        new TokenUsage(10, 10, 20), "mock");

        final ToolInterceptor rejectingInterceptor = (call, ctx) -> InterceptionVerdict.reject(call.callId(), "Policy violation: Disallowed call");
        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, rejectingInterceptor, caller, 30);

        final AssertionError thrown = Assertions.assertThrows(AssertionError.class, () -> step.execute(this.context));
        Assertions.assertTrue(thrown.getMessage().contains("Policy violation"));
        Assertions.assertTrue(thrown.getMessage().contains("Disallowed call"));
    }

    @Test
    public void testRetryWithFeedbackInterceptorFeedsErrorResultWithoutThrowingAssertionError()
    {
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click icon button");

        final AtomicInteger turn = new AtomicInteger(0);

        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int currentTurn = turn.incrementAndGet();
            if (currentTurn == 1)
            {
                return new LlmResponse("{\"thought\":\"attempting click with soup selector\",\"tool_call\":{\"name\":\"browser_click\",\"arguments\":{\"selector\":\".css-soup:nth-child(2)\"}}}",
                        new TokenUsage(10, 10, 20), "mock");
            }
            else if (currentTurn == 2)
            {
                return new LlmResponse("{\"thought\":\"received marker recommendation, marking elements\",\"tool_call\":{\"name\":\"mark_elements\",\"arguments\":{}}}",
                        new TokenUsage(10, 10, 20), "mock");
            }
            else
            {
                return new LlmResponse("{\"thought\":\"clicking marker and completing step\",\"tool_calls\":[{\"name\":\"browser_click\",\"arguments\":{\"target\":\"marker:1\"}},{\"name\":\"complete_step\",\"arguments\":{\"summary\":\"Icon clicked successfully\"}}]}",
                        new TokenUsage(10, 10, 20), "mock");
            }
        };

        this.registry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("browser_click", "Click", MAPPER.createObjectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext toolContext)
            {
                return ToolResult.success(call.callId(), "Clicked: " + call.arguments().path("target").asText());
            }
        });

        this.registry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("mark_elements", "Mark Elements", MAPPER.createObjectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext toolContext)
            {
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\",\"markedCount\":5}");
            }
        });

        this.registry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("complete_step", "Complete", MAPPER.createObjectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext toolContext)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final ToolInterceptor feedbackInterceptor = (call, ctx) -> {
            final String sel = call.arguments().hasNonNull("selector") ? call.arguments().path("selector").asText() : call.arguments().path("target").asText();
            if ((".css-soup:nth-child(2)".equals(sel)) && ("browser_click".equals(call.toolName()) || "click".equals(call.toolName())))
            {
                return InterceptionVerdict.retryWithFeedback(call.callId(), "Proposed locator is fragile", "Invoke tool 'mark_elements'");
            }
            return InterceptionVerdict.allow("Allowed");
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, feedbackInterceptor, caller, 30);

        Assertions.assertDoesNotThrow(() -> step.execute(this.context));
        Assertions.assertEquals(3, turn.get());
        Assertions.assertEquals("Icon clicked successfully", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    @Test
    public void testExtractElementSignaturesNormalizesVolatileAttributes()
    {
        final String domText = """
                === Window: win_0 ===
                Page URL: https://example.com
                Page Title: Example Store

                <div class="product-grid">
                  <button id="cart-btn" class="utility-btn" data-ai="btn_123" frameId="win_0:main">View Cart</button>
                  <input name="q" placeholder="Search..." data-ai="input_456" />
                </div>
                """;

        final Set<String> signatures = AgentToolLoopStep.extractElementSignatures(domText);

        Assertions.assertTrue(signatures.contains("<div class=\"product-grid\">"));
        Assertions.assertTrue(signatures.contains("<button id=\"cart-btn\" class=\"utility-btn\">View Cart</button>"));
        Assertions.assertTrue(signatures.contains("<input name=\"q\" placeholder=\"Search...\" />"));
        Assertions.assertFalse(signatures.contains("=== Window: win_0 ==="));
        Assertions.assertFalse(signatures.contains("</div>"));
    }

    @Test
    public void testAnnotateNewElementsMarksInteractiveDelta()
    {
        final String turn1Dom = """
                <div class="product">
                  <button id="add-to-cart" class="btn">Add to Cart</button>
                </div>
                """;

        final Set<String> turn1Signatures = AgentToolLoopStep.extractElementSignatures(turn1Dom);

        final String turn2Dom = """
                <div class="product">
                  <button id="add-to-cart" class="btn">Add to Cart</button>
                  <div class="size-modal">
                    <button class="size-btn" data-ai="size_s">S</button>
                    <button class="size-btn" data-ai="size_m">M</button>
                  </div>
                </div>
                """;

        final String annotated = AgentToolLoopStep.annotateNewElements(turn2Dom, turn1Signatures);

        Assertions.assertTrue(annotated.contains("<button id=\"add-to-cart\" class=\"btn\">Add to Cart</button>"));
        Assertions.assertFalse(annotated.contains("*[NEW] <button id=\"add-to-cart\""));
        Assertions.assertTrue(annotated.contains("*[NEW] <button class=\"size-btn\" data-ai=\"size_s\">S</button>"));
        Assertions.assertTrue(annotated.contains("*[NEW] <button class=\"size-btn\" data-ai=\"size_m\">M</button>"));
        Assertions.assertTrue(annotated.contains("*[NEW] <div class=\"size-modal\">"));
    }

    @Test
    public void testAnnotateNewElementsReturnsOriginalWhenNoPreviousSignatures()
    {
        final String dom = "<button id=\"add-to-cart\">Add to Cart</button>";
        Assertions.assertEquals(dom, AgentToolLoopStep.annotateNewElements(dom, null));
        Assertions.assertEquals(dom, AgentToolLoopStep.annotateNewElements(dom, Collections.emptySet()));
    }

    @Test
    public void testCompoundInstructionExpandsTurnLimitDynamically() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_action", "Executes action", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        // Milestones: 2 milestones. Configured maxTurns = 2.
        // Effective max turns should be: 2 + (2 * 3) = 8.
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Compound step");
        this.context.getTransientData().put(ExecutionContext.KEY_INTERNAL_MILESTONES, List.of("Milestone 1", "Milestone 2"));

        final AtomicInteger turnCounter = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turnCounter.incrementAndGet();
            if (t < 4)
            {
                return new LlmResponse("Thinking", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-" + t, "mock_action", MAPPER.createObjectNode().put("step", t))));
            }
            return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("call-complete", "complete_step", MAPPER.createObjectNode().put("summary", "All done"))));
        };

        // If turn limit was fixed to 2, this would fail at turn 3.
        // With dynamic scaling for 2 milestones, effective limit is 8, so 4 turns succeed smoothly.
        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30, 2, 10_000);
        step.execute(this.context);

        Assertions.assertEquals(4, turnCounter.get());
        Assertions.assertEquals("All done", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    @Test
    public void testCompoundStepWithInteractiveMilestonesPreservesMutatingTools() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_type", "Types text", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Typed");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_click", "Clicks target", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Clicked");
            }
        });

        final PlaybookStep parent = new PlaybookStep("Locate promo code:");
        parent.getSubSteps().add(new PlaybookStep("clear its content"));
        parent.getSubSteps().add(new PlaybookStep("type 'FREEGIFT'"));
        parent.getSubSteps().add(new PlaybookStep("submit and assert bonus gift"));
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, parent);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, parent.getFullInstruction());

        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            Assertions.assertTrue(req.tools().stream().anyMatch(t -> "browser_click".equals(t.name())));
            Assertions.assertTrue(req.tools().stream().anyMatch(t -> "browser_type".equals(t.name())));
            return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                List.of(new ToolCall("call-c", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);
        Assertions.assertEquals("Done", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    @Test
    public void testTurn2ReceivesVisualAttachmentsAfterScreenshotTool() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_take_screenshot", "Captures screenshot", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.builder(call.callId(), ToolResult.Status.SUCCESS)
                        .withContent("{\"status\":\"SUCCESS\"}")
                        .withVariable("screenshotBase64", "data:image/png;base64,mockScreenshotBase64Data")
                        .build();
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<canvas id='myCanvas'></canvas>", Collections.emptyList(), "DOM_LIGHT"));
        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click canvas button");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                Assertions.assertTrue(req.attachments().isEmpty());
                return new LlmResponse("", new TokenUsage(100, 20, 120), "mock",
                        List.of(new ToolCall("call-1", "browser_take_screenshot", MAPPER.createObjectNode())));
            }
            if (t == 2)
            {
                Assertions.assertEquals(1, req.attachments().size());
                Assertions.assertEquals("mockScreenshotBase64Data", req.attachments().get(0).base64Data());
                Assertions.assertEquals(ContextLevel.VISUAL_LEAN, this.context.getTransientData().get(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL));
                return new LlmResponse("Done", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-2", "complete_step", MAPPER.createObjectNode().put("summary", "Verified"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Verified", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        Assertions.assertEquals(2, turn.get());
    }

    @Test
    public void testTurn2ReceivesCropAttachmentAndNoteAfterInspectVisualTool() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_inspect_visual", "Captures visual crop", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.builder(call.callId(), ToolResult.Status.SUCCESS)
                        .withContent("{\"status\":\"SUCCESS\",\"width\":400,\"height\":150}")
                        .withVariable("cropBase64", "data:image/png;base64,mockCropBase64Data")
                        .withVariable("cropSelector", "#myCanvas")
                        .withVariable("cropWidth", 400)
                        .withVariable("cropHeight", 150)
                        .build();
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<canvas id='myCanvas'></canvas>", Collections.emptyList(), "DOM_LIGHT"));
        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click button inside canvas");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                Assertions.assertTrue(req.attachments().isEmpty());
                return new LlmResponse("", new TokenUsage(100, 20, 120), "mock",
                        List.of(new ToolCall("call-1", "browser_inspect_visual", MAPPER.createObjectNode().put("selector", "#myCanvas"))));
            }
            if (t == 2)
            {
                Assertions.assertEquals(1, req.attachments().size());
                Assertions.assertEquals("mockCropBase64Data", req.attachments().get(0).base64Data());
                Assertions.assertEquals("crop_#myCanvas", req.attachments().get(0).filePath());
                final String userPrompt = req.messages().get(req.messages().size() - 1).content();
                Assertions.assertTrue(userPrompt.contains("Visual crop of element `#myCanvas`"));
                Assertions.assertTrue(userPrompt.contains("400x150px"));
                Assertions.assertTrue(userPrompt.contains("use `click` with `selector`: \"#myCanvas\""));
                Assertions.assertEquals(ContextLevel.VISUAL_LEAN, this.context.getTransientData().get(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL));
                return new LlmResponse("Done", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-2", "complete_step", MAPPER.createObjectNode().put("summary", "Canvas clicked"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Canvas clicked", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        Assertions.assertEquals(2, turn.get());
    }

    /**
     * Verifies that when a playbook step requires a full-page visual capture (e.g. via isFullPageVisualStep),
     * intermediate state refreshes across multi-turn tool loops invoke executor.captureState with isFullPage=true.
     */
    @Test
    public void testMultiTurnFullPageVisualStepPreservesFullPageCapture() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_inspect", "Inspects page", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Inspected");
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<div>initial</div>", Collections.emptyList(), "DOM_LIGHT"));
        executor.enqueueState(new BrowserSutState("<div>after tool</div>", Collections.emptyList(), "DOM_LIGHT"));

        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        final PlaybookStep playbookStep = new PlaybookStep("Verify checkmark on page (visual: full)");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, playbookStep.getInstruction());
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.VISUAL);

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("", new TokenUsage(100, 20, 120), "mock",
                        List.of(new ToolCall("call-1", "mock_inspect", MAPPER.createObjectNode())));
            }
            if (t == 2)
            {
                return new LlmResponse("Verified", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-2", "complete_step", MAPPER.createObjectNode().put("summary", "Checkmark confirmed"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals(2, turn.get());
        final List<Boolean> fullPageCaptures = executor.getCapturedFullPageFlags();
        Assertions.assertFalse(fullPageCaptures.isEmpty(), "captureState should have been called at least once between turns.");
        for (final boolean isFullPage : fullPageCaptures)
        {
            Assertions.assertTrue(isFullPage, "Every captured state in a full-page visual step turn must be full-page.");
        }
    }

    @Test
    public void testMultiFieldActionInstructionReceivesRefinedTurnPromptAndAllowsSequentialExecution() throws Exception
    {
        final ObjectNode fillSchema = MAPPER.createObjectNode();
        fillSchema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("fill", "Fills input field", fillSchema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Filled " + call.arguments().get("selector").asText());
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<input id='cardNumber'/><input id='cardExpiry'/><input id='cardCvv'/>",
                List.of(new SutAttachment("image/png", "screenshot", "turn1Base64")), "DOM_LIGHT"));
        executor.enqueueState(new BrowserSutState("<input id='cardNumber' value='4111 1111 1111 1111'/><input id='cardExpiry'/><input id='cardCvv'/>",
                List.of(new SutAttachment("image/png", "screenshot", "turn2Base64")), "DOM_LIGHT"));
        executor.enqueueState(new BrowserSutState("<input id='cardNumber' value='4111 1111 1111 1111'/><input id='cardExpiry' value='12/29'/><input id='cardCvv'/>",
                List.of(new SutAttachment("image/png", "screenshot", "turn3Base64")), "DOM_LIGHT"));
        executor.enqueueState(new BrowserSutState("<input id='cardNumber' value='4111 1111 1111 1111'/><input id='cardExpiry' value='12/29'/><input id='cardCvv' value='111'/>",
                List.of(new SutAttachment("image/png", "screenshot", "turn4Base64")), "DOM_LIGHT"));

        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        final String instruction = "Kartennummer ist '4111 1111 1111 1111', Ablaufdatum '12/29' und CVV ist '111'.";
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, instruction);

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                // Verify operating rule 4 in system prompt mentions completing all explicitly requested actions/fields
                final String systemPrompt = req.messages().get(0).content();
                Assertions.assertTrue(systemPrompt.contains("once all actions and field values explicitly requested by the instruction are executed, the step goal is completely satisfied"));

                return new LlmResponse("", new TokenUsage(100, 20, 120), "mock",
                        List.of(new ToolCall("call-1", "fill", MAPPER.createObjectNode()
                                .put("selector", "#cardNumber")
                                .put("text", "4111 1111 1111 1111"))));
            }
            if (t == 2)
            {
                // Verify turn 2 prompt contains the refined continuation guidance for multi-field instructions
                final List<ChatMessage> messages = req.messages();
                final ChatMessage latestUserMsg = messages.get(messages.size() - 1);
                Assertions.assertTrue(latestUserMsg.content().contains("If this was an action instruction and all actions/fields requested in the instruction have been executed, invoke 'complete_step' now"));
                Assertions.assertTrue(latestUserMsg.content().contains("If the instruction explicitly requested additional fields or actions that have not yet been executed, continue executing the remaining actions."));

                return new LlmResponse("", new TokenUsage(100, 20, 120), "mock",
                        List.of(new ToolCall("call-2", "fill", MAPPER.createObjectNode()
                                .put("selector", "#cardExpiry")
                                .put("text", "12/29"))));
            }
            if (t == 3)
            {
                return new LlmResponse("", new TokenUsage(100, 20, 120), "mock",
                        List.of(new ToolCall("call-3", "fill", MAPPER.createObjectNode()
                                .put("selector", "#cardCvv")
                                .put("text", "111"))));
            }
            if (t == 4)
            {
                return new LlmResponse("Done", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-4", "complete_step", MAPPER.createObjectNode().put("summary", "Payment details entered"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals(4, turn.get(), "Multi-field action instruction must be allowed to complete across turns without premature abort.");
        Assertions.assertEquals("Payment details entered", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    @Test
    public void testCohesiveFormInputBatchExecutesAllInputsInSingleTurn() throws Exception
    {
        final List<String> filledFields = new ArrayList<>();
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("fill", "Fills input", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                final String selector = call.arguments().path("selector").asText();
                final String text = call.arguments().path("text").asText();
                filledFields.add(selector + "=" + text);
                return ToolResult.success(call.callId(), "Filled " + selector);
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final PlaybookStep playbookStep = new PlaybookStep("Enter card details");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION,
                "Kartennummer ist '4111 1111 1111 1111', Ablaufdatum '12/29' und CVV ist '111'.");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                // Model proposes all 3 form fields + complete_step in Turn 1
                return new LlmResponse("Entering payment details", new TokenUsage(100, 20, 120), "mock",
                        List.of(
                                new ToolCall("call-1", "fill", MAPPER.createObjectNode()
                                        .put("selector", "#cardNumber")
                                        .put("text", "4111 1111 1111 1111")),
                                new ToolCall("call-2", "fill", MAPPER.createObjectNode()
                                        .put("selector", "#cardExpiry")
                                        .put("text", "12/29")),
                                new ToolCall("call-3", "fill", MAPPER.createObjectNode()
                                        .put("selector", "#cardCvv")
                                        .put("text", "111")),
                                new ToolCall("call-4", "complete_step", MAPPER.createObjectNode()
                                        .put("summary", "Payment details entered cohesively"))
                        ));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals(1, turn.get(), "Cohesive form input batch must complete in exactly 1 turn!");
        Assertions.assertEquals(List.of(
                "#cardNumber=4111 1111 1111 1111",
                "#cardExpiry=12/29",
                "#cardCvv=111"
        ), filledFields);
        Assertions.assertEquals("Payment details entered cohesively",
                this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));

        // PlaybookStep should record all 3 form actions and tool calls (excluding complete_step)
        Assertions.assertEquals(3, playbookStep.getActions().size());
        Assertions.assertEquals(3, playbookStep.getToolCalls().size());
        Assertions.assertEquals("TYPE", playbookStep.getActions().get(0).getType());
        Assertions.assertEquals("TYPE", playbookStep.getActions().get(1).getType());
        Assertions.assertEquals("TYPE", playbookStep.getActions().get(2).getType());
    }

    @Test
    public void testCohesiveAssertionBatchExecutesAllAssertionsInSingleTurn() throws Exception
    {
        final List<String> executedAssertions = new ArrayList<>();
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_title", "Asserts title", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedAssertions.add("title=" + call.arguments().path("expectedTitle").asText());
                return ToolResult.success(call.callId(), "Title OK");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_element_state", "Asserts state", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedAssertions.add("state=" + call.arguments().path("selector").asText());
                return ToolResult.success(call.callId(), "State OK");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_text", "Asserts text", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedAssertions.add("text=" + call.arguments().path("selector").asText() + ":" + call.arguments().path("expectedText").asText());
                return ToolResult.success(call.callId(), "Text OK");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final PlaybookStep playbookStep = new PlaybookStep("Verify header and logo");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION,
                "Verify the page title contains 'Store'. Verify the logo is visible. Verify navigation contains 'Featured'.");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                // Model proposes all 3 assertions + complete_step in Turn 1
                return new LlmResponse("Verifying all header elements", new TokenUsage(100, 20, 120), "mock",
                        List.of(
                                new ToolCall("call-1", "assert_title", MAPPER.createObjectNode()
                                        .put("expectedTitle", "Store")),
                                new ToolCall("call-2", "assert_element_state", MAPPER.createObjectNode()
                                        .put("selector", ".logo")
                                        .put("state", "visible")),
                                new ToolCall("call-3", "assert_text", MAPPER.createObjectNode()
                                        .put("selector", "nav")
                                        .put("expectedText", "Featured")),
                                new ToolCall("call-4", "complete_step", MAPPER.createObjectNode()
                                        .put("summary", "All header verifications passed"))
                        ));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals(1, turn.get(), "Cohesive assertion batch must complete in exactly 1 turn!");
        Assertions.assertEquals(List.of(
                "title=Store",
                "state=.logo",
                "text=nav:Featured"
        ), executedAssertions);
        Assertions.assertEquals("All header verifications passed",
                this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));

        // PlaybookStep should record all 3 assertion actions and tool calls (excluding complete_step)
        Assertions.assertEquals(3, playbookStep.getActions().size());
        Assertions.assertEquals(3, playbookStep.getToolCalls().size());
    }

    @Test
    public void testCohesiveAssertionBatchInterruptedOnAssertionFailure() throws Exception
    {
        final List<String> executedAssertions = new ArrayList<>();
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_title", "Asserts title", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedAssertions.add("title=OK");
                return ToolResult.success(call.callId(), "Title OK");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_text", "Asserts text", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                throw new AssertionError("Text 'Missing' not found in navbar");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_element_state", "Asserts state", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedAssertions.add("state=OK");
                return ToolResult.success(call.callId(), "State OK");
            }
        });

        final PlaybookStep playbookStep = new PlaybookStep("Verify header and logo");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION,
                "Verify the title is 'Store'. Verify navigation contains 'Missing'. Verify logo is visible.");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Verifying all header elements", new TokenUsage(100, 20, 120), "mock",
                        List.of(
                                new ToolCall("call-1", "assert_title", MAPPER.createObjectNode()
                                        .put("expectedTitle", "Store")),
                                new ToolCall("call-2", "assert_text", MAPPER.createObjectNode()
                                        .put("selector", "nav")
                                        .put("expectedText", "Missing")),
                                new ToolCall("call-3", "assert_element_state", MAPPER.createObjectNode()
                                        .put("selector", ".logo")
                                        .put("state", "visible")),
                                new ToolCall("call-4", "complete_step", MAPPER.createObjectNode()
                                        .put("summary", "Complete"))
                        ));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);

        final AssertionError thrown = Assertions.assertThrows(AssertionError.class, () -> step.execute(this.context));
        Assertions.assertTrue(thrown.getMessage().contains("Text 'Missing' not found in navbar"));
        Assertions.assertEquals(List.of("title=OK"), executedAssertions, "Downstream assertions must not execute after assertion failure");
    }

    @Test
    public void testDiscoveryToolsExcludedFromPlaybookActionsAndToolCalls() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_query_dom", "Queries DOM", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "{\"matches\": [\"#btn\"]}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_inspect", "Inspects element", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "{\"outerHtml\": \"<button id='btn'>Submit</button>\"}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_click", "Clicks element", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Clicked");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final PlaybookStep playbookStep = new PlaybookStep("Find and click button");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Find and click button");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Discovering button", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-1", "browser_query_dom", MAPPER.createObjectNode().put("text", "Submit"))));
            }
            if (t == 2)
            {
                return new LlmResponse("Inspecting button", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-2", "browser_inspect", MAPPER.createObjectNode().put("selector", "#btn"))));
            }
            if (t == 3)
            {
                return new LlmResponse("Clicking button", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-3", "browser_click", MAPPER.createObjectNode().put("selector", "#btn")),
                                new ToolCall("call-4", "complete_step", MAPPER.createObjectNode().put("summary", "Button clicked"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        // Discovery tools (query_dom, inspect) must NOT pollute playbook actions or toolCalls
        Assertions.assertEquals(1, playbookStep.getActions().size(), "Only the click action should be recorded!");
        Assertions.assertEquals("CLICK", playbookStep.getActions().get(0).getType());
        Assertions.assertEquals(1, playbookStep.getToolCalls().size(), "Only the browser_click tool call should be recorded!");
        Assertions.assertEquals("browser_click", playbookStep.getToolCalls().get(0).toolName());
    }

    @Test
    public void testPartitionToolCallsAndActionsMatchesSubmitKeyword()
    {
        final PlaybookStep sub1 = new PlaybookStep("clear its content");
        final PlaybookStep sub2 = new PlaybookStep("type 'FREEGIFT' into it");
        final PlaybookStep sub3 = new PlaybookStep("Submit the promo code form.");
        final List<PlaybookStep> subSteps = List.of(sub1, sub2, sub3);

        final ToolCall fillCall = new ToolCall("c1", "fill", MAPPER.createObjectNode().put("selector", "#couponCode").put("text", "FREEGIFT"));
        final ToolCall clickCall = new ToolCall("c2", "click", MAPPER.createObjectNode().put("selector", "#apply-promo-btn"));
        final List<ToolCall> toolCalls = List.of(fillCall, clickCall);

        AgentToolLoopStep.partitionToolCallsAndActions(subSteps, toolCalls, Collections.emptyList());

        Assertions.assertEquals(1, sub1.getToolCalls().size());
        Assertions.assertEquals("fill", sub1.getToolCalls().get(0).toolName());
        Assertions.assertEquals(PlaybookStepStatus.SUCCESS, sub1.getStatus());

        Assertions.assertEquals(0, sub2.getToolCalls().size(), "Coalesced sub-step should receive 0 calls");

        Assertions.assertEquals(1, sub3.getToolCalls().size());
        Assertions.assertEquals("click", sub3.getToolCalls().get(0).toolName());
        Assertions.assertEquals(PlaybookStepStatus.SUCCESS, sub3.getStatus());
    }

    @Test
    public void testMatchesSubStepDoesNotMatchAddressAsAdd()
    {
        Assertions.assertFalse(AgentToolLoopStep.matchesSubStep(new PlaybookStep("fill out shipping address"), "click"),
            "Word 'address' must not match 'add' keyword for click tool");
        Assertions.assertTrue(AgentToolLoopStep.matchesSubStep(new PlaybookStep("add to cart"), "click"),
            "Word 'add' must match 'add' keyword for click tool");
        Assertions.assertFalse(AgentToolLoopStep.matchesSubStep(new PlaybookStep("fill out shipping address"), "select"),
            "Select tool must not match 'address'");
        Assertions.assertTrue(AgentToolLoopStep.matchesSubStep(new PlaybookStep("select country US"), "select"),
            "Select tool must match 'select'");
    }

    @Test
    public void testStopCriterion2PreservesFailedAssertionToolCallInExecutedCalls()
    {
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_assert_text", "Asserts text presence", MAPPER.createObjectNode());

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                throw new AssertionError("Expected text 'Free Bonus Gift' was not found on page.");
            }
        });

        final PlaybookStep playbookStep = new PlaybookStep("Locate promo and assert bonus");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Locate promo and assert bonus");

        final AgentLoopLlmCaller caller = (req, ctx) ->
            new LlmResponse("Asserting bonus gift", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("call-assert", "browser_assert_text", MAPPER.createObjectNode().put("text", "Free Bonus Gift"))));

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);

        final AssertionError thrown = Assertions.assertThrows(AssertionError.class, () -> step.execute(this.context));
        Assertions.assertTrue(thrown.getMessage().contains("Free Bonus Gift"));

        // Stop Criterion 2 must ensure the failed assertion ToolCall is preserved on the playbook step!
        Assertions.assertFalse(playbookStep.getToolCalls().isEmpty(), "Failed assertion tool call must be preserved!");
        Assertions.assertEquals("browser_assert_text", playbookStep.getToolCalls().get(0).toolName());
    }

    @Test
    public void testAssertionElementNotFoundOnOmittedDomTurnTriggersJitDomRecovery() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_assert_text", "Asserts text", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_assert_element_state", "Asserts state", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                final String selector = call.arguments().path("selector").asText();
                if ("app-cart-item app-quantity-selector".equals(selector))
                {
                    throw new ElementNotFound(Alias.NONE, selector, Condition.visible);
                }
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<div class='cart'><span class='title'>Fotopuzzle</span><app-amount></app-amount></div>", Collections.emptyList(), "DOM_LIGHT"));
        executor.enqueueState(new BrowserSutState("<div class='cart'><span class='title'>Fotopuzzle</span><app-amount></app-amount></div>", Collections.emptyList(), "DOM_LIGHT"));
        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final PlaybookStep playbookStep = new PlaybookStep("Verify cart contains product Fotopuzzle and quantity selector");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Verify cart contains product Fotopuzzle and quantity selector");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Asserting Fotopuzzle text", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-txt", "browser_assert_text", MAPPER.createObjectNode().put("text", "Fotopuzzle"))));
            }
            if (t == 2)
            {
                // Turn 2 had DOM omitted because Turn 1 succeeded without remaining sub-step milestones
                final String userPrompt = req.messages().get(req.messages().size() - 1).content();
                Assertions.assertTrue(userPrompt.contains("viewport screenshot omitted"));
                Assertions.assertFalse(userPrompt.contains("<app-amount>"));

                return new LlmResponse("Asserting quantity selector with guess", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-state-fail", "browser_assert_element_state",
                                MAPPER.createObjectNode()
                                        .put("selector", "app-cart-item app-quantity-selector")
                                        .put("state", "visible"))));
            }
            if (t == 3)
            {
                // Turn 3 received fresh DOM via JIT recovery turn!
                final String userPrompt = req.messages().get(req.messages().size() - 1).content();
                Assertions.assertTrue(userPrompt.contains("<app-amount></app-amount>"));

                return new LlmResponse("Asserting correct quantity selector and completing", new TokenUsage(10, 10, 20), "mock",
                        List.of(
                                new ToolCall("call-state-ok", "browser_assert_element_state",
                                        MAPPER.createObjectNode()
                                                .put("selector", "app-cart-item app-amount")
                                                .put("state", "visible")),
                                new ToolCall("call-complete", "complete_step",
                                        MAPPER.createObjectNode().put("summary", "Cart verified successfully"))
                        ));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);
        step.execute(this.context);

        Assertions.assertEquals("Cart verified successfully", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        Assertions.assertEquals(3, turn.get());
    }

    @Test
    public void testAssertionElementNotFoundWhenDomPresentTriggersStopCriterion2() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_assert_element_state", "Asserts state", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                throw new ElementNotFound(Alias.NONE, "app-missing", Condition.visible);
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<div class='page'></div>", Collections.emptyList(), "DOM_LIGHT"));
        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final PlaybookStep playbookStep = new PlaybookStep("Verify missing element is present");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Verify missing element is present");

        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse("Asserting missing element", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-fail", "browser_assert_element_state",
                                MAPPER.createObjectNode().put("selector", "app-missing").put("state", "visible"))));

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);

        final AssertionError thrown = Assertions.assertThrows(AssertionError.class, () -> step.execute(this.context));
        Assertions.assertTrue(thrown instanceof ElementNotFound);
    }

    @Test
    public void testPrematureCompleteStepRejectedWhenActionToolFailed() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("check", "Checks checkbox", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.error(call.callId(), "Element is disabled and cannot be checked: #disabled-box");
            }
        });

        final PlaybookStep playbookStep = new PlaybookStep("Check the checkbox #disabled-box");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Check the checkbox #disabled-box");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Trying to check", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-chk", "check", MAPPER.createObjectNode().put("selector", "#disabled-box"))));
            }
            if (t == 2)
            {
                // Turn 2 receives the error from the check tool and calls complete_step
                final String toolResultMsg = req.messages().get(req.messages().size() - 1).content();
                Assertions.assertTrue(toolResultMsg.contains("Element is disabled"));
                return new LlmResponse("Trying to complete anyway", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-c1", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
            }
            throw new IllegalStateException("Should not reach turn " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);

        final ConclusiveFailureException thrown = Assertions.assertThrows(ConclusiveFailureException.class, () -> step.execute(this.context));
        Assertions.assertTrue(thrown.getMessage().contains("Check the checkbox #disabled-box"));
        Assertions.assertTrue(thrown.getMessage().contains("Element is disabled"));
        Assertions.assertEquals(2, turn.get());
    }

    @Test
    public void testCompleteStepRejectedWhenActionToolFailedAndTargetSubstitutionAttempted() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("check", "Checks checkbox", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                final String selector = call.arguments().path("selector").asText("");
                if ("#disabled-box".equals(selector))
                {
                    return ToolResult.error(call.callId(), "Element is disabled and cannot be checked: #disabled-box");
                }
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\",\"checked\":true}");
            }
        });

        final PlaybookStep playbookStep = new PlaybookStep("Check the checkbox #disabled-box");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Check the checkbox #disabled-box");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Trying to check commanded element", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-chk1", "check", MAPPER.createObjectNode().put("selector", "#disabled-box"))));
            }
            if (t == 2)
            {
                // Turn 2 receives error, attempts substituting with a different checkbox #newsletter
                final String toolResultMsg = req.messages().get(req.messages().size() - 1).content();
                Assertions.assertTrue(toolResultMsg.contains("Element is disabled"));
                return new LlmResponse("Substituting with different checkbox", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-chk2", "check", MAPPER.createObjectNode().put("selector", "#newsletter"))));
            }
            if (t == 3)
            {
                // Turn 3 attempts to complete after uncommanded substitution succeeded
                return new LlmResponse("Completing after substituted check", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-c1", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
            }
            throw new IllegalStateException("Should not reach turn " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);

        final ConclusiveFailureException thrown = Assertions.assertThrows(ConclusiveFailureException.class, () -> step.execute(this.context));
        Assertions.assertTrue(thrown.getMessage().contains("Check the checkbox #disabled-box"));
        Assertions.assertTrue(thrown.getMessage().contains("Element is disabled"));
        Assertions.assertEquals(3, turn.get());
    }

    @Test
    public void testFilterToolsPrunesExoticToolsOnStandardInstruction()
    {
        BrowserToolProvider.registerBrowserTools(this.registry);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click the submit button");

        final AgentLoopLlmCaller dummyCaller = (req, ctx) -> null;
        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), dummyCaller, 5L);
        final List<ToolDefinition> tools = step.filterTools(false, this.context);
        final Set<String> toolNames = tools.stream().map(ToolDefinition::name).collect(Collectors.toSet());

        Assertions.assertTrue(toolNames.contains("click"));
        Assertions.assertTrue(toolNames.contains("fill"));
        Assertions.assertFalse(toolNames.contains("clear_cookies"));
        Assertions.assertFalse(toolNames.contains("upload_file"));
        Assertions.assertFalse(toolNames.contains("drag"));
        Assertions.assertFalse(toolNames.contains("drag_to"));
        Assertions.assertFalse(toolNames.contains("execute_script"));
    }

    @Test
    public void testFilterToolsPreservesClearCookiesWhenRequested()
    {
        BrowserToolProvider.registerBrowserTools(this.registry);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Clear all cookies");

        final AgentLoopLlmCaller dummyCaller = (req, ctx) -> null;
        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), dummyCaller, 5L);
        final List<ToolDefinition> tools = step.filterTools(false, this.context);
        final Set<String> toolNames = tools.stream().map(ToolDefinition::name).collect(Collectors.toSet());

        Assertions.assertTrue(toolNames.contains("clear_cookies"));
        Assertions.assertFalse(toolNames.contains("upload_file"));
        Assertions.assertFalse(toolNames.contains("drag"));
    }

    @Test
    public void testFilterToolsPreservesUploadFileWhenRequested()
    {
        BrowserToolProvider.registerBrowserTools(this.registry);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Upload profile photo to #avatar-input");

        final AgentLoopLlmCaller dummyCaller = (req, ctx) -> null;
        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), dummyCaller, 5L);
        final List<ToolDefinition> tools = step.filterTools(false, this.context);
        final Set<String> toolNames = tools.stream().map(ToolDefinition::name).collect(Collectors.toSet());

        Assertions.assertTrue(toolNames.contains("upload_file"));
        Assertions.assertFalse(toolNames.contains("clear_cookies"));
    }

    @Test
    public void testFilterToolsPreservesDragWhenRequested()
    {
        BrowserToolProvider.registerBrowserTools(this.registry);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Drag draggable-item to dropzone");

        final AgentLoopLlmCaller dummyCaller = (req, ctx) -> null;
        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), dummyCaller, 5L);
        final List<ToolDefinition> tools = step.filterTools(false, this.context);
        final Set<String> toolNames = tools.stream().map(ToolDefinition::name).collect(Collectors.toSet());

        Assertions.assertTrue(toolNames.contains("drag"));
        Assertions.assertTrue(toolNames.contains("drag_to"));
        Assertions.assertFalse(toolNames.contains("clear_cookies"));
    }

    @Test
    public void testFilterToolsPreservesExecuteScriptWhenRequested()
    {
        BrowserToolProvider.registerBrowserTools(this.registry);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Execute script 'window.scrollTo(0,0)'");

        final AgentLoopLlmCaller dummyCaller = (req, ctx) -> null;
        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), dummyCaller, 5L);
        final List<ToolDefinition> tools = step.filterTools(false, this.context);
        final Set<String> toolNames = tools.stream().map(ToolDefinition::name).collect(Collectors.toSet());

        Assertions.assertTrue(toolNames.contains("execute_script"));
        Assertions.assertFalse(toolNames.contains("clear_cookies"));
    }

    @Test
    public void testCompleteStepRejectedWhenHoverActionToolFailed() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("hover", "Hovers element", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.error(call.callId(), "Element not found: Add to cart");
            }
        });

        final PlaybookStep playbookStep = new PlaybookStep("Hover over 'Add to cart'");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Hover over 'Add to cart'");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Trying to hover element", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-h1", "hover", MAPPER.createObjectNode().put("text", "Add to cart"))));
            }
            if (t == 2)
            {
                return new LlmResponse("Trying to complete anyway", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-c1", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
            }
            throw new IllegalStateException("Should not reach turn " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);

        final ConclusiveFailureException thrown = Assertions.assertThrows(ConclusiveFailureException.class, () -> step.execute(this.context));
        Assertions.assertTrue(thrown.getMessage().contains("Hover over 'Add to cart'"));
        Assertions.assertTrue(thrown.getMessage().contains("Element not found: Add to cart"));
        Assertions.assertEquals(2, turn.get());
    }

    @Test
    public void testActionFailureReportedInPlainTextThrowsConclusiveFailureException() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("hover", "Hovers element", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.error(call.callId(), "Element not found for hover target: text='Place Order'");
            }
        });

        final PlaybookStep playbookStep = new PlaybookStep("Hover over 'Place Order'");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Hover over 'Place Order'");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Trying to hover element", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-h1", "hover", MAPPER.createObjectNode().put("text", "Place Order"))));
            }
            if (t == 2)
            {
                // Turn 2 reports failure in plain text without proposing tools
                return new LlmResponse("The requested element 'Place Order' is not present on the page, so the hover action cannot be performed.",
                        new TokenUsage(10, 10, 20), "mock", Collections.emptyList());
            }
            throw new IllegalStateException("Should not reach turn " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);

        final ConclusiveFailureException thrown = Assertions.assertThrows(ConclusiveFailureException.class, () -> step.execute(this.context));
        Assertions.assertTrue(thrown.getMessage().contains("Hover over 'Place Order'"));
        Assertions.assertTrue(thrown.getMessage().contains("Element not found for hover target: text='Place Order'"));
        Assertions.assertEquals(2, turn.get());
    }

    @Test
    public void testConfiguredReasoningEffortPassedToLlmRequest() throws Exception
    {
        System.setProperty("neodymium.ai.reasoningEffort", "HIGH");
        AiConfiguration.resetInstance();
        try
        {
            final AtomicReference<ReasoningEffort> capturedEffort = new AtomicReference<>();
            final AgentLoopLlmCaller caller = (req, ctx) -> {
                capturedEffort.set(req.reasoningEffort());
                return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-c1", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
            };

            final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);
            this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Test step");

            step.execute(this.context);

            Assertions.assertEquals(ReasoningEffort.HIGH, capturedEffort.get(), "Configured reasoning effort HIGH should be passed to LlmRequest");
        }
        finally
        {
            System.clearProperty("neodymium.ai.reasoningEffort");
            AiConfiguration.resetInstance();
        }
    }

    @Test
    public void testExplicitStepContextLevelOverridesConfiguredDefaultAndTransientState() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<div>initial</div>", Collections.emptyList(), "DOM_LIGHT"));

        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.STANDARD);

        final PlaybookStep playbookStep = new PlaybookStep("Scroll to the footer (context: minimal)");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, playbookStep.getInstruction());

        final AgentLoopLlmCaller caller = (req, ctx) -> {
            return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("call-1", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);
        step.execute(this.context);

        final List<ContextLevel> capturedLevels = executor.getCapturedContextLevels();
        Assertions.assertFalse(capturedLevels.isEmpty(), "captureState should have been called.");
        Assertions.assertEquals(ContextLevel.MINIMAL, capturedLevels.get(0), "Explicit step tag (context: minimal) should override configured STANDARD default.");
        Assertions.assertEquals(ContextLevel.MINIMAL, this.context.getTransientData().get(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL));
    }

    @Test
    public void testExplicitStepContextNoneResolvesToHintZeroDom() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<div>initial</div>", Collections.emptyList(), "DOM_LIGHT"));

        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.STANDARD);

        final PlaybookStep playbookStep = new PlaybookStep("Scroll to the footer (context: none)");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, playbookStep.getInstruction());

        final AgentLoopLlmCaller caller = (req, ctx) -> {
            return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("call-1", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);
        step.execute(this.context);

        final List<ContextLevel> capturedLevels = executor.getCapturedContextLevels();
        Assertions.assertFalse(capturedLevels.isEmpty(), "captureState should have been called.");
        Assertions.assertEquals(ContextLevel.HINT, capturedLevels.get(0), "Explicit step tag (context: none) should resolve to HINT for zero-DOM capture.");
        Assertions.assertEquals(ContextLevel.HINT, this.context.getTransientData().get(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL));
    }

    @Test
    public void testVerificationStepSystemPromptInstructsModalClosureAndStateRestoration() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_click", "Clicks mock target", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<button id='country-btn'>🇺🇸</button>",
                List.of(new SutAttachment("image/png", "screenshot", "turn1Base64")), "DOM_LIGHT"));
        executor.enqueueState(new BrowserSutState("<div class='modal'><li class='selected'>United States</li><button id='close'>×</button></div>",
                List.of(new SutAttachment("image/png", "screenshot", "turn2Base64")), "DOM_LIGHT"));

        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Validate that United States as country is selected.");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                final String systemPrompt = req.messages().get(0).content();
                Assertions.assertTrue(systemPrompt.contains("When validating that an option, setting, country, language, or currency is selected"),
                        "System prompt must instruct checking active trigger before opening menus!");
                Assertions.assertTrue(systemPrompt.contains("restore the initial page state before completing the step: close the opened modal/dialog/overlay"),
                        "System prompt must mandate closing modals/dialogs before completing!");
                Assertions.assertTrue(systemPrompt.contains("Never invoke 'complete_step' while a temporary verification modal or overlay remains open on screen"),
                        "System prompt must forbid completing with open modal/overlay!");

                return new LlmResponse("", new TokenUsage(100, 20, 120), "mock",
                        List.of(new ToolCall("call-1", "mock_click", MAPPER.createObjectNode().put("selector", "#country-btn"))));
            }
            if (t == 2)
            {
                final List<ChatMessage> messages = req.messages();
                final ChatMessage latestUserMsg = messages.get(messages.size() - 1);
                Assertions.assertTrue(latestUserMsg.content().contains("ensure any opened modal or dropdown is closed to restore initial page state before completing"),
                        "Turn prompt must remind agent to close modal before completing verification!");

                return new LlmResponse("Done", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-2", "complete_step", MAPPER.createObjectNode().put("summary", "Verified and closed"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);
        step.execute(this.context);

        Assertions.assertEquals("Verified and closed", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    /**
     * Verifies that executing a read-only discovery/inspection tool (e.g. mock_inspect) in a standard
     * step does NOT capture intermediate visual state or attach redundant screenshots to subsequent turns,
     * saving token budget.
     */
    @Test
    public void testDiscoveryToolOmitsVisualStateCaptureAndAttachments() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_inspect", "Inspects page", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Subtotal: $123.45");
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<div>initial</div>", Collections.emptyList(), "DOM_LIGHT"));
        executor.enqueueState(new BrowserSutState("<div>after inspect</div>", List.of(new SutAttachment("image/png", "screenshot", "freshBase64")), "DOM_LIGHT"));

        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        final PlaybookStep playbookStep = new PlaybookStep("Capture the new subtotal in 'subtotal'.");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, playbookStep.getInstruction());
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.STANDARD);

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("", new TokenUsage(100, 20, 120), "mock",
                        List.of(new ToolCall("call-1", "mock_inspect", MAPPER.createObjectNode())));
            }
            if (t == 2)
            {
                Assertions.assertTrue(req.attachments().isEmpty(),
                        "Turn 2 attachments must be empty after discovery tool execution!");
                final List<ChatMessage> messages = req.messages();
                final ChatMessage latestUserMsg = messages.get(messages.size() - 1);
                Assertions.assertTrue(latestUserMsg.attachments().isEmpty(),
                        "Latest user message attachments must be empty!");
                Assertions.assertTrue(latestUserMsg.content().contains("Note: Page visual state is unchanged after discovery/inspection tool execution (viewport screenshot omitted)."),
                        "Turn prompt must note that viewport screenshot is omitted due to unchanged visual state!");

                return new LlmResponse("Done", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-2", "complete_step", MAPPER.createObjectNode().put("summary", "Subtotal captured"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);
        step.execute(this.context);

        Assertions.assertEquals(2, turn.get());
        // Executor should only have been called ONCE for the initial state capture in Turn 1
        Assertions.assertEquals(1, executor.getCapturedContextLevels().size(),
                "captureState should not have been called between turns for read-only discovery tool.");
        Assertions.assertEquals("Subtotal captured", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    /**
     * Verifies that executing a mutating action (e.g. mock_click) in a standard step captures fresh visual state
     * and attaches the viewport screenshot to subsequent turns.
     */
    @Test
    public void testMutatingActionRetainsVisualStateCaptureAndAttachments() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_click", "Clicks target", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Clicked");
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<div>initial</div>", Collections.emptyList(), "DOM_LIGHT"));
        executor.enqueueState(new BrowserSutState("<div>after click</div>",
                List.of(new SutAttachment("image/png", "screenshot", "afterClickBase64")), "DOM_LIGHT"));

        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        final PlaybookStep playbookStep = new PlaybookStep("Click the submit button.");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, playbookStep.getInstruction());
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.STANDARD);

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("", new TokenUsage(100, 20, 120), "mock",
                        List.of(new ToolCall("call-1", "mock_click", MAPPER.createObjectNode().put("selector", "#submit"))));
            }
            if (t == 2)
            {
                Assertions.assertFalse(req.attachments().isEmpty(),
                        "Turn 2 attachments must NOT be empty after mutating action!");
                Assertions.assertEquals("afterClickBase64", req.attachments().get(0).base64Data());
                final List<ChatMessage> messages = req.messages();
                final ChatMessage latestUserMsg = messages.get(messages.size() - 1);
                Assertions.assertTrue(latestUserMsg.content().contains("Note: The requested action has been executed. Attached is the current viewport screenshot"),
                        "Turn prompt must note that viewport screenshot is attached!");

                return new LlmResponse("Done", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-2", "complete_step", MAPPER.createObjectNode().put("summary", "Submitted"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);
        step.execute(this.context);

        Assertions.assertEquals(2, turn.get());
        Assertions.assertEquals(2, executor.getCapturedContextLevels().size(),
                "captureState should have been called twice: initial state and post-action visual state.");
        Assertions.assertEquals(ContextLevel.VISUAL, executor.getCapturedContextLevels().get(1));
    }

    /**
     * Verifies that the scroll tool is treated as a mutating action because it changes the visible viewport,
     * ensuring fresh visual state is captured and attached.
     */
    @Test
    public void testScrollToolTreatedAsMutatingActionCapturesVisualState() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("scroll", "Scrolls viewport", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Scrolled");
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<div>initial</div>", Collections.emptyList(), "DOM_LIGHT"));
        executor.enqueueState(new BrowserSutState("<div>after scroll</div>",
                List.of(new SutAttachment("image/png", "screenshot", "afterScrollBase64")), "DOM_LIGHT"));

        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        final PlaybookStep playbookStep = new PlaybookStep("Scroll down to view footer.");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, playbookStep.getInstruction());
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.STANDARD);

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("", new TokenUsage(100, 20, 120), "mock",
                        List.of(new ToolCall("call-1", "scroll", MAPPER.createObjectNode().put("yOffset", 500))));
            }
            if (t == 2)
            {
                Assertions.assertFalse(req.attachments().isEmpty(),
                        "Turn 2 attachments must NOT be empty after scroll!");
                Assertions.assertEquals("afterScrollBase64", req.attachments().get(0).base64Data());

                return new LlmResponse("Done", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-2", "complete_step", MAPPER.createObjectNode().put("summary", "Scrolled and verified"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);
        step.execute(this.context);

        Assertions.assertEquals(2, turn.get());
        Assertions.assertEquals(2, executor.getCapturedContextLevels().size(),
                "captureState should have been called twice because scroll modifies viewport visibility.");
        Assertions.assertEquals(ContextLevel.VISUAL, executor.getCapturedContextLevels().get(1));
    }

    @Test
    public void testAgentToolLoopPausesWithProposedActionsAndReasoningInInteractiveMode() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("open_url", "Opens URL", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Opened URL");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Done");
            }
        });

        final PlaybookStep step = new PlaybookStep("Open https://www.wikipedia.org");
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final SessionData sessionData = new SessionData(new HashMap<>());
        final AiSession session = AiSession.mock(ExecutionMode.LLM_ONLY, sessionData, new LlmRegistry(), eventBus, (TargetExecutor) null);
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-run-123");

        final InteractiveConsoleListener listener = new InteractiveConsoleListener(engine, session, true);
        eventBus.registerListener(listener);

        final Thread submitThread = new Thread(() -> {
            try
            {
                final Field pauseField = InteractiveConsoleEngine.class.getDeclaredField("currentPauseId");
                pauseField.setAccessible(true);
                @SuppressWarnings("unchecked")
                final AtomicReference<String> currentPause =
                    (AtomicReference<String>) pauseField.get(engine);

                int attempts = 0;
                while (currentPause.get() == null && attempts < 100)
                {
                    Thread.sleep(50);
                    attempts++;
                }

                final JsonObject actionObj = new JsonObject();
                actionObj.addProperty("action", "RUN");

                final Field pendingField = InteractiveConsoleEngine.class.getDeclaredField("pendingAction");
                pendingField.setAccessible(true);
                @SuppressWarnings("unchecked")
                final AtomicReference<JsonObject> pending =
                    (AtomicReference<JsonObject>) pendingField.get(engine);
                pending.set(actionObj);

                final Field lockField = InteractiveConsoleEngine.class.getDeclaredField("lock");
                lockField.setAccessible(true);
                final Object lock = lockField.get(engine);
                synchronized (lock)
                {
                    lock.notifyAll();
                }
            }
            catch (final Exception e)
            {
                e.printStackTrace();
            }
        });
        submitThread.setDaemon(true);
        submitThread.start();

        this.context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Open https://www.wikipedia.org");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Navigating to Wikipedia homepage", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-1", "open_url", MAPPER.createObjectNode().put("url", "https://www.wikipedia.org"))));
            }
            return new LlmResponse("Step completed", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("call-2", "complete_step", MAPPER.createObjectNode().put("summary", "Page opened"))));
        };

        final AgentToolLoopStep loopStep = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 10);
        loopStep.execute(this.context);

        Assertions.assertEquals("Page opened", step.getReasoning());
        Assertions.assertTrue(step.getReasonings().contains("Navigating to Wikipedia homepage"));
        Assertions.assertTrue(step.getReasonings().contains("Page opened"));
        Assertions.assertFalse(step.getActions().isEmpty(), "Step should contain populated proposed actions when executed");
        final Action firstAction = step.getActions().get(0);
        Assertions.assertEquals("OPEN_URL", firstAction.getType());
        Assertions.assertEquals("Navigating to Wikipedia homepage", firstAction.getReasoning());
    }

    @Test
    public void testAgentToolLoopDoesNotCommitUnexecutedProposalsOnFailure()
    {
        final PlaybookStep step = new PlaybookStep("Step that fails during execution");
        step.setStatus(PlaybookStepStatus.RUNNING);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click button");

        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("exploding_tool", "Throws exception", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                throw new RuntimeException("Fatal tool failure during execution");
            }
        });

        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse("Try clicking", new TokenUsage(10, 10, 20), "mock",
                        List.of(
                                new ToolCall("c-1", "exploding_tool", MAPPER.createObjectNode()),
                                new ToolCall("c-2", "click", MAPPER.createObjectNode().put("selector", "#btn"))
                        ));

        final AgentToolLoopStep loopStep = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);
        Assertions.assertThrows(Exception.class, () -> loopStep.execute(this.context));

        Assertions.assertTrue(step.getActions() == null || step.getActions().isEmpty(),
                "Step actions must not contain unexecuted proposals when execution fails");
    }

    @Test
    public void testCompleteStepRejectedWhenUnresolvedAssertionExists() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final AtomicInteger assertCallCount = new AtomicInteger(0);

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_text", "Asserts text", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                assertCallCount.incrementAndGet();
                return ToolResult.error(call.callId(), "Target element not found in DOM for selector '#missing'");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Verify order badge");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                // Turn 1: Call failing assertion
                return new LlmResponse("Try assert", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-1", "assert_text", MAPPER.createObjectNode().put("selector", "#missing"))));
            }
            if (t == 2)
            {
                // Turn 2: Try to call complete_step despite failed assertion -> rejected
                return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-2", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
            }
            if (t == 3)
            {
                // Turn 3: Try to call complete_step again without resolving assertion -> fatal failure
                return new LlmResponse("Done again", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-3", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);
        final ConclusiveFailureException ex = Assertions.assertThrows(ConclusiveFailureException.class, () -> step.execute(this.context));
        Assertions.assertTrue(ex.getMessage().contains("Pending assertion failed"),
                "Exception message must mention pending assertion failure, was: " + ex.getMessage());
        Assertions.assertEquals(3, turn.get(), "Must execute 3 turns: assert error, rejected complete_step warning, repeated complete_step failure");
    }

    @Test
    public void testCompleteStepAllowedAfterUnresolvedAssertionResolved() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final AtomicInteger assertCallCount = new AtomicInteger(0);

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_text", "Asserts text", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                final int count = assertCallCount.incrementAndGet();
                if (count == 1)
                {
                    return ToolResult.error(call.callId(), "Target element not found in DOM for selector '#missing'");
                }
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\",\"matched\":true}");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Verify order badge");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                // Turn 1: Call failing assertion
                return new LlmResponse("Try assert", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-1", "assert_text", MAPPER.createObjectNode().put("selector", "#missing"))));
            }
            if (t == 2)
            {
                // Turn 2: Call passing assertion on corrected selector
                return new LlmResponse("Retry assert with corrected selector", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-2", "assert_text", MAPPER.createObjectNode().put("selector", "#correct"))));
            }
            if (t == 3)
            {
                // Turn 3: complete_step now succeeds
                return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-3", "complete_step", MAPPER.createObjectNode().put("summary", "Badge verified"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);
        step.execute(this.context);

        Assertions.assertEquals(3, turn.get());
        Assertions.assertEquals("Badge verified", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    @Test
    public void testSessionVariablesEscapingMultilineAndQuotes() throws Exception
    {
        // Direct helper unit assertions
        Assertions.assertEquals("CART\\n1", AgentToolLoopStep.escapeSessionVariableValue("CART\n1"));
        Assertions.assertEquals("foo \\\"bar\\\"", AgentToolLoopStep.escapeSessionVariableValue("foo \"bar\""));
        Assertions.assertEquals("col1\\tcol2", AgentToolLoopStep.escapeSessionVariableValue("col1\tcol2"));
        Assertions.assertEquals("a\\\\b", AgentToolLoopStep.escapeSessionVariableValue("a\\b"));
        Assertions.assertEquals("", AgentToolLoopStep.escapeSessionVariableValue(null));

        final SessionData sessionData = new SessionData();
        sessionData.set("lineItemCount", "CART\n1");
        sessionData.set("quotedVar", "foo \"bar\"");
        sessionData.set("tabbedVar", "col1\tcol2");

        final ExecutionContext ctx = new ExecutionContext(sessionData);
        ctx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Inspect page");

        final AtomicReference<String> capturedUserPrompt = new AtomicReference<>();
        final AgentLoopLlmCaller caller = (req, c) -> {
            capturedUserPrompt.set(req.userMessage());
            return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("c-done", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);
        step.execute(ctx);

        final String prompt = capturedUserPrompt.get();
        Assertions.assertNotNull(prompt);
        Assertions.assertTrue(prompt.contains("- lineItemCount: \"CART\\n1\""), "Must escape newline in session variable");
        Assertions.assertTrue(prompt.contains("- quotedVar: \"foo \\\"bar\\\"\""), "Must escape double quotes in session variable");
        Assertions.assertTrue(prompt.contains("- tabbedVar: \"col1\\tcol2\""), "Must escape tabs in session variable");
        Assertions.assertFalse(prompt.contains("CART\n1"), "Prompt must not contain raw unescaped newlines in session variables");
    }

    @Test
    public void testCompoundInstructionPromptUnifiedFormattingWithoutDuplication() throws Exception
    {
        final PlaybookStep parent = new PlaybookStep("Locate the promo code input field:");
        final List<String> milestones = List.of(
                "clear its content",
                "type 'FREEGIFT' into it",
                "Submit the promo code form.",
                "Assert that the cart items table contains a line item for 'Free Bonus Gift' ."
        );

        final SessionData sessionData = new SessionData();
        final ExecutionContext ctx = new ExecutionContext(sessionData);
        ctx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, parent);
        ctx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, parent.getInstruction());
        ctx.getTransientData().put(ExecutionContext.KEY_INTERNAL_MILESTONES, milestones);

        final AtomicReference<String> capturedUserPrompt = new AtomicReference<>();
        final AgentLoopLlmCaller caller = (req, c) -> {
            capturedUserPrompt.set(req.userMessage());
            return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("c-done", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 5);
        step.execute(ctx);

        final String prompt = capturedUserPrompt.get();
        Assertions.assertNotNull(prompt);

        // Verify that parent header and numbered milestones are cleanly unified under ### Test Instruction:
        final String expectedInstructionBlock =
                "### Test Instruction:\n" +
                "Locate the promo code input field:\n" +
                "1. clear its content\n" +
                "2. type 'FREEGIFT' into it\n" +
                "3. Submit the promo code form.\n" +
                "4. Assert that the cart items table contains a line item for 'Free Bonus Gift' .";

        Assertions.assertTrue(prompt.contains(expectedInstructionBlock),
                "Compound instruction must be formatted hierarchically directly under ### Test Instruction:");
        Assertions.assertTrue(prompt.contains("This is a compound goal. You must execute tool calls to complete each of the following milestones before calling 'complete_step':"));

        // Verify that the duplicate ### Compound Instruction Milestones: header was eliminated
        Assertions.assertFalse(prompt.contains("### Compound Instruction Milestones:"),
                "Prompt must not contain a duplicate ### Compound Instruction Milestones: section");
    }

    @Test
    public void testPartitionToolCallsAndActionsLiveTurnSetsRunningAndPendingAndSuccess()
    {
        final PlaybookStep sub1 = new PlaybookStep("type 'Neodymium' in search input");
        final PlaybookStep sub2 = new PlaybookStep("click search button");
        final PlaybookStep sub3 = new PlaybookStep("assert search results header");
        final List<PlaybookStep> subSteps = List.of(sub1, sub2, sub3);

        final ToolCall typeCall = new ToolCall("c1", "type", MAPPER.createObjectNode().put("target", "#search").put("text", "Neodymium"));
        final ToolCall clickCall = new ToolCall("c2", "click", MAPPER.createObjectNode().put("target", "#submit-btn"));

        // Scenario A: Turn 1 Live where model generates both calls before ANY action executes
        AgentToolLoopStep.partitionToolCallsAndActions(
            subSteps,
            Collections.emptyList(),
            Collections.emptyList(),
            List.of(typeCall, clickCall),
            Collections.emptyList(),
            true
        );
        Assertions.assertEquals(PlaybookStepStatus.RUNNING, sub1.getStatus(), "First proposed sub-step must be RUNNING");
        Assertions.assertEquals(PlaybookStepStatus.PENDING, sub2.getStatus(), "Subsequent proposed sub-step must remain PENDING before prior action executes");
        Assertions.assertEquals(PlaybookStepStatus.PENDING, sub3.getStatus(), "Unreached sub-step must remain PENDING");
        Assertions.assertEquals(1, sub1.getToolCalls().size());
        Assertions.assertEquals(1, sub2.getToolCalls().size());

        // Scenario B: Turn 2 Live where sub1 has executed, and sub2 is proposed
        AgentToolLoopStep.partitionToolCallsAndActions(
            subSteps,
            List.of(typeCall),
            Collections.emptyList(),
            List.of(clickCall),
            Collections.emptyList(),
            true
        );
        Assertions.assertEquals(PlaybookStepStatus.SUCCESS, sub1.getStatus(), "Executed prior sub-step must be marked SUCCESS");
        Assertions.assertEquals(PlaybookStepStatus.RUNNING, sub2.getStatus(), "Currently active proposed sub-step must be RUNNING");
        Assertions.assertEquals(PlaybookStepStatus.PENDING, sub3.getStatus(), "Subsequent sub-steps must remain PENDING");
        Assertions.assertEquals(1, sub1.getToolCalls().size());
        Assertions.assertEquals(1, sub2.getToolCalls().size());

        // Final completion: both sub1 and sub2 executed
        AgentToolLoopStep.partitionToolCallsAndActions(
            subSteps,
            List.of(typeCall, clickCall),
            Collections.emptyList(),
            Collections.emptyList(),
            Collections.emptyList(),
            false
        );
        Assertions.assertEquals(PlaybookStepStatus.SUCCESS, sub1.getStatus(), "Sub1 must be SUCCESS upon completion");
        Assertions.assertEquals(PlaybookStepStatus.SUCCESS, sub2.getStatus(), "Sub2 must be SUCCESS upon completion");
        Assertions.assertEquals(PlaybookStepStatus.PENDING, sub3.getStatus(), "Unexecuted sub3 must remain PENDING");
    }

    @Test
    public void testInteractivePauseCompensatesWallClockTimeout() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("slow_tool", "Slow tool for test", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx) throws Exception
            {
                Thread.sleep(1100);
                AgentToolLoopStepTest.this.context.recordInteractivePause(1100L);
                return ToolResult.success(call.callId(), "Slow tool done");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Step 1", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("call-1", "slow_tool", MAPPER.createObjectNode())));
            }
            if (t == 2)
            {
                return new LlmResponse("Step 2", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("call-2", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        // Timeout is 1 second. Without pause compensation, 1100ms elapsed would throw StepTimeoutExceededException.
        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 1);
        Assertions.assertDoesNotThrow(() -> step.execute(this.context));
        Assertions.assertEquals("Done", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    @Test
    public void testAgentToolLoopPausesOnTurnOneWhenRequireConfirmationOnceArmedEvenForDiscoveryTools() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_query_dom", "Queries DOM", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "{\"matches\": [\"#header\"]}");
            }
        });

        final PlaybookStep step = new PlaybookStep("Verify the main page heading contains 'Welcome to VÉRLA'");
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final SessionData sessionData = new SessionData(new HashMap<>());
        final AiSession session = AiSession.mock(ExecutionMode.LLM_ONLY, sessionData, new LlmRegistry(), eventBus, (TargetExecutor) null);
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-run-456");

        final InteractiveConsoleListener listener = new InteractiveConsoleListener(engine, session, true);
        eventBus.registerListener(listener);

        final AtomicBoolean pauseOccurred = new AtomicBoolean(false);
        final Thread submitThread = new Thread(() -> {
            try
            {
                final Field pauseField = InteractiveConsoleEngine.class.getDeclaredField("currentPauseId");
                pauseField.setAccessible(true);
                @SuppressWarnings("unchecked")
                final AtomicReference<String> currentPause =
                    (AtomicReference<String>) pauseField.get(engine);

                int attempts = 0;
                while (currentPause.get() == null && attempts < 100)
                {
                    Thread.sleep(50);
                    attempts++;
                }

                if (currentPause.get() != null)
                {
                    pauseOccurred.set(true);
                }

                final JsonObject actionObj = new JsonObject();
                actionObj.addProperty("action", "RUN");

                final Field pendingField = InteractiveConsoleEngine.class.getDeclaredField("pendingAction");
                pendingField.setAccessible(true);
                @SuppressWarnings("unchecked")
                final AtomicReference<JsonObject> pending =
                    (AtomicReference<JsonObject>) pendingField.get(engine);
                pending.set(actionObj);

                final Field lockField = InteractiveConsoleEngine.class.getDeclaredField("lock");
                lockField.setAccessible(true);
                final Object lock = lockField.get(engine);
                synchronized (lock)
                {
                    lock.notifyAll();
                }
            }
            catch (final Exception e)
            {
                e.printStackTrace();
            }
        });
        submitThread.setDaemon(true);
        submitThread.start();

        this.context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Verify the main page heading contains 'Welcome to VÉRLA'");
        this.context.getTransientData().put("KEY_REQUIRE_CONFIRMATION_ONCE", Boolean.TRUE);

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                // Discovery tool query_dom — typically hasProposedActions == false
                return new LlmResponse("Inspecting header in DOM", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-1", "browser_query_dom", MAPPER.createObjectNode().put("selector", "h1"))));
            }
            return new LlmResponse("Heading verified", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("call-2", "complete_step", MAPPER.createObjectNode().put("summary", "Header verified"))));
        };

        final AgentToolLoopStep loopStep = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 10);
        loopStep.execute(this.context);

        Assertions.assertTrue(pauseOccurred.get(), "Interactive pause must occur on turn 1 when KEY_REQUIRE_CONFIRMATION_ONCE is armed");
        Assertions.assertNull(this.context.getTransientData().get("KEY_REQUIRE_CONFIRMATION_ONCE"), "KEY_REQUIRE_CONFIRMATION_ONCE must be consumed");
        Assertions.assertEquals("Header verified", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    @Test
    public void testToolExecutionPropagatesVirtualMachineError() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("oom_tool", "Throws OOM", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                throw new OutOfMemoryError("Simulated heap exhaustion");
            }
        });

        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse("Calling OOM tool", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-oom", "oom_tool", MAPPER.createObjectNode())));

        final AgentToolLoopStep loopStep = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 10);
        Assertions.assertThrows(OutOfMemoryError.class, () -> loopStep.execute(this.context),
                "VirtualMachineError must never be caught and swallowed by AgentToolLoopStep");
    }

    @Test
    public void testToolExecutionPropagatesConclusiveFailureException() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("abort_tool", "Aborts pipeline", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx) throws Exception
            {
                throw new ConclusiveFailureException("Hard abort from tool");
            }
        });

        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse("Calling abort tool", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-abort", "abort_tool", MAPPER.createObjectNode())));

        final AgentToolLoopStep loopStep = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 10);
        Assertions.assertThrows(ConclusiveFailureException.class, () -> loopStep.execute(this.context),
                "ConclusiveFailureException must propagate directly through AgentToolLoopStep");
    }

    @Test
    public void testToolExecutionSurfacesLinkageErrorToLlm() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("linkage_tool", "Fails with LinkageError", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                throw new NoClassDefFoundError("com/example/MissingComponent");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Finished");
            }
        });

        final AtomicInteger turn = new AtomicInteger(0);
        final AtomicReference<String> errorReceivedByLlm = new AtomicReference<>();

        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Executing linkage tool", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-linkage", "linkage_tool", MAPPER.createObjectNode())));
            }
            for (final ChatMessage msg : req.messages())
            {
                if (msg.content() != null && msg.content().contains("NoClassDefFoundError"))
                {
                    errorReceivedByLlm.set(msg.content());
                }
            }
            return new LlmResponse("Recovered", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("call-complete", "complete_step", MAPPER.createObjectNode().put("summary", "Recovered from linkage error"))));
        };

        final AgentToolLoopStep loopStep = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 10);
        loopStep.execute(this.context);

        Assertions.assertNotNull(errorReceivedByLlm.get(), "LLM must receive surfaced NoClassDefFoundError in turn 2");
        Assertions.assertTrue(errorReceivedByLlm.get().contains("MissingComponent"));
    }

    @Test
    public void testAssertionToolUnwrapsNestedAssertionErrorAndDispatchesEvent() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_something", "Assertion tool", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                throw new RuntimeException("Outer validation wrapper", new AssertionError("Expected value 42 but found 0"));
            }
        });

        final PlaybookStep step = new PlaybookStep("Verify value is 42");
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final List<Object> dispatchedEvents = new ArrayList<>();
        eventBus.registerListener(dispatchedEvents::add);
        final SessionData sessionData = new SessionData(new HashMap<>());
        final AiSession session = AiSession.mock(ExecutionMode.LLM_ONLY, sessionData, new LlmRegistry(), eventBus, (TargetExecutor) null);

        this.context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Verify value is 42");

        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse("Verifying value", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-assert", "assert_something", MAPPER.createObjectNode())));

        final AgentToolLoopStep loopStep = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 10);

        final AssertionError ae = Assertions.assertThrows(AssertionError.class, () -> loopStep.execute(this.context));
        Assertions.assertTrue(ae.getMessage().contains("Expected value 42 but found 0"));

        final boolean hasActionExecutedEvent = dispatchedEvents.stream()
                .anyMatch(ev -> ev instanceof ActionExecutedEvent);
        Assertions.assertTrue(hasActionExecutedEvent, "ActionExecutedEvent must be dispatched when nested assertion fails");
        Assertions.assertFalse(step.getToolCalls().isEmpty(), "PlaybookStep toolCalls must be recorded on nested assertion failure");
    }

    /**
     * Verifies that sensitive data placeholders (e.g. "${blog.password}") are dynamically resolved
     * against session data during tool execution (typing the actual secret into the browser),
     * while the recorded playbook step retains the parameterized variable placeholder without leaking credentials.
     * Demonstrates GitHub issue #499.
     */
    @Test
    public void testSensitiveVariablePlaceholderResolvedInToolExecutionWhilePreservingPlaceholderInRecording() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        final AtomicReference<String> executedText = new AtomicReference<>();
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("fill", "Fills input field", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedText.set(call.arguments().path("text").asText());
                return ToolResult.success(call.callId(), "{\"status\": \"SUCCESS\", \"value\": \"" + call.arguments().path("text").asText() + "\"}");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Goal reached");
            }
        });

        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("blog.password", "demoSecret123", true);
        this.context = new ExecutionContext(sessionData);

        final PlaybookStep step = new PlaybookStep("Type '${blog.password}' into the search field");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Type '${blog.password}' into the search field");

        final AtomicInteger turn = new AtomicInteger(0);
        final List<ChatMessage> capturedConversation = new ArrayList<>();
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            capturedConversation.clear();
            if (req.messages() != null)
            {
                capturedConversation.addAll(req.messages());
            }
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse(
                    "{\"thought\":\"typing password\",\"tool_call\":{\"name\":\"fill\",\"arguments\":{\"selector\":\"#search\",\"text\":\"${blog.password}\"}}}",
                    new TokenUsage(10, 10, 20),
                    "mock"
                );
            }
            return new LlmResponse(
                "{\"thought\":\"finished\",\"tool_call\":{\"name\":\"complete_step\",\"arguments\":{\"summary\":\"Filled secret and completed\"}}}",
                new TokenUsage(10, 10, 20),
                "mock"
            );
        };

        final AgentToolLoopStep loopStep = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        loopStep.execute(this.context);

        // 1. Tool execution must receive the actual resolved secret value (not literal "${blog.password}")
        Assertions.assertEquals("demoSecret123", executedText.get());

        // 2. Playbook recording must retain the parameterized placeholder "${blog.password}" (not leaking "demoSecret123")
        final List<?> executedCalls = (List<?>) this.context.getTransientData().get(AgentToolLoopStep.KEY_EXECUTED_TOOL_CALLS);
        Assertions.assertNotNull(executedCalls);
        Assertions.assertEquals(1, executedCalls.size());
        final ToolCall recordedCall = (ToolCall) executedCalls.get(0);
        Assertions.assertEquals("${blog.password}", recordedCall.arguments().path("text").asText());

        // 3. Multi-turn conversation messages must not leak the raw secret back to the LLM in Turn 2 tool result
        for (final ChatMessage msg : capturedConversation)
        {
            if (msg.content() != null)
            {
                Assertions.assertFalse(msg.content().contains("demoSecret123"),
                    "Conversation history leaked raw secret to LLM: " + msg.content());
            }
        }
    }

    /**
     * Verifies that when an LLM emits shell-style unbracketed variable syntax (e.g. {@code $blog.password}),
     * the tool execution receives the actual secret, and the recorded action normalizes to canonical {@code ${blog.password}}.
     * Demonstrates GitLab issue #135.
     */
    @Test
    public void testSensitiveVariableUnbracketedPlaceholderNormalizedAndResolvedInToolExecutionWhilePreservingCanonicalPlaceholderInRecording() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        final AtomicReference<String> executedText = new AtomicReference<>();
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("fill", "Fills input field", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedText.set(call.arguments().path("text").asText());
                return ToolResult.success(call.callId(), "{\"status\": \"SUCCESS\", \"value\": \"" + call.arguments().path("text").asText() + "\"}");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Goal reached");
            }
        });

        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("blog.password", "demoSecret123", true);
        this.context = new ExecutionContext(sessionData);

        final PlaybookStep step = new PlaybookStep("Type '${blog.password}' into the search field");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Type '${blog.password}' into the search field");

        final AtomicInteger turn = new AtomicInteger(0);
        final List<ChatMessage> capturedConversation = new ArrayList<>();
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            capturedConversation.clear();
            if (req.messages() != null)
            {
                capturedConversation.addAll(req.messages());
            }
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse(
                    "{\"thought\":\"typing password\",\"tool_call\":{\"name\":\"fill\",\"arguments\":{\"selector\":\"#search\",\"text\":\"$blog.password\"}}}",
                    new TokenUsage(10, 10, 20),
                    "mock"
                );
            }
            return new LlmResponse(
                "{\"thought\":\"finished\",\"tool_call\":{\"name\":\"complete_step\",\"arguments\":{\"summary\":\"Filled secret and completed\"}}}",
                new TokenUsage(10, 10, 20),
                "mock"
            );
        };

        final AgentToolLoopStep loopStep = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        loopStep.execute(this.context);

        // 1. Tool execution must receive the actual resolved secret value (not literal "$blog.password")
        Assertions.assertEquals("demoSecret123", executedText.get());

        // 2. Playbook recording must retain the normalized canonical placeholder "${blog.password}"
        final List<?> executedCalls = (List<?>) this.context.getTransientData().get(AgentToolLoopStep.KEY_EXECUTED_TOOL_CALLS);
        Assertions.assertNotNull(executedCalls);
        Assertions.assertEquals(1, executedCalls.size());
        final ToolCall recordedCall = (ToolCall) executedCalls.get(0);
        Assertions.assertEquals("${blog.password}", recordedCall.arguments().path("text").asText());

        // 3. Multi-turn conversation messages must not leak the raw secret back to the LLM
        for (final ChatMessage msg : capturedConversation)
        {
            if (msg.content() != null)
            {
                Assertions.assertFalse(msg.content().contains("demoSecret123"),
                    "Conversation history leaked raw secret to LLM: " + msg.content());
            }
        }
    }

    @Test
    public void testSensitiveVariableMaskedOverWireAndUnmaskedInResponseThroughMockLlmProvider() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        final AtomicReference<String> executedText = new AtomicReference<>();
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("fill", "Fills input field", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                final String text = call.arguments().path("text").asText();
                executedText.set(text);
                final ObjectNode res = MAPPER.createObjectNode();
                res.put("status", "SUCCESS");
                res.put("value", text);
                return ToolResult.success(call.callId(), res.toString());
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Goal reached");
            }
        });

        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("blog.password", "demoSecret123", true);

        final MockLlmProvider mockLlm = new MockLlmProvider();
        // Turn 1: LLM outputs tool_call referencing masked placeholder [MASKED_VAR_blog.password]
        mockLlm.addResponse(new LlmResponse(
            "{\"thought\":\"typing masked password\",\"tool_call\":{\"name\":\"fill\",\"arguments\":{\"selector\":\"#search\",\"text\":\"[MASKED_VAR_blog.password]\"}}}",
            new TokenUsage(10, 10, 20),
            "mock"
        ));
        // Turn 2: complete step
        mockLlm.addResponse(new LlmResponse(
            "{\"thought\":\"finished\",\"tool_call\":{\"name\":\"complete_step\",\"arguments\":{\"summary\":\"Done\"}}}",
            new TokenUsage(10, 10, 20),
            "mock"
        ));

        final LlmRegistry llmRegistry = new LlmRegistry();
        llmRegistry.setDefaultProvider(mockLlm);
        final AiSession session = AiSession.mock(ExecutionMode.LLM_ONLY, sessionData, llmRegistry, new ExecutionEventBus(), new MockTargetExecutor());

        this.context = session.getExecutionContext();
        this.context.getTransientData().put(ExecutionContext.KEY_SESSION, session);

        // Instruction given with raw secret (as prepared by ExecuteActionsStep after variable resolution)
        final PlaybookStep step = new PlaybookStep("Type 'demoSecret123' into the search field");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Type 'demoSecret123' into the search field");

        final AgentToolLoopStep loopStep = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), null, 30);
        loopStep.execute(this.context);

        // A. Wire verification: Outbound request to LLM was masked; model wire request contained [MASKED_VAR_blog.password] and NOT demoSecret123
        final LlmRequest lastWireRequest = mockLlm.getLastRequest();
        Assertions.assertNotNull(lastWireRequest);
        Assertions.assertTrue(lastWireRequest.userMessage().contains("[MASKED_VAR_blog.password]"));
        Assertions.assertFalse(lastWireRequest.userMessage().contains("demoSecret123"));

        // B. Tool execution: Must receive the dynamically resolved secret value "demoSecret123"
        Assertions.assertEquals("demoSecret123", executedText.get());

        // C. Recording: Must record the variable placeholder "${blog.password}"
        final List<?> executedCalls = (List<?>) this.context.getTransientData().get(AgentToolLoopStep.KEY_EXECUTED_TOOL_CALLS);
        Assertions.assertNotNull(executedCalls);
        Assertions.assertEquals(1, executedCalls.size());
        final ToolCall recordedCall = (ToolCall) executedCalls.get(0);
        Assertions.assertEquals("${blog.password}", recordedCall.arguments().path("text").asText());
    }

    @Test
    public void testSingleShotActionWithUnresolvableVariableFallsBackToInteractiveLoop() throws Exception
    {
        this.context = new ExecutionContext(new SessionData());
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("type", "Types text", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Typed text");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Goal reached");
            }
        });

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                // Single-shot action proposing an unresolvable variable
                return new LlmResponse("{\"thought\":\"typing unresolvable var\",\"action\":\"TYPE\",\"target\":\"#input\",\"value\":\"${unresolvedVar}\"}", new TokenUsage(10, 10, 20), "mock");
            }
            // Turn 2: Fallback to interactive agent loop and complete step
            return new LlmResponse("{\"thought\":\"recovering via interactive tool\",\"tool_call\":{\"name\":\"complete_step\",\"arguments\":{\"summary\":\"Recovered via interactive loop\"}}}", new TokenUsage(10, 10, 20), "mock");
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Type the value");

        step.execute(this.context);

        Assertions.assertEquals("Recovered via interactive loop", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        Assertions.assertEquals(2, turn.get());
    }

    @Test
    public void testSingleShotBatchPreservesPrecedingExecutedCallsWhenSubsequentActionFailsWithUnresolvableVariable() throws Exception
    {
        this.context = new ExecutionContext(new SessionData());
        final MockTargetExecutor executor = new MockTargetExecutor();
        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                // Batch of 2 single-shot actions: first succeeds via executor, second has unresolvable var
                return new LlmResponse("{\"actions\":[{\"action\":\"CLICK\",\"target\":\"#btn\"},{\"action\":\"TYPE\",\"target\":\"#input\",\"value\":\"${missingVar}\"}]}", new TokenUsage(10, 10, 20), "mock");
            }
            // Turn 2: Fallback to interactive complete_step
            final String turn2Prompt = req.messages().get(req.messages().size() - 1).content();
            Assertions.assertTrue(turn2Prompt.contains("1 preceding action(s) (click) in this single-shot batch were already executed in the browser. Do not repeat them."),
                    "Fallback feedback message must inform the model of previously executed action names");
            Assertions.assertTrue(turn2Prompt.contains("Action 'type' execution failed"),
                    "Fallback feedback message must identify the failing action name");
            return new LlmResponse("{\"thought\":\"completing\",\"tool_call\":{\"name\":\"complete_step\",\"arguments\":{\"summary\":\"Done\"}}}", new TokenUsage(10, 10, 20), "mock");
        };

        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Goal reached");
            }
        });

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        final PlaybookStep playbookStep = new PlaybookStep("Perform batch action");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Perform batch action");

        step.execute(this.context);

        Assertions.assertEquals(1, executor.getExecutedActions().size(), "Action 1 must have run against the SUT via executor");
        final List<ToolCall> recordedCalls = playbookStep.getToolCalls();
        Assertions.assertTrue(recordedCalls.stream().anyMatch(c -> "click".equalsIgnoreCase(c.toolName())),
                "Action 1 must be preserved in recorded toolCalls and not erased by executedCalls.clear()");
    }

    @Test
    public void testSingleShotActionExecutedEventDispatchesMaskedRawAction() throws Exception
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("user.password", "secretPassword123", true);

        final AtomicReference<Action> capturedCanonicalAction = new AtomicReference<>();
        final AtomicReference<Action> capturedResolvedAction = new AtomicReference<>();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        eventBus.registerListener(event -> {
            if (event instanceof ActionExecutedEvent aee)
            {
                capturedCanonicalAction.set(aee.getAction());
                capturedResolvedAction.set(aee.getResolvedAction());
            }
        });

        final MockLlmProvider mockLlm = new MockLlmProvider();
        mockLlm.addResponse(new LlmResponse("{\"action\":\"TYPE\",\"target\":\"#pwd\",\"value\":\"${user.password}\"}", new TokenUsage(10, 10, 20), "mock"));
        final LlmRegistry llmRegistry = new LlmRegistry();
        llmRegistry.setDefaultProvider(mockLlm);
        final MockTargetExecutor executor = new MockTargetExecutor();
        final AiSession session = AiSession.mock(ExecutionMode.LLM_ONLY, sessionData, llmRegistry, eventBus, executor);

        this.context = session.getExecutionContext();
        this.context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Enter password");
        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), null, 30);
        step.execute(this.context);

        Assertions.assertNotNull(capturedCanonicalAction.get(), "ActionExecutedEvent must be dispatched");
        Assertions.assertEquals("${user.password}", capturedCanonicalAction.get().getValue(), "action (canonical) in event must retain variable placeholder without leaking secret");
        Assertions.assertNotNull(capturedResolvedAction.get(), "resolvedAction must be populated in ActionExecutedEvent");
        Assertions.assertEquals("${user.password}", capturedResolvedAction.get().getValue(), "resolvedAction in event must retain variable placeholder without leaking secret");
    }

    @Test
    public void testSingleShotToolPathRetainsSensitivePlaceholderInActionExecutedEventWhileExecutingSecret() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        final AtomicReference<String> executedText = new AtomicReference<>();
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("fill", "Fills field", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedText.set(call.arguments().path("text").asText());
                return ToolResult.success(call.callId(), "{\"status\":\"ok\"}");
            }
        });

        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("user.password", "secretPassword123", true);

        final AtomicReference<ActionExecutedEvent> capturedEvent = new AtomicReference<>();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        eventBus.registerListener(event ->
        {
            if (event instanceof final ActionExecutedEvent aee)
            {
                capturedEvent.set(aee);
            }
        });

        final MockLlmProvider mockLlm = new MockLlmProvider();
        mockLlm.addResponse(new LlmResponse("{\"action\":\"TYPE\",\"target\":\"#pwd\",\"value\":\"${user.password}\"}", new TokenUsage(10, 10, 20), "mock"));
        final LlmRegistry llmRegistry = new LlmRegistry();
        llmRegistry.setDefaultProvider(mockLlm);
        final AiSession session = AiSession.mock(ExecutionMode.LLM_ONLY, sessionData, llmRegistry, eventBus, new MockTargetExecutor());

        this.context = session.getExecutionContext();
        this.context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Enter password");

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), null, 30);
        step.execute(this.context);

        Assertions.assertEquals("secretPassword123", executedText.get(), "Registered AiTool must execute with resolved secret");
        final ActionExecutedEvent event = capturedEvent.get();
        Assertions.assertNotNull(event, "ActionExecutedEvent must be dispatched");
        Assertions.assertEquals("${user.password}", event.getAction().getValue());
        Assertions.assertEquals("${user.password}", event.getResolvedAction().getValue(),
                "resolvedAction in event must retain variable placeholder without leaking secret");
    }

    @Test
    public void testInteractiveLoopRetainsSensitivePlaceholderAndExpandsNonSensitiveInResolvedAction() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        final AtomicReference<String> executedText = new AtomicReference<>();
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("fill", "Fills field", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedText.set(call.arguments().path("text").asText());
                return ToolResult.success(call.callId(), "{\"status\":\"ok\"}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Done");
            }
        });

        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("user.name", "alice", false);
        sessionData.putDynamic("user.password", "secretPassword123", true);

        final List<ActionExecutedEvent> events = new ArrayList<>();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        eventBus.registerListener(event ->
        {
            if (event instanceof final ActionExecutedEvent aee)
            {
                events.add(aee);
            }
        });

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            if (turn.incrementAndGet() == 1)
            {
                return new LlmResponse(
                        "{\"thought\":\"filling credentials\",\"tool_call\":{\"name\":\"fill\",\"arguments\":{\"selector\":\"#creds\",\"text\":\"${user.name}:${user.password}\"}}}",
                        new TokenUsage(10, 10, 20),
                        "mock");
            }
            return new LlmResponse(
                    "{\"thought\":\"done\",\"tool_call\":{\"name\":\"complete_step\",\"arguments\":{\"summary\":\"Filled\"}}}",
                    new TokenUsage(10, 10, 20),
                    "mock");
        };

        final AiSession session = AiSession.mock(ExecutionMode.LLM_ONLY, sessionData, new LlmRegistry(), eventBus, new MockTargetExecutor());
        this.context = session.getExecutionContext();
        this.context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Enter credentials");

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("alice:secretPassword123", executedText.get(), "Tool must execute with all resolved variables");
        Assertions.assertEquals(1, events.size(), "One ActionExecutedEvent must be dispatched");
        Assertions.assertEquals("${user.name}:${user.password}", events.get(0).getAction().getValue());
        Assertions.assertEquals("alice:${user.password}", events.get(0).getResolvedAction().getValue(),
                "resolvedAction must expand non-sensitive variables while keeping sensitive placeholder masked");
    }

    @Test
    public void testResolvedActionScrubsLiteralSecretEmittedDirectlyByLlm() throws Exception
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("user.password", "secretPassword123", true);

        final AtomicReference<ActionExecutedEvent> capturedEvent = new AtomicReference<>();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        eventBus.registerListener(event ->
        {
            if (event instanceof final ActionExecutedEvent aee)
            {
                capturedEvent.set(aee);
            }
        });

        final MockLlmProvider mockLlm = new MockLlmProvider();
        mockLlm.addResponse(new LlmResponse("{\"action\":\"TYPE\",\"target\":\"#pwd\",\"value\":\"secretPassword123\"}", new TokenUsage(10, 10, 20), "mock"));
        final LlmRegistry llmRegistry = new LlmRegistry();
        llmRegistry.setDefaultProvider(mockLlm);
        final MockTargetExecutor executor = new MockTargetExecutor();
        final AiSession session = AiSession.mock(ExecutionMode.LLM_ONLY, sessionData, llmRegistry, eventBus, executor);

        this.context = session.getExecutionContext();
        this.context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Enter password");
        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), null, 30);
        step.execute(this.context);

        final ActionExecutedEvent event = capturedEvent.get();
        Assertions.assertNotNull(event);
        Assertions.assertEquals("${user.password}", event.getAction().getValue());
        Assertions.assertEquals("${user.password}", event.getResolvedAction().getValue(),
                "Literal secret in resolvedAction must be scrubbed to placeholder");
    }

    @Test
    public void testStepReasoningAndActionReasoningPopulatedFromCompleteStepSummary() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_click", "Click", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Clicked");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final PlaybookStep playbookStep = new PlaybookStep("Search for product");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Search for product");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-1", "mock_click", MAPPER.createObjectNode().put("target", "#search-button"))));
            }
            else
            {
                return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-2", "complete_step", MAPPER.createObjectNode().put("summary", "Searched for shoes and results loaded"))));
            }
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Searched for shoes and results loaded", playbookStep.getReasoning());
        Assertions.assertTrue(playbookStep.getReasonings().contains("Searched for shoes and results loaded"));
        Assertions.assertFalse(playbookStep.getActions().isEmpty(), "PlaybookStep should have actions from executed tool calls");
        Assertions.assertEquals("Searched for shoes and results loaded", playbookStep.getActions().get(0).getReasoning());
    }

    @Test
    public void testMultiTurnActionsRetainIndividualTurnThoughtsWhenStepCompletesWithSummary() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_click", "Click", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Clicked");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_type", "Type", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Typed");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final PlaybookStep playbookStep = new PlaybookStep("Search and filter");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Search and filter");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Clicking search bar to focus", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-1", "mock_click", MAPPER.createObjectNode().put("target", "#search-bar"))),
                        "Focusing on search input field");
            }
            else if (t == 2)
            {
                return new LlmResponse("Typing shoes into input", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-2", "mock_type", MAPPER.createObjectNode().put("target", "#search-bar").put("value", "shoes"))),
                        "Entering search keyword shoes");
            }
            else
            {
                return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-3", "complete_step", MAPPER.createObjectNode().put("summary", "Searched for shoes successfully"))),
                        "Verification satisfied");
            }
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Searched for shoes successfully", playbookStep.getReasoning());
        Assertions.assertEquals(2, playbookStep.getActions().size());
        Assertions.assertEquals("Focusing on search input field", playbookStep.getActions().get(0).getReasoning());
        Assertions.assertEquals("Entering search keyword shoes", playbookStep.getActions().get(1).getReasoning());
        Assertions.assertTrue(playbookStep.getReasonings().contains("Focusing on search input field"));
        Assertions.assertTrue(playbookStep.getReasonings().contains("Entering search keyword shoes"));
        Assertions.assertTrue(playbookStep.getReasonings().contains("Searched for shoes successfully"));
    }

    @Test
    public void testTurnThoughtsRecordedInPlaybookStepReasonings() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_click", "Click", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Clicked");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final PlaybookStep playbookStep = new PlaybookStep("Click search");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click search");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Clicking search", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-1", "mock_click", MAPPER.createObjectNode())), "Analyzing search button location");
            }
            else
            {
                return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-2", "complete_step", MAPPER.createObjectNode().put("summary", "Search button clicked"))),
                        "Search results confirmed");
            }
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Search button clicked", playbookStep.getReasoning());
        Assertions.assertTrue(playbookStep.getReasonings().contains("Analyzing search button location"));
        Assertions.assertTrue(playbookStep.getReasonings().contains("Search results confirmed"));
    }

    @Test
    public void testCompleteStepWithoutSummaryPreservesPriorTurnReasoning() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_click", "Click", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Clicked");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final PlaybookStep playbookStep = new PlaybookStep("Navigate and finish");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Navigate and finish");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Navigating to dashboard", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-1", "mock_click", MAPPER.createObjectNode())), "Navigating to dashboard and dismissing cookies");
            }
            else
            {
                // complete_step with empty arguments (no summary provided)
                return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-2", "complete_step", MAPPER.createObjectNode())), null);
            }
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        // Pre-existing rich reasoning must NOT be clobbered by "Goal completed"
        Assertions.assertEquals("Navigating to dashboard and dismissing cookies", playbookStep.getReasoning());
        Assertions.assertFalse(playbookStep.getReasonings().contains("Goal completed"), "Dummy string 'Goal completed' must not be added to reasonings list");
    }

    @Test
    public void testFinalTurnAssistantThoughtHonoredOnCompleteStep() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_click", "Click", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Clicked");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final PlaybookStep playbookStep = new PlaybookStep("Filter products");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Filter products");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Opening filter", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-1", "mock_click", MAPPER.createObjectNode())), "Opening filter drawer");
            }
            else
            {
                // Concluding turn with thought but complete_step without summary argument
                return new LlmResponse("Step complete", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-2", "complete_step", MAPPER.createObjectNode())), "Filters applied and item count verified");
            }
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Filters applied and item count verified", playbookStep.getReasoning());
        Assertions.assertTrue(playbookStep.getReasonings().contains("Opening filter drawer"));
        Assertions.assertTrue(playbookStep.getReasonings().contains("Filters applied and item count verified"));
    }

    @Test
    public void testFailStepAutoEscalatesOnceBelowRichThenThrowsConclusiveFailure()
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<div>Initial LEAN DOM</div>", Collections.emptyList(), "lean-hash"));
        executor.enqueueState(new BrowserSutState("<div>Rich DOM content</div>", Collections.emptyList(), "rich-hash"));
        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.LEAN);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click on first available product");

        final AtomicInteger turn = new AtomicInteger(0);
        final List<String> seenPrompts = new ArrayList<>();
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turn.incrementAndGet();
            final ChatMessage lastMsg = req.messages().get(req.messages().size() - 1);
            seenPrompts.add(lastMsg.content());
            final ObjectNode failArgs = MAPPER.createObjectNode();
            failArgs.put("reason", t == 1 ? "Product grid not visible in LEAN DOM" : "CAPTCHA challenge blocking page");
            return new LlmResponse("Failing step", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("f-" + t, "fail_step", failArgs)), "Blocked by CAPTCHA");
        };

        // Default registry includes fail_step out of the box
        final AgentToolLoopStep step = new AgentToolLoopStep(null, (call, tc) -> InterceptionVerdict.allow("ok"), caller, 30);

        final ConclusiveFailureException ex = Assertions.assertThrows(
                ConclusiveFailureException.class,
                () -> step.execute(this.context));

        Assertions.assertEquals(2, turn.get(), "fail_step below RICH with 0 prior tools must auto-escalate once before failing");
        Assertions.assertEquals(ContextLevel.RICH, this.context.getTransientData().get(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL));
        Assertions.assertTrue(seenPrompts.get(1).contains("Rich DOM content"), "Turn 2 must receive escalated RICH DOM");
        Assertions.assertTrue(ex.getMessage().contains("CAPTCHA challenge blocking page"));
    }

    @Test
    public void testFailStepAtRichBreaksImmediatelySanitizesSecretsAndCapturesVisualState()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("apiSecret", "TOP_SECRET_KEY_777", true);
        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<div>404 Not Found</div>", Collections.emptyList(), "rich-text-hash"));
        executor.enqueueState(new BrowserSutState(
                "404 page",
                List.of(new SutAttachment("image/png", "failure.png", "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=")),
                "vis-hash"));

        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final AtomicBoolean visualCaptured = new AtomicBoolean(false);
        eventBus.registerListener(event ->
        {
            if (event instanceof final StateCapturedEvent sce
                    && sce.getState() != null
                    && sce.getState().getAttachments() != null
                    && !sce.getState().getAttachments().isEmpty())
            {
                visualCaptured.set(true);
            }
        });

        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), eventBus, executor);
        final ExecutionContext richContext = session.getExecutionContext();
        final PlaybookStep pbStep = new PlaybookStep("Click checkout");
        richContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        richContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        richContext.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, pbStep);
        richContext.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.RICH);
        richContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click checkout");

        final AtomicInteger turns = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            turns.incrementAndGet();
            final ObjectNode failArgs = MAPPER.createObjectNode();
            failArgs.put("reason", "404 Not Found with token TOP_SECRET_KEY_777");
            return new LlmResponse("404 detected", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("f-1", "fail_step", failArgs)), "404 page");
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(null, (call, tc) -> InterceptionVerdict.allow("ok"), caller, 30);

        final ConclusiveFailureException ex = Assertions.assertThrows(
                ConclusiveFailureException.class,
                () -> step.execute(richContext));

        Assertions.assertEquals(1, turns.get(), "fail_step at RICH must fail immediately on Turn 1");
        Assertions.assertFalse(ex.getMessage().contains("TOP_SECRET_KEY_777"), "Sensitive values must be masked in failure message");
        Assertions.assertTrue(visualCaptured.get(), "Failure screenshot event must be captured when none was present on turn");
        Assertions.assertTrue(pbStep.getToolCalls() == null || pbStep.getToolCalls().isEmpty(),
                "fail_step must not be persisted into recorded companion toolCalls");
        Assertions.assertTrue(pbStep.getActions() == null || pbStep.getActions().isEmpty(),
                "fail_step must not be persisted into recorded companion actions");
    }

    @Test
    public void testFailStepSingleShotJsonFallbackTokenGraceAndCoProposalSafety()
    {
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.RICH);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click buy now");

        // 1. JSON text fallback {"tool":"fail_step",...} within 20% token grace (110 tokens vs maxTokens=100) must throw ConclusiveFailureException, never auto-pass or TokenBudgetExceededException
        final AgentLoopLlmCaller singleShotJsonCaller = (req, ctx) ->
                new LlmResponse("{\"action\":\"fail_step\",\"reason\":\"500 Internal Server Error\"}", new TokenUsage(90, 20, 110), "mock");

        final AgentToolLoopStep graceStep = new AgentToolLoopStep(
                null, (call, tc) -> InterceptionVerdict.allow("ok"), singleShotJsonCaller, 30, 15, 100);

        final ConclusiveFailureException ex1 = Assertions.assertThrows(
                ConclusiveFailureException.class,
                () -> graceStep.execute(this.context));
        Assertions.assertTrue(ex1.getMessage().contains("500 Internal Server Error"));

        // 2. Co-proposal [fail_step, complete_step] must fail rather than completing
        final AgentLoopLlmCaller coProposedCaller = (req, ctx) ->
        {
            final ObjectNode failArgs = MAPPER.createObjectNode();
            failArgs.put("reason", "Element blocked by active bot challenge");
            return new LlmResponse("Blocked", new TokenUsage(10, 10, 20), "mock",
                    List.of(
                            new ToolCall("f-1", "fail_step", failArgs),
                            new ToolCall("c-1", "complete_step", MAPPER.createObjectNode())),
                    "Blocked");
        };
        final AgentToolLoopStep coStep = new AgentToolLoopStep(
                null, (call, tc) -> InterceptionVerdict.allow("ok"), coProposedCaller, 30);

        Assertions.assertThrows(ConclusiveFailureException.class, () -> coStep.execute(this.context));
    }

    @Test
    public void testMultiTurnInterceptorRetryThenRejectThrowsAssertionError()
    {
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click on first available product");
        final AtomicInteger turns = new AtomicInteger(0);

        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turns.incrementAndGet();
            final ObjectNode navArgs = MAPPER.createObjectNode();
            navArgs.put("url", "https://www.ifolor.ch");
            return new LlmResponse("Navigating away", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("n-" + t, "navigate", navArgs)), "Trying Swiss site");
        };

        final ToolInterceptor twoStrikeInterceptor = (call, tc) -> turns.get() == 1
                ? InterceptionVerdict.retryWithFeedback(
                        call.callId(),
                        "Unauthorized external navigation",
                        "First unauthorized external navigation warning")
                : InterceptionVerdict.reject(call.callId(), "Unauthorized external navigation");

        final AgentToolLoopStep step = new AgentToolLoopStep(null, twoStrikeInterceptor, caller, 30);

        final AssertionError ex = Assertions.assertThrows(
                AssertionError.class,
                () -> step.execute(this.context));
        Assertions.assertEquals(2, turns.get(), "First strike must feed warning back to LLM; second strike must reject");
        Assertions.assertTrue(ex.getMessage().contains("Unauthorized external navigation"));
    }

    @Test
    public void testSystemPromptAndFallbackIncludeFailStepAndQaExecutorGuidance()
    {
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click login");
        final List<List<ChatMessage>> seenConversations = new ArrayList<>();
        final AtomicInteger turn = new AtomicInteger(0);

        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            seenConversations.add(new ArrayList<>(req.messages()));
            if (turn.incrementAndGet() == 1)
            {
                return new LlmResponse("Plain text without tool call", new TokenUsage(10, 10, 20), "mock");
            }
            return new LlmResponse("Still no tool call", new TokenUsage(10, 10, 20), "mock");
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(null, (call, tc) -> InterceptionVerdict.allow("ok"), caller, 30);
        Assertions.assertThrows(InvalidAgentResponseException.class, () -> step.execute(this.context));

        final String systemPrompt = seenConversations.get(0).get(0).content();
        Assertions.assertTrue(systemPrompt.contains("fail_step"), "System prompt must reference fail_step");
        final String fallbackWarning = seenConversations.get(1).get(seenConversations.get(1).size() - 1).content();
        Assertions.assertTrue(fallbackWarning.contains("fail_step"), "Malformed-response fallback prompt must offer fail_step");
    }

    @Test
    public void testPureVisualCheckOmitsFailStepWhileInteractiveVisualStepRetainsIt()
    {
        final AgentToolLoopStep step = new AgentToolLoopStep(null, (call, tc) -> InterceptionVerdict.allow("ok"), (req, ctx) -> null, 30);

        // Pure visual verification step: Stage 1 only prepares viewport via [scroll, complete_step]
        final ExecutionContext pureVisualCtx = new ExecutionContext(new SessionData());
        pureVisualCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Verify hero banner layout matches brand style");
        final List<String> pureVisualTools = step.filterTools(true, pureVisualCtx).stream()
                .map(ToolDefinition::name)
                .toList();
        Assertions.assertFalse(pureVisualTools.contains("fail_step"),
                "Pure (visual) verification step must omit fail_step so Stage 2 VerifyOperationStep always runs");
        Assertions.assertTrue(pureVisualTools.contains("complete_step"));

        // Interactive visual step: hasInteractive == true -> retains fail_step
        final ExecutionContext interactiveVisualCtx = new ExecutionContext(new SessionData());
        interactiveVisualCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click #openModal and visually verify dialog");
        interactiveVisualCtx.getTransientData().put(ExecutionContext.KEY_INTERNAL_MILESTONES,
                List.of("Click #openModal", "Visually verify dialog"));
        final List<String> interactiveVisualTools = step.filterTools(true, interactiveVisualCtx).stream()
                .map(ToolDefinition::name)
                .toList();
        Assertions.assertTrue(interactiveVisualTools.contains("fail_step"),
                "Interactive (visual) step must retain fail_step in case the interactive action is blocked");
    }

    @Test
    public void testFailStepEscalationOnBlankWhiteScreenAttachesEmptyDomMarker()
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("", Collections.emptyList(), "empty-lean"));
        executor.enqueueState(new BrowserSutState("", Collections.emptyList(), "empty-rich"));
        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.LEAN);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click checkout");

        final List<ChatMessage> turn2Messages = new ArrayList<>();
        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turn.incrementAndGet();
            if (t == 2)
            {
                turn2Messages.addAll(req.messages());
            }
            final ObjectNode failArgs = MAPPER.createObjectNode();
            failArgs.put("reason", "Blank HTTP 500 white screen");
            return new LlmResponse("Blank page", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("f-" + t, "fail_step", failArgs)), "Blank page");
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(null, (call, tc) -> InterceptionVerdict.allow("ok"), caller, 30);

        Assertions.assertThrows(ConclusiveFailureException.class, () -> step.execute(this.context));
        Assertions.assertEquals(2, turn.get());
        final ChatMessage lastMsgOnTurn2 = turn2Messages.get(turn2Messages.size() - 1);
        Assertions.assertEquals(Role.USER, lastMsgOnTurn2.role(),
                "Turn 2 after blank-page RICH escalation must end with a USER state message");
        Assertions.assertTrue(lastMsgOnTurn2.content().contains("[DOM empty or omitted]"),
                "Blank-page escalation must explicitly attach [DOM empty or omitted]");
    }

    @Test
    public void testSingleShotBlockedActionPreservesPriorExecutedCallsAndSurfacesGuardRecommendation() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final AtomicInteger clickExecutions = new AtomicInteger(0);
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("click", "Clicks element", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                clickExecutions.incrementAndGet();
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("navigate", "Navigates URL", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                throw new AssertionError("Blocked navigate must not execute");
            }
        });

        final PlaybookStep pbStep = new PlaybookStep("Click #menu and open cart");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, pbStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click #menu and open cart");

        final AtomicInteger turn = new AtomicInteger(0);
        final List<String> seenFeedback = new ArrayList<>();
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                // Multi-action single-shot JSON {"actions":[...]}: click succeeds, then navigate is blocked by guard
                return new LlmResponse(
                        "{\"actions\":[{\"action\":\"click\",\"selector\":\"#menu\"},{\"action\":\"navigate\",\"url\":\"https://evil.example.com\"}]}",
                        new TokenUsage(15, 15, 30),
                        "mock");
            }
            seenFeedback.add(req.messages().get(req.messages().size() - 1).content());
            return new LlmResponse("Clicking cart link instead and completing", new TokenUsage(10, 10, 20), "mock",
                    List.of(
                            new ToolCall("c-2", "click", MAPPER.createObjectNode().put("selector", "#cart-link")),
                            new ToolCall("done", "complete_step", MAPPER.createObjectNode().put("summary", "Opened cart via UI"))));
        };

        final ToolInterceptor navGuard = (call, tc) -> "navigate".equals(call.toolName())
                ? InterceptionVerdict.retryWithFeedback(call.callId(), "Blocked URL", "Use exact URL or on-page UI elements")
                : InterceptionVerdict.allow("ok");

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, navGuard, caller, 5);
        step.execute(this.context);

        Assertions.assertEquals(2, clickExecutions.get(), "Both the initial #menu click and the Turn 2 #cart-link click executed");
        Assertions.assertEquals(2, pbStep.getToolCalls().size(),
                "Previously executed single-shot #menu click must NOT be wiped when subsequent navigate falls back to interactive mode");
        Assertions.assertTrue(seenFeedback.get(0).contains("Use exact URL or on-page UI elements"),
                "Single-shot fallback prompt must include the guard's recommendation payload");
    }

    /**
     * Registers a simple mock tool that always returns a successful {@link ToolResult}.
     *
     * @param name          the tool name
     * @param description   the tool description
     * @param resultContent the JSON or text result payload
     */
    private void registerMockSuccessTool(final String name, final String description, final String resultContent)
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition(name, description, schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), resultContent);
            }
        });
    }

    /**
     * Populates transient execution context fields for a playbook step instruction.
     *
     * @param rawInstruction      raw instruction including tags such as (optional)
     * @param resolvedInstruction tag-stripped instruction visible to the LLM
     */
    private void configurePlaybookStep(final String rawInstruction, final String resolvedInstruction)
    {
        final PlaybookStep pbStep = new PlaybookStep(rawInstruction);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, pbStep);
        this.context.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", rawInstruction);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, resolvedInstruction);
    }

    @Test
    public void testOptionalStepZeroActionCompleteStepChallengedThenFailStep()
    {
        registerMockSuccessTool("query_dom", "Queries DOM", "{\"status\":\"SUCCESS\",\"action\":\"query_dom\",\"matches\":[]}");
        configurePlaybookStep(
                "Click the optional button #non-existent-button (optional)",
                "Click the optional button #non-existent-button");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                final String systemPrompt = req.messages().get(0).content();
                Assertions.assertTrue(systemPrompt.contains("'query_dom' returns 0 matches"),
                        "Rule 3 must explicitly address missing targets when query_dom returns 0 matches");
                Assertions.assertTrue(systemPrompt.contains("invoke 'fail_step' instead"),
                        "Rule 3 must require fail_step rather than complete_step");
                return new LlmResponse("Inspecting DOM for button", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("q-1", "query_dom", MAPPER.createObjectNode().put("query", "#non-existent-button"))));
            }
            if (t == 2)
            {
                return new LlmResponse("Skipping optional button", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-2", "complete_step", MAPPER.createObjectNode().put("summary", "Button not found, skipping"))));
            }
            final List<ChatMessage> messages = req.messages();
            final String feedback = messages.get(messages.size() - 1).content();
            Assertions.assertTrue(feedback.contains("Cannot complete step yet: no action or assertion has been executed"),
                    "Optional step with 0 executed actions must challenge complete_step once");
            Assertions.assertTrue(feedback.contains("'fail_step'"),
                    "Rejection feedback must explicitly instruct invoke 'fail_step'");
            return new LlmResponse("Reporting missing button failure", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("f-3", "fail_step", MAPPER.createObjectNode().put("reason", "Target #non-existent-button not found"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(
                this.registry, (call, tc) -> InterceptionVerdict.allow("ok"), caller, 10);

        final ConclusiveFailureException thrown = Assertions.assertThrows(
                ConclusiveFailureException.class,
                () -> step.execute(this.context));
        Assertions.assertEquals(3, turn.get(), "Loop must execute query_dom, challenge complete_step, and process fail_step");
        Assertions.assertTrue(thrown.getMessage().contains("Target #non-existent-button not found"));
    }

    @Test
    public void testOptionalStepZeroActionCompleteStepConfirmedForConditionalSkip() throws Exception
    {
        registerMockSuccessTool("query_dom", "Queries DOM", "{\"status\":\"SUCCESS\",\"action\":\"query_dom\",\"matches\":[]}");
        configurePlaybookStep(
                "Close the VIP dialog when open (optional)",
                "Close the VIP dialog when open");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Checking for VIP dialog", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("q-1", "query_dom", MAPPER.createObjectNode().put("query", "VIP dialog"))));
            }
            if (t == 2)
            {
                return new LlmResponse("Dialog absent, skipping", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-2", "complete_step", MAPPER.createObjectNode().put("summary", "VIP dialog is not open"))));
            }
            final List<ChatMessage> messages = req.messages();
            final String feedback = messages.get(messages.size() - 1).content();
            Assertions.assertTrue(feedback.contains("Cannot complete step yet: no action or assertion has been executed"),
                    "Conditional optional step must receive confirmation challenge once");
            return new LlmResponse("Confirmed conditional skip", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("c-3", "complete_step", MAPPER.createObjectNode().put("summary", "VIP dialog is not open"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(
                this.registry, (call, tc) -> InterceptionVerdict.allow("ok"), caller, 10);

        Assertions.assertDoesNotThrow(() -> step.execute(this.context));
        Assertions.assertEquals(3, turn.get(), "Confirmed conditional skip should finish on Turn 3 without tripping thrashing breaker");
        Assertions.assertEquals("VIP dialog is not open",
                this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    @Test
    public void testOptionalStepCoProposedQueryDomAndCompleteStepDeferredAndChallenged()
    {
        registerMockSuccessTool("query_dom", "Queries DOM", "{\"status\":\"SUCCESS\",\"action\":\"query_dom\",\"matches\":[]}");
        configurePlaybookStep(
                "Click the optional button #non-existent-button (optional)",
                "Click the optional button #non-existent-button");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Query and complete", new TokenUsage(10, 10, 20), "mock",
                        List.of(
                                new ToolCall("q-1", "query_dom", MAPPER.createObjectNode().put("query", "#non-existent-button")),
                                new ToolCall("c-1", "complete_step", MAPPER.createObjectNode().put("summary", "Skipping optional click"))
                        ));
            }
            if (t == 2)
            {
                return new LlmResponse("Complete after query", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-2", "complete_step", MAPPER.createObjectNode().put("summary", "Skipping optional click"))));
            }
            final List<ChatMessage> messages = req.messages();
            final String feedback = messages.get(messages.size() - 1).content();
            Assertions.assertTrue(feedback.contains("Cannot complete step yet: no action or assertion has been executed"),
                    "Turn 2 complete_step after deferred co-proposal must be challenged");
            return new LlmResponse("Fail because target missing", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("f-3", "fail_step", MAPPER.createObjectNode().put("reason", "Target #non-existent-button not found"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(
                this.registry, (call, tc) -> InterceptionVerdict.allow("ok"), caller, 10);

        final ConclusiveFailureException thrown = Assertions.assertThrows(
                ConclusiveFailureException.class,
                () -> step.execute(this.context));
        Assertions.assertEquals(3, turn.get(), "Co-proposed complete_step on empty optional step must not short-circuit Turn 1");
        Assertions.assertTrue(thrown.getMessage().contains("Target #non-existent-button not found"));
    }

    @Test
    public void testOptionalVisualStepZeroActionCompleteStepAllowedImmediately() throws Exception
    {
        configurePlaybookStep(
                "Verify banner layout (visual) (optional)",
                "Verify banner layout");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            turn.incrementAndGet();
            return new LlmResponse("Banner visually confirmed", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("c-1", "complete_step", MAPPER.createObjectNode().put("summary", "Visual check passed"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(
                this.registry, (call, tc) -> InterceptionVerdict.allow("ok"), caller, 10);
        step.execute(this.context);

        Assertions.assertEquals(1, turn.get(), "Visual optional step must complete on Turn 1 without challenge");
        Assertions.assertEquals("Visual check passed",
                this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    @Test
    public void testNonOptionalStepZeroActionCompleteStepNotChallenged() throws Exception
    {
        configurePlaybookStep(
                "When discount code is not empty, enter it",
                "When discount code is not empty, enter it");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            turn.incrementAndGet();
            return new LlmResponse("Condition false, completing", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("c-1", "complete_step", MAPPER.createObjectNode().put("summary", "Condition false, skipped"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(
                this.registry, (call, tc) -> InterceptionVerdict.allow("ok"), caller, 10);
        step.execute(this.context);

        Assertions.assertEquals(1, turn.get(), "Non-optional conditional step must complete immediately in 1 turn");
        Assertions.assertEquals("Condition false, skipped",
                this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    @Test
    public void testOptionalStepWithExecutedActionCompletesWithoutChallenge() throws Exception
    {
        registerMockSuccessTool("click", "Clicks element", "{\"status\":\"SUCCESS\"}");
        configurePlaybookStep(
                "Click the button #btn-click (optional)",
                "Click the button #btn-click");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Clicking button", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("a-1", "click", MAPPER.createObjectNode().put("selector", "#btn-click"))));
            }
            return new LlmResponse("Completed optional click", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("c-2", "complete_step", MAPPER.createObjectNode().put("summary", "Button clicked"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(
                this.registry, (call, tc) -> InterceptionVerdict.allow("ok"), caller, 10);
        step.execute(this.context);

        Assertions.assertEquals(2, turn.get(), "Optional step with executed click action must complete on Turn 2 without challenge");
        Assertions.assertEquals("Button clicked",
                this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    @Test
    public void testOptionalCompoundStepWithMilestonesZeroActionCompleteStepConfirmedWithoutThrashing()
    {
        registerMockSuccessTool("query_dom", "Queries DOM", "{\"status\":\"SUCCESS\",\"action\":\"query_dom\",\"matches\":[]}");
        configurePlaybookStep(
                "When promo dialog is open, click dismiss and verify banner closed (optional)",
                "When promo dialog is open, click dismiss and verify banner closed");
        this.context.getTransientData().put(ExecutionContext.KEY_INTERNAL_MILESTONES,
                List.of("click dismiss", "verify banner closed"));

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Checking for promo dialog", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("q-1", "query_dom", MAPPER.createObjectNode().put("query", "promo dialog"))));
            }
            if (t == 2)
            {
                return new LlmResponse("Dialog absent, skipping", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-2", "complete_step", MAPPER.createObjectNode().put("summary", "Promo dialog is not open"))));
            }
            final List<ChatMessage> messages = req.messages();
            final String feedback = messages.get(messages.size() - 1).content();
            Assertions.assertTrue(feedback.contains("Cannot complete step yet: no action or assertion has been executed"),
                    "Compound optional step must receive the empty-optional challenge once");
            Assertions.assertTrue(feedback.contains("click dismiss") && feedback.contains("verify banner closed"),
                    "Challenge feedback on compound optional step must also mention pending milestones");
            return new LlmResponse("Confirmed conditional skip", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("c-3", "complete_step", MAPPER.createObjectNode().put("summary", "Promo dialog is not open"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(
                this.registry, (call, tc) -> InterceptionVerdict.allow("ok"), caller, 10);

        Assertions.assertDoesNotThrow(() -> step.execute(this.context));
        Assertions.assertEquals(3, turn.get(),
                "Confirmed conditional skip on compound optional step must complete on Turn 3 without double-challenge or thrashing");
        Assertions.assertEquals("Promo dialog is not open",
                this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    @Test
    public void testFailStepOnAssertionStepAtRichThrowsAssertionErrorWithSanitizationAndScreenshot()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("apiSecret", "TOP_SECRET_KEY_777", true);
        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<button id='hidden-btn' style='display:none'>Secret Button</button>", Collections.emptyList(), "rich-text-hash"));
        executor.enqueueState(new BrowserSutState(
                "Assert page",
                List.of(new SutAttachment("image/png", "failure.png", "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=")),
                "vis-hash"));

        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final AtomicBoolean visualCaptured = new AtomicBoolean(false);
        eventBus.registerListener(event ->
        {
            if (event instanceof final StateCapturedEvent sce
                    && sce.getState() != null
                    && sce.getState().getAttachments() != null
                    && !sce.getState().getAttachments().isEmpty())
            {
                visualCaptured.set(true);
            }
        });

        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), eventBus, executor);
        final ExecutionContext richContext = session.getExecutionContext();
        final PlaybookStep pbStep = new PlaybookStep("Assert that the hidden 'Secret Button' is visible");
        richContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        richContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        richContext.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, pbStep);
        richContext.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.RICH);
        richContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, pbStep.getInstruction());

        final AtomicInteger turns = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            turns.incrementAndGet();
            final ObjectNode failArgs = MAPPER.createObjectNode();
            failArgs.put("reason", "Hidden button check failed for token TOP_SECRET_KEY_777");
            return new LlmResponse("Secret button is display:none", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("f-1", "fail_step", failArgs)), "Button is hidden");
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(null, (call, tc) -> InterceptionVerdict.allow("ok"), caller, 30);

        final AssertionError ex = Assertions.assertThrows(
                AssertionError.class,
                () -> step.execute(richContext));

        Assertions.assertEquals(1, turns.get(), "fail_step at RICH on assertion step must fail immediately on Turn 1");
        Assertions.assertFalse(ex.getMessage().contains("TOP_SECRET_KEY_777"), "Sensitive values must be masked in failure message");
        Assertions.assertTrue(ex.getMessage().contains("Hidden button check failed"), "Sanitized reason must be preserved");
        Assertions.assertTrue(visualCaptured.get(), "Failure screenshot event must be captured when none was present on turn");
        Assertions.assertTrue(pbStep.getToolCalls() == null || pbStep.getToolCalls().isEmpty(),
                "fail_step must not be persisted into recorded companion toolCalls");
        Assertions.assertTrue(pbStep.getActions() == null || pbStep.getActions().isEmpty(),
                "fail_step must not be persisted into recorded companion actions");
    }

    @Test
    public void testFailStepOnAssertionStepBelowRichAutoEscalatesOnceThenThrowsAssertionError()
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<div>Initial LEAN DOM</div>", Collections.emptyList(), "lean-hash"));
        executor.enqueueState(new BrowserSutState("<div>Rich DOM content</div>", Collections.emptyList(), "rich-hash"));
        final PlaybookStep pbStep = new PlaybookStep("Assert that the non-existent button exists");
        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.LEAN);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, pbStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, pbStep.getInstruction());

        final AtomicInteger turn = new AtomicInteger(0);
        final List<String> seenPrompts = new ArrayList<>();
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turn.incrementAndGet();
            final ChatMessage lastMsg = req.messages().get(req.messages().size() - 1);
            seenPrompts.add(lastMsg.content());
            final ObjectNode failArgs = MAPPER.createObjectNode();
            failArgs.put("reason", t == 1 ? "Missing in LEAN DOM" : "Button #non-existent does not exist in DOM");
            return new LlmResponse("Failing assertion step", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("f-" + t, "fail_step", failArgs)), "Non-existent button absent");
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(null, (call, tc) -> InterceptionVerdict.allow("ok"), caller, 30);

        final AssertionError ex = Assertions.assertThrows(
                AssertionError.class,
                () -> step.execute(this.context));

        Assertions.assertEquals(2, turn.get(), "fail_step below RICH with 0 prior tools must auto-escalate once before failing");
        Assertions.assertEquals(ContextLevel.RICH, this.context.getTransientData().get(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL));
        Assertions.assertTrue(seenPrompts.get(1).contains("Rich DOM content"), "Turn 2 must receive escalated RICH DOM");
        Assertions.assertTrue(ex.getMessage().contains("Button #non-existent does not exist in DOM"));
    }

    @Test
    public void testFailStepAfterUnresolvedAssertionOnImplicitVerificationThrowsAssertionError()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_text", "Asserts text", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.error(call.callId(), "Target element not found in DOM for selector '#welcome'");
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new BrowserSutState("<div id='banner'>Hello</div>", Collections.emptyList(), "lean-hash-1"));
        executor.enqueueState(new BrowserSutState("<div id='banner'>Hello</div>", Collections.emptyList(), "lean-hash-2"));

        final PlaybookStep pbStep = new PlaybookStep("The welcome banner displays 'Goodbye!'");
        this.context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.LEAN);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, pbStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, pbStep.getInstruction());

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Checking banner text", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("a-1", "assert_text", MAPPER.createObjectNode().put("selector", "#welcome"))));
            }
            if (t == 2)
            {
                return new LlmResponse("Expected text Goodbye! is absent", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("f-2", "fail_step", MAPPER.createObjectNode().put("reason", "Expected 'Goodbye!' not displayed"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, (call, tc) -> InterceptionVerdict.allow("ok"), caller, 30);

        final AssertionError ex = Assertions.assertThrows(
                AssertionError.class,
                () -> step.execute(this.context));

        Assertions.assertEquals(2, turn.get(), "fail_step after unresolved assertion must skip auto-escalation and fail on Turn 2");
        Assertions.assertTrue(ex.getMessage().contains("Expected 'Goodbye!' not displayed"));
    }

    @Test
    public void testPlainTextConclusionAfterUnresolvedAssertionThrowsAssertionError()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_element_state", "Asserts state", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.error(call.callId(), "Target element not found in DOM for selector '#missing'");
            }
        });

        final PlaybookStep pbStep = new PlaybookStep("Assert that the non-existent button exists");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, pbStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, pbStep.getInstruction());

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Checking existence", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("a-1", "assert_element_state",
                                MAPPER.createObjectNode().put("selector", "#missing").put("state", "exists"))));
            }
            if (t == 2)
            {
                return new LlmResponse("The element #missing does not exist on the page.",
                        new TokenUsage(10, 10, 20), "mock", Collections.emptyList());
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, (call, tc) -> InterceptionVerdict.allow("ok"), caller, 30);

        final AssertionError ex = Assertions.assertThrows(
                AssertionError.class,
                () -> step.execute(this.context));

        Assertions.assertEquals(2, turn.get());
        Assertions.assertTrue(ex.getMessage().contains("Pending assertion failed"));
        Assertions.assertTrue(ex.getMessage().contains("#missing"));
    }

    @Test
    public void testFailStepOnInteractiveCheckActionStillThrowsConclusiveFailureException()
    {
        final PlaybookStep pbStep = new PlaybookStep("Check the checkbox #disabled-box");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, pbStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, pbStep.getInstruction());
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.RICH);

        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse("Checkbox is disabled", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("f-1", "fail_step",
                                MAPPER.createObjectNode().put("reason", "Checkbox #disabled-box is disabled"))));

        final AgentToolLoopStep step = new AgentToolLoopStep(null, (call, tc) -> InterceptionVerdict.allow("ok"), caller, 30);

        final ConclusiveFailureException ex = Assertions.assertThrows(
                ConclusiveFailureException.class,
                () -> step.execute(this.context));

        Assertions.assertTrue(ex.getMessage().contains("Checkbox #disabled-box is disabled"));
    }

    @Test
    public void testAssertionStepWithSubSecondTimeoutThrowsStepTimeoutExceededExceptionOnTurn2()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_element_state", "Asserts state", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.error(call.callId(), "Target element not found in DOM for selector '#non-existent-element'");
            }
        });

        final PlaybookStep pbStep = new PlaybookStep("Verify that #non-existent-element is visible (timeout:50ms)");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, pbStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, pbStep.getInstruction());

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                // Simulate a live LLM round-trip (> 1s) so Turn 2 hits the 1s ceiling from ceil(50ms / 1000ms)
                Thread.sleep(1100);
                return new LlmResponse("Asserting visibility", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("a-1", "assert_element_state",
                                MAPPER.createObjectNode().put("selector", "#non-existent-element").put("state", "visible"))));
            }
            throw new IllegalStateException("Turn 2 should have timed out before invoking LLM");
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, (call, tc) -> InterceptionVerdict.allow("ok"), caller, 60);

        final StepTimeoutExceededException thrown = Assertions.assertThrows(
                StepTimeoutExceededException.class,
                () -> step.execute(this.context));

        Assertions.assertEquals(1, thrown.getTimeoutSeconds(),
                "(timeout:50ms) should ceil to a 1s wall-clock step timeout");
        Assertions.assertTrue(thrown.getElapsedSeconds() >= 1);
        Assertions.assertTrue(thrown.getMessage().contains("non-existent-element"),
                "Timeout exception message should include instruction containing missing element: " + thrown.getMessage());
        Assertions.assertEquals(1, turn.get());
    }

    @Test
    public void testCalculateEffectiveMaxTokensScalesCompoundStepsAndPreservesSingleSteps()
    {
        Assertions.assertEquals(100_000, AgentToolLoopStep.calculateEffectiveMaxTokens(100_000, null));
        Assertions.assertEquals(100_000, AgentToolLoopStep.calculateEffectiveMaxTokens(100_000, Collections.emptyList()));
        Assertions.assertEquals(100_000, AgentToolLoopStep.calculateEffectiveMaxTokens(100_000, List.of("Single")));
        Assertions.assertEquals(125_000, AgentToolLoopStep.calculateEffectiveMaxTokens(100_000, List.of("M1", "M2")));
        Assertions.assertEquals(150_000, AgentToolLoopStep.calculateEffectiveMaxTokens(100_000, List.of("M1", "M2", "M3")));
        Assertions.assertEquals(175_000, AgentToolLoopStep.calculateEffectiveMaxTokens(100_000, List.of("M1", "M2", "M3", "M4")));
        Assertions.assertEquals(200_000, AgentToolLoopStep.calculateEffectiveMaxTokens(100_000, List.of("M1", "M2", "M3", "M4", "M5")));
        Assertions.assertEquals(200_000, AgentToolLoopStep.calculateEffectiveMaxTokens(100_000, List.of("M1", "M2", "M3", "M4", "M5", "M6")));
        Assertions.assertEquals(200_000, AgentToolLoopStep.calculateEffectiveMaxTokens(100_000,
                List.of("M1", "M2", "M3", "M4", "M5", "M6", "M7", "M8", "M9", "M10")));

        // Custom smaller and larger base budgets scale proportionally and cap at 2x base
        Assertions.assertEquals(1_250, AgentToolLoopStep.calculateEffectiveMaxTokens(1_000, List.of("M1", "M2")));
        Assertions.assertEquals(1_500, AgentToolLoopStep.calculateEffectiveMaxTokens(1_000, List.of("M1", "M2", "M3")));
        Assertions.assertEquals(2_000, AgentToolLoopStep.calculateEffectiveMaxTokens(1_000, List.of("M1", "M2", "M3", "M4", "M5", "M6")));
        Assertions.assertEquals(312_500, AgentToolLoopStep.calculateEffectiveMaxTokens(250_000, List.of("M1", "M2")));
        Assertions.assertEquals(500_000, AgentToolLoopStep.calculateEffectiveMaxTokens(250_000, List.of("M1", "M2", "M3", "M4", "M5")));

        // Non-positive limits remain unchanged
        Assertions.assertEquals(0, AgentToolLoopStep.calculateEffectiveMaxTokens(0, List.of("M1", "M2")));
        Assertions.assertEquals(-5, AgentToolLoopStep.calculateEffectiveMaxTokens(-5, List.of("M1", "M2")));
    }

    @Test
    public void testCompoundStepTokenBudgetAllowsLegitimateMultiMilestoneStepAboveBaseLimit() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_action", "Executes action", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });

        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Five milestone checkout flow");
        this.context.getTransientData().put(ExecutionContext.KEY_INTERNAL_MILESTONES,
                List.of("Milestone 1", "Milestone 2", "Milestone 3", "Milestone 4", "Milestone 5"));

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Step 1", new TokenUsage(15_000, 5_000, 20_000), "mock",
                        List.of(new ToolCall("c-1", "mock_action", MAPPER.createObjectNode().put("m", 1))));
            }
            if (t == 2)
            {
                return new LlmResponse("Step 2", new TokenUsage(25_000, 5_000, 30_000), "mock",
                        List.of(new ToolCall("c-2", "mock_action", MAPPER.createObjectNode().put("m", 2))));
            }
            if (t == 3)
            {
                return new LlmResponse("Step 3", new TokenUsage(25_000, 5_000, 30_000), "mock",
                        List.of(new ToolCall("c-3", "mock_action", MAPPER.createObjectNode().put("m", 3))));
            }
            if (t == 4)
            {
                // Cumulative reaches 105,000 (> base 100,000, < scaled 200,000) on a non-completing turn
                return new LlmResponse("Step 4", new TokenUsage(20_000, 5_000, 25_000), "mock",
                        List.of(new ToolCall("c-4", "mock_action", MAPPER.createObjectNode().put("m", 4))));
            }
            if (t == 5)
            {
                return new LlmResponse("Step 5", new TokenUsage(10_000, 5_000, 15_000), "mock",
                        List.of(new ToolCall("c-5", "mock_action", MAPPER.createObjectNode().put("m", 5))));
            }
            return new LlmResponse("All done", new TokenUsage(5_000, 5_000, 10_000), "mock",
                    List.of(new ToolCall("c-done", "complete_step", MAPPER.createObjectNode().put("summary", "Completed all 5 milestones"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30, 15, 100_000);
        Assertions.assertDoesNotThrow(() -> step.execute(this.context));
        Assertions.assertEquals(6, turn.get());
        Assertions.assertEquals("Completed all 5 milestones", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
    }

    @Test
    public void testCompoundStepTokenBudgetThrowsAtScaledCap()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("token_action", "Consumes tokens", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "OK");
            }
        });

        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Five milestone overflow");
        this.context.getTransientData().put(ExecutionContext.KEY_INTERNAL_MILESTONES,
                List.of("Milestone 1", "Milestone 2", "Milestone 3", "Milestone 4", "Milestone 5"));

        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse("Over scaled cap", new TokenUsage(180_000, 25_000, 205_000), "mock",
                        List.of(new ToolCall("c-1", "token_action", MAPPER.createObjectNode())));

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30, 15, 100_000);
        final TokenBudgetExceededException thrown = Assertions.assertThrows(TokenBudgetExceededException.class, () -> step.execute(this.context));
        Assertions.assertEquals(TokenBudgetExceededException.BudgetType.TOTAL, thrown.getBudgetType());
        Assertions.assertEquals(205_000, thrown.getConsumedTokens());
        Assertions.assertEquals(200_000, thrown.getBudgetLimit());
    }

    @Test
    public void testSingleStepTokenBudgetRemainsUncappedAtBaseLimit()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("token_action", "Consumes tokens", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "OK");
            }
        });

        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Single step overflow");

        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse("Over base cap", new TokenUsage(90_000, 15_000, 105_000), "mock",
                        List.of(new ToolCall("c-1", "token_action", MAPPER.createObjectNode())));

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30, 15, 100_000);
        final TokenBudgetExceededException thrown = Assertions.assertThrows(TokenBudgetExceededException.class, () -> step.execute(this.context));
        Assertions.assertEquals(TokenBudgetExceededException.BudgetType.TOTAL, thrown.getBudgetType());
        Assertions.assertEquals(105_000, thrown.getConsumedTokens());
        Assertions.assertEquals(100_000, thrown.getBudgetLimit());
    }

    @Test
    public void testStepEndClearsTrackedHoverState() throws Exception
    {
        final WebDriver stubDriver = (WebDriver) Proxy.newProxyInstance(
                WebDriver.class.getClassLoader(),
                new Class<?>[] { WebDriver.class },
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("getWindowHandle".equals(name))
                    {
                        return "win-1";
                    }
                    if ("getCurrentUrl".equals(name))
                    {
                        return "https://example.test/shop";
                    }
                    if ("equals".equals(name) && args != null && args.length == 1)
                    {
                        return proxy == args[0];
                    }
                    if ("hashCode".equals(name))
                    {
                        return System.identityHashCode(proxy);
                    }
                    return null;
                });
        final WebElement stubWebElement = (WebElement) Proxy.newProxyInstance(
                WebElement.class.getClassLoader(),
                new Class<?>[] { WebElement.class },
                (proxy, method, args) ->
                {
                    if ("equals".equals(method.getName()) && args != null && args.length == 1)
                    {
                        return proxy == args[0];
                    }
                    if ("hashCode".equals(method.getName()))
                    {
                        return System.identityHashCode(proxy);
                    }
                    return null;
                });
        final SelenideElement stubElement = (SelenideElement) Proxy.newProxyInstance(
                SelenideElement.class.getClassLoader(),
                new Class<?>[] { SelenideElement.class },
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("toWebElement".equals(name) || "getWrappedElement".equals(name))
                    {
                        return stubWebElement;
                    }
                    if ("equals".equals(name) && args != null && args.length == 1)
                    {
                        return proxy == args[0];
                    }
                    if ("hashCode".equals(name))
                    {
                        return System.identityHashCode(proxy);
                    }
                    return null;
                });

        try
        {
            HoverStateManager.recordHover(stubDriver, stubElement, "#menu-trigger");
            Assertions.assertTrue(HoverStateManager.hasActiveHoverFor(stubDriver));

            final AgentLoopLlmCaller okCaller = (req, ctx) ->
                    new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                            List.of(new ToolCall("c-1", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
            final AgentToolLoopStep okStep = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), okCaller, 30, 5, 10_000);
            okStep.execute(this.context);
            Assertions.assertFalse(HoverStateManager.hasActiveHoverFor(stubDriver));

            HoverStateManager.recordHover(stubDriver, stubElement, "#menu-trigger");
            Assertions.assertTrue(HoverStateManager.hasActiveHoverFor(stubDriver));

            final AgentLoopLlmCaller failingCaller = (req, ctx) ->
                    new LlmResponse("Fail", new TokenUsage(10, 10, 20), "mock",
                            List.of(new ToolCall("c-2", "fail_step", MAPPER.createObjectNode().put("reason", "Forced failure"))));
            final AgentToolLoopStep failingStep = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), failingCaller, 30, 5, 10_000);
            Assertions.assertThrows(ConclusiveFailureException.class, () -> failingStep.execute(this.context));
            Assertions.assertFalse(HoverStateManager.hasActiveHoverFor(stubDriver));
        }
        finally
        {
            HoverStateManager.clear();
        }
    }

    @Test
    public void testCalculateExcludedJudgeDurationMsBoundsCorrectly()
    {
        Assertions.assertEquals(0L, AgentToolLoopStep.calculateExcludedJudgeDurationMs(0L, 120L));
        Assertions.assertEquals(0L, AgentToolLoopStep.calculateExcludedJudgeDurationMs(-50L, 120L));
        Assertions.assertEquals(0L, AgentToolLoopStep.calculateExcludedJudgeDurationMs(5_000L, 0L));
        Assertions.assertEquals(0L, AgentToolLoopStep.calculateExcludedJudgeDurationMs(5_000L, -10L));

        Assertions.assertEquals(45_000L, AgentToolLoopStep.calculateExcludedJudgeDurationMs(45_000L, 120L));
        Assertions.assertEquals(120_000L, AgentToolLoopStep.calculateExcludedJudgeDurationMs(120_000L, 120L));
        Assertions.assertEquals(120_000L, AgentToolLoopStep.calculateExcludedJudgeDurationMs(250_000L, 120L));
        Assertions.assertEquals(5_000L, AgentToolLoopStep.calculateExcludedJudgeDurationMs(15_000L, 5L));

        final long overflowSafe = AgentToolLoopStep.calculateExcludedJudgeDurationMs(Long.MAX_VALUE, Long.MAX_VALUE);
        Assertions.assertTrue(overflowSafe > 0L);
    }

    @Test
    public void testStopCriterion5ExcludesBoundedJudgeDeliberationDuration() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("quick_action", "Fast tool", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Done");
            }
        });

        final ToolInterceptor slowJudgeInterceptor = (call, ctx) ->
        {
            final long start = System.currentTimeMillis();
            try
            {
                Thread.sleep(1600L);
            }
            catch (final InterruptedException e)
            {
                Thread.currentThread().interrupt();
            }
            final ExecutionContext active = ExecutionContext.getActiveContext();
            if (active != null)
            {
                active.recordJudgeDuration(System.currentTimeMillis() - start);
            }
            return InterceptionVerdict.allow("Simulated slow Judge deliberation");
        };

        final AtomicInteger turnCounter = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turnCounter.incrementAndGet();
            if (t == 1)
            {
                try
                {
                    Thread.sleep(700L);
                }
                catch (final InterruptedException e)
                {
                    Thread.currentThread().interrupt();
                }
                return new LlmResponse("{\"thought\":\"acting\",\"tool_call\":{\"name\":\"quick_action\",\"arguments\":{}}}",
                        new TokenUsage(10, 10, 20), "mock");
            }
            return new LlmResponse("{\"thought\":\"done\",\"tool_call\":{\"name\":\"complete_step\",\"arguments\":{\"status\":\"SUCCESS\"}}}",
                    new TokenUsage(10, 10, 20), "mock");
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, slowJudgeInterceptor, caller, 2);
        Assertions.assertDoesNotThrow(() -> step.execute(this.context));
        Assertions.assertEquals(2, turnCounter.get());
        Assertions.assertTrue(this.context.getStepJudgeDurationMs() >= 1500L);
    }

    @Test
    public void testStopCriterion5RunawayJudgeExceedingCapStillThrowsStepTimeoutExceeded()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("quick_action", "Fast tool", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Done");
            }
        });

        final ToolInterceptor runawayJudgeInterceptor = (call, ctx) ->
        {
            final long start = System.currentTimeMillis();
            try
            {
                Thread.sleep(2400L);
            }
            catch (final InterruptedException e)
            {
                Thread.currentThread().interrupt();
            }
            final ExecutionContext active = ExecutionContext.getActiveContext();
            if (active != null)
            {
                active.recordJudgeDuration(System.currentTimeMillis() - start);
            }
            return InterceptionVerdict.allow("Simulated runaway Judge stall");
        };

        final AtomicInteger counter = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> new LlmResponse(
                String.format("{\"thought\":\"acting\",\"tool_call\":{\"name\":\"quick_action\",\"arguments\":{\"n\":%d}}}",
                        counter.incrementAndGet()),
                new TokenUsage(10, 10, 20), "mock");

        // Timeout 1s caps excluded Judge duration at 1000ms; 2400ms Judge stall still leaves >= 1s compensated elapsed
        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, runawayJudgeInterceptor, caller, 1);
        final StepTimeoutExceededException thrown = Assertions.assertThrows(StepTimeoutExceededException.class, () -> step.execute(this.context));
        Assertions.assertEquals(1, thrown.getTimeoutSeconds());
        Assertions.assertTrue(thrown.getElapsedSeconds() >= 1);
    }

    @Test
    public void testStopCriterion5JudgeDurationDoesNotLeakAcrossConsecutiveExecutions()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("slow_action", "Takes long time", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx) throws Exception
            {
                Thread.sleep(1200L);
                return ToolResult.success(call.callId(), "Slow action done");
            }
        });

        // Pre-populate stale Judge duration from a prior step execution on the same ExecutionContext
        this.context.recordJudgeDuration(5_000L);

        final AgentLoopLlmCaller caller = (req, ctx) -> new LlmResponse(
                "{\"thought\":\"calling slow action\",\"tool_call\":{\"name\":\"slow_action\",\"arguments\":{}}}",
                new TokenUsage(10, 10, 20), "mock");

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 1);
        final StepTimeoutExceededException thrown = Assertions.assertThrows(StepTimeoutExceededException.class, () -> step.execute(this.context));
        Assertions.assertEquals(1, thrown.getTimeoutSeconds());
    }

    @Test
    public void testPruneExpiredDomPreservesConsecutiveUnmutatedInspectOutputs()
    {
        final String bigHtml1 = "<div>" + "a".repeat(2500) + "</div>";
        final String bigHtml2 = "<div>" + "b".repeat(2500) + "</div>";
        final String inspectContent1 = "{\"status\":\"SUCCESS\",\"action\":\"inspect\",\"selector\":\"#panel-1\",\"tagName\":\"div\",\"outerHTML\":\"" + bigHtml1 + "\"}";
        final String inspectContent2 = "{\"status\":\"SUCCESS\",\"action\":\"inspect\",\"selector\":\"#panel-2\",\"tagName\":\"div\",\"outerHTML\":\"" + bigHtml2 + "\"}";

        final List<ChatMessage> conversation = new ArrayList<>();
        conversation.add(ChatMessage.system("System prompt"));
        conversation.add(ChatMessage.user("Inspect panels"));
        conversation.add(ChatMessage.assistant(List.of(
                new ToolCall("c-1", "inspect", MAPPER.createObjectNode().put("selector", "#panel-1")))));
        conversation.add(ChatMessage.tool("c-1", "inspect", inspectContent1));
        conversation.add(ChatMessage.assistant(List.of(
                new ToolCall("c-2", "inspect", MAPPER.createObjectNode().put("selector", "#panel-2")))));
        conversation.add(ChatMessage.tool("c-2", "inspect", inspectContent2));
        // A FAILED click after inspect must NOT prune prior inspect outputs
        conversation.add(ChatMessage.assistant(List.of(
                new ToolCall("c-3", "click", MAPPER.createObjectNode().put("selector", "#missing")))));
        conversation.add(ChatMessage.tool("c-3", "click", "Tool failed with error: Element not found"));

        AgentToolLoopStep.pruneExpiredDomFromConversation(conversation);

        Assertions.assertEquals(inspectContent1, conversation.get(3).content(),
                "Consecutive inspect output before failed mutation must remain intact");
        Assertions.assertEquals(inspectContent2, conversation.get(5).content(),
                "Second inspect output before failed mutation must remain intact");
    }

    @Test
    public void testPruneExpiredDomPrunesOversizedInspectAfterSuccessfulMutation() throws Exception
    {
        final String hugeOuterHtml = "<div class='pdp'>" + "x".repeat(10_000) + "</div>";
        final ObjectNode inspectResponse = MAPPER.createObjectNode();
        inspectResponse.put("status", "SUCCESS");
        inspectResponse.put("action", "inspect");
        inspectResponse.put("selector", "[data-testid='cockpit-xpdp']");
        inspectResponse.put("tagName", "div");
        inspectResponse.put("outerHTML", hugeOuterHtml);
        inspectResponse.put("text", "Product details");
        final String largeInspectPayload = inspectResponse.toString();

        final ObjectNode inspectSchema = MAPPER.createObjectNode();
        inspectSchema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("inspect", "Inspects DOM element", inspectSchema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), largeInspectPayload);
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("click", "Clicks element", inspectSchema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\",\"action\":\"click\"}");
            }
        });

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", inspectSchema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click 'Was gehört dazu?'");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) -> {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("", new TokenUsage(100, 20, 120), "mock",
                        List.of(new ToolCall("call-insp", "inspect",
                                MAPPER.createObjectNode().put("selector", "[data-testid='cockpit-xpdp']"))));
            }
            if (t == 2)
            {
                // Right after inspect (no mutation yet), Turn 2 MUST see the full inspect output
                final ChatMessage inspectMsg = req.messages().stream()
                        .filter(m -> m.role() == Role.TOOL && "call-insp".equals(m.toolCallId()))
                        .findFirst()
                        .orElseThrow();
                Assertions.assertTrue(inspectMsg.content().contains("x".repeat(10_000)),
                        "Turn 2 must see full unpruned inspect output before any mutation");
                return new LlmResponse("", new TokenUsage(120, 20, 140), "mock",
                        List.of(new ToolCall("call-clk", "click",
                                MAPPER.createObjectNode().put("selector", "[data-testid='whats-included']"))));
            }
            if (t == 3)
            {
                // After successful click mutation, Turn 1 inspect output MUST be pruned to a JSON stub
                final ChatMessage inspectMsg = req.messages().stream()
                        .filter(m -> m.role() == Role.TOOL && "call-insp".equals(m.toolCallId()))
                        .findFirst()
                        .orElseThrow();
                Assertions.assertEquals("inspect", inspectMsg.toolName());
                Assertions.assertFalse(inspectMsg.content().contains("x".repeat(100)),
                        "Post-mutation inspect output must be pruned: " + inspectMsg.content());
                final JsonNode prunedJson = MAPPER.readTree(inspectMsg.content());
                Assertions.assertTrue(prunedJson.isObject());
                Assertions.assertTrue(prunedJson.path("pruned").asBoolean());
                Assertions.assertEquals("[data-testid='cockpit-xpdp']", prunedJson.path("selector").asText());
                Assertions.assertTrue(prunedJson.path("note").asText().contains(
                        "[Previous inspect(\"[data-testid='cockpit-xpdp']\") output pruned after page mutation]"));

                return new LlmResponse("Done", new TokenUsage(50, 10, 60), "mock",
                        List.of(new ToolCall("call-done", "complete_step",
                                MAPPER.createObjectNode().put("summary", "Clicked button"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 30);
        step.execute(this.context);

        Assertions.assertEquals("Clicked button", this.context.getTransientData().get(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        Assertions.assertEquals(3, turn.get());
    }

    @Test
    public void testPruneExpiredDomSameBatchClickThenInspectPrunesOnlyPreMutationInspect() throws Exception
    {
        final String oldPayload = "{\"status\":\"SUCCESS\",\"action\":\"inspect\",\"selector\":\"#old\",\"tagName\":\"div\",\"outerHTML\":\"<div>"
                + "o".repeat(5_000) + "</div>\"}";
        final String newPayload = "{\"status\":\"SUCCESS\",\"action\":\"inspect\",\"selector\":\"#new-panel\",\"tagName\":\"div\",\"outerHTML\":\"<div>"
                + "n".repeat(5_000) + "</div>\"}";

        final List<ChatMessage> conversation = new ArrayList<>();
        conversation.add(ChatMessage.system("System prompt"));
        conversation.add(ChatMessage.user("Switch tab and inspect"));
        conversation.add(ChatMessage.assistant(List.of(
                new ToolCall("c-old", "inspect", MAPPER.createObjectNode().put("selector", "#old")))));
        conversation.add(ChatMessage.tool("c-old", "inspect", oldPayload));
        conversation.add(ChatMessage.assistant(List.of(
                new ToolCall("c-click", "click", MAPPER.createObjectNode().put("selector", "#tab-2")),
                new ToolCall("c-new", "inspect", MAPPER.createObjectNode().put("selector", "#new-panel")))));
        conversation.add(ChatMessage.tool("c-click", "click", "{\"status\":\"SUCCESS\",\"action\":\"click\"}"));
        conversation.add(ChatMessage.tool("c-new", "inspect", newPayload));

        AgentToolLoopStep.pruneExpiredDomFromConversation(conversation);

        final JsonNode prunedOld = MAPPER.readTree(conversation.get(3).content());
        Assertions.assertTrue(prunedOld.path("pruned").asBoolean(), "Pre-mutation inspect(#old) must be pruned");
        Assertions.assertEquals("#old", prunedOld.path("selector").asText());

        Assertions.assertEquals(newPayload, conversation.get(6).content(),
                "Post-mutation inspect(#new-panel) in the same batch must NOT be pruned");
    }

    @Test
    public void testPruneExpiredDomPreservesFailedInspectMessageBeforeMutation()
    {
        final String failedInspectPayload = "{\"status\":\"ERROR\",\"action\":\"inspect\",\"selector\":\"#broken\",\"error\":\""
                + "e".repeat(800) + "\"}";

        final List<ChatMessage> conversation = new ArrayList<>();
        conversation.add(ChatMessage.system("System prompt"));
        conversation.add(ChatMessage.user("Inspect and click"));
        conversation.add(ChatMessage.assistant(List.of(
                new ToolCall("c-fail-insp", "inspect", MAPPER.createObjectNode().put("selector", "#broken")))));
        conversation.add(ChatMessage.tool("c-fail-insp", "inspect", failedInspectPayload));
        conversation.add(ChatMessage.assistant(List.of(
                new ToolCall("c-click", "click", MAPPER.createObjectNode().put("selector", "#ok")))));
        conversation.add(ChatMessage.tool("c-click", "click", "{\"status\":\"SUCCESS\",\"action\":\"click\"}"));

        AgentToolLoopStep.pruneExpiredDomFromConversation(conversation);

        Assertions.assertEquals(failedInspectPayload, conversation.get(3).content(),
                "Failed inspect ERROR message must NOT be rewritten to pruned SUCCESS");
    }

    @Test
    public void testStorePrefixBatchWithSingleActionExecutesInSingleTurn() throws Exception
    {
        final List<String> executedOrder = new ArrayList<>();
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("store", "Stores value or count", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedOrder.add("store:" + call.arguments().path("mode").asText());
                return ToolResult.success(call.callId(), "{\"status\":\"success\",\"variableName\":\"storedPreviousCount\",\"storedValue\":\"12\"}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("scroll", "Scrolls page", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedOrder.add("scroll:" + call.arguments().path("direction").asText());
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final PlaybookStep playbookStep = new PlaybookStep("Capture visible product card count and scroll down");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION,
                "Capture the current number of visible product cards in 'storedPreviousCount', then scroll to the bottom.");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Capturing card count then scrolling", new TokenUsage(100, 20, 120), "mock",
                        List.of(
                                new ToolCall("call-1", "store", MAPPER.createObjectNode()
                                        .put("variableName", "storedPreviousCount")
                                        .put("selector", ".product-card")
                                        .put("mode", "count")),
                                new ToolCall("call-2", "scroll", MAPPER.createObjectNode()
                                        .put("direction", "bottom")),
                                new ToolCall("call-3", "complete_step", MAPPER.createObjectNode()
                                        .put("summary", "Captured count and scrolled"))
                        ));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 10);
        step.execute(this.context);

        Assertions.assertEquals(1, turn.get(), "store + single action + complete_step must finish in 1 LLM turn");
        Assertions.assertEquals(List.of("store:count", "scroll:bottom"), executedOrder);
        Assertions.assertEquals(2, playbookStep.getToolCalls().size());
        Assertions.assertEquals("store", playbookStep.getToolCalls().get(0).toolName());
        Assertions.assertEquals("scroll", playbookStep.getToolCalls().get(1).toolName());
        Assertions.assertEquals(2, playbookStep.getActions().size());
    }

    @Test
    public void testStorePrefixBatchAbortsRemainingCallsOnStoreError() throws Exception
    {
        final List<String> executedOrder = new ArrayList<>();
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        final AtomicBoolean failStore = new AtomicBoolean(true);
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("store", "Stores value or count", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                if (failStore.getAndSet(false))
                {
                    return ToolResult.error(call.callId(), "{\"status\":\"ERROR\",\"error\":\"Selector empty\"}");
                }
                executedOrder.add("store");
                return ToolResult.success(call.callId(), "{\"status\":\"success\"}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("scroll", "Scrolls page", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedOrder.add("scroll");
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final PlaybookStep playbookStep = new PlaybookStep("Capture count and scroll");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Capture count and scroll");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                return new LlmResponse("Attempt store + scroll", new TokenUsage(10, 10, 20), "mock",
                        List.of(
                                new ToolCall("call-1", "store", MAPPER.createObjectNode()
                                        .put("variableName", "cnt")
                                        .put("selector", ".bad")
                                        .put("mode", "count")),
                                new ToolCall("call-2", "scroll", MAPPER.createObjectNode()
                                        .put("direction", "bottom")),
                                new ToolCall("call-3", "complete_step", MAPPER.createObjectNode()
                                        .put("summary", "Should be skipped on error"))
                        ));
            }
            if (t == 2)
            {
                // Verify skipped tool message was recorded and retry cleanly
                final String lastContent = req.messages().get(req.messages().size() - 1).content();
                Assertions.assertTrue(lastContent.contains("SKIPPED"), "Expected SKIPPED tool result for aborted scroll: " + lastContent);
                return new LlmResponse("Retry store + scroll", new TokenUsage(10, 10, 20), "mock",
                        List.of(
                                new ToolCall("call-4", "store", MAPPER.createObjectNode()
                                        .put("variableName", "cnt")
                                        .put("selector", ".good")
                                        .put("mode", "count")),
                                new ToolCall("call-5", "scroll", MAPPER.createObjectNode()
                                        .put("direction", "bottom")),
                                new ToolCall("call-6", "complete_step", MAPPER.createObjectNode()
                                        .put("summary", "Recovered and completed"))
                        ));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 10);
        step.execute(this.context);

        Assertions.assertEquals(2, turn.get());
        Assertions.assertEquals(List.of("store", "scroll"), executedOrder, "Scroll from turn 1 must be aborted when leading store fails");
    }

    @Test
    public void testStorePrefixFollowedByMultipleNonBatchableActionsIsNotCohesiveBatch() throws Exception
    {
        final List<String> executedOrder = new ArrayList<>();
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("store", "Stores value", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedOrder.add("store");
                return ToolResult.success(call.callId(), "{\"status\":\"success\"}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("scroll", "Scrolls", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedOrder.add("scroll");
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("click", "Clicks", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedOrder.add("click");
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        final PlaybookStep playbookStep = new PlaybookStep("Store, scroll, then click");
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Store count, scroll, and click button");

        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                // [store, scroll, click] has 2 non-batchable trailing actions -> must NOT run as a batch
                return new LlmResponse("Proposing store + scroll + click", new TokenUsage(10, 10, 20), "mock",
                        List.of(
                                new ToolCall("call-1", "store", MAPPER.createObjectNode().put("variableName", "v").put("value", "1")),
                                new ToolCall("call-2", "scroll", MAPPER.createObjectNode().put("direction", "bottom")),
                                new ToolCall("call-3", "click", MAPPER.createObjectNode().put("selector", "#load-more"))
                        ));
            }
            if (t == 2)
            {
                Assertions.assertEquals(List.of("store"), executedOrder, "Only leading store should execute on Turn 1");
                return new LlmResponse("Now completing", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("call-4", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
            }
            throw new IllegalStateException("Unexpected turn: " + t);
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 10);
        step.execute(this.context);

        Assertions.assertEquals(2, turn.get());
        Assertions.assertEquals(List.of("store"), executedOrder);
    }

    @Test
    public void testTwoTurnStoreCountThenCompareToVariableFlow() throws Exception
    {
        final SessionData sessionData = new SessionData();
        final ExecutionContext flowCtx = new ExecutionContext(sessionData);
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        final AtomicInteger liveCardCount = new AtomicInteger(12);
        final AtomicReference<String> capturedCompareVar = new AtomicReference<>();

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("store", "Stores count", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                final String varName = call.arguments().path("variableName").asText();
                final String countStr = String.valueOf(liveCardCount.get());
                sessionData.putDynamic(varName, countStr, false);
                return ToolResult.success(call.callId(), "{\"status\":\"success\",\"variableName\":\"" + varName + "\",\"storedValue\":\"" + countStr + "\"}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("scroll", "Scrolls", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                liveCardCount.set(24);
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_count", "Asserts count", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                final String varRef = call.arguments().path("compareToVariable").asText();
                capturedCompareVar.set(varRef);
                final String bareName = varRef.startsWith("${") && varRef.endsWith("}")
                        ? varRef.substring(2, varRef.length() - 1)
                        : varRef;
                final int baseline = Integer.parseInt(String.valueOf(sessionData.get(bareName)));
                Assertions.assertTrue(liveCardCount.get() > baseline);
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\",\"matched\":true}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Completed");
            }
        });

        // Step 1: capture count and scroll in 1 LLM call
        final PlaybookStep step1 = new PlaybookStep("Capture the current number of visible product cards in 'storedPreviousCount', then scroll to the bottom.");
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step1);
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, step1.getInstruction());

        final AtomicInteger totalLlmCalls = new AtomicInteger(0);
        final AgentLoopLlmCaller step1Caller = (req, ctx) ->
        {
            totalLlmCalls.incrementAndGet();
            return new LlmResponse("Capturing pre-scroll count and scrolling", new TokenUsage(10, 10, 20), "mock",
                    List.of(
                            new ToolCall("s1-store", "store", MAPPER.createObjectNode()
                                    .put("variableName", "storedPreviousCount")
                                    .put("selector", ".product-card")
                                    .put("mode", "count")),
                            new ToolCall("s1-scroll", "scroll", MAPPER.createObjectNode().put("direction", "bottom")),
                            new ToolCall("s1-done", "complete_step", MAPPER.createObjectNode().put("summary", "Scrolled"))
                    ));
        };
        new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), step1Caller, 10).execute(flowCtx);
        Assertions.assertEquals("12", sessionData.get("storedPreviousCount"));

        // Step 2: verify > ${storedPreviousCount} in 1 LLM call (with raw template hint + unexpanded compareToVariable)
        final PlaybookStep step2 = new PlaybookStep("Verify that more than ${storedPreviousCount} visible product cards are displayed in the grid.");
        step2.setRawInstruction("Verify that more than ${storedPreviousCount} visible product cards are displayed in the grid.");
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step2);
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Verify that more than 12 visible product cards are displayed in the grid.");
        flowCtx.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", "Verify that more than 12 visible product cards are displayed in the grid.");

        final AgentLoopLlmCaller step2Caller = (req, ctx) ->
        {
            totalLlmCalls.incrementAndGet();
            final String userMsg = req.messages().get(req.messages().size() - 1).content();
            Assertions.assertTrue(userMsg.contains("Current step references session variable(s): ${storedPreviousCount}"),
                    "Expected prompt hint for template-referenced storedPreviousCount, got:\n" + userMsg);
            Assertions.assertTrue(userMsg.contains("compareToVariable"), userMsg);

            return new LlmResponse("Asserting dynamic count > storedPreviousCount", new TokenUsage(10, 10, 20), "mock",
                    List.of(
                            new ToolCall("s2-assert", "assert_count", MAPPER.createObjectNode()
                                    .put("selector", ".product-card")
                                    .put("operator", "GT")
                                    .put("compareToVariable", "${storedPreviousCount}")),
                            new ToolCall("s2-done", "complete_step", MAPPER.createObjectNode().put("summary", "Verified count increased"))
                    ));
        };
        new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), step2Caller, 10).execute(flowCtx);

        Assertions.assertEquals(2, totalLlmCalls.get(), "Entire capture+scroll -> dynamic assert_count flow must complete in 2 LLM calls total");
        Assertions.assertEquals("${storedPreviousCount}", capturedCompareVar.get(),
                "compareToVariable must arrive unexpanded at assert_count rather than being resolved to '12'");
    }

    @Test
    public void testNoSuchFrameExceptionIsRecoverableAndEscalatesContextLevel() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final AtomicInteger callCount = new AtomicInteger(0);
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("frame_fill", "Fills input in frame", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                if (callCount.incrementAndGet() == 1)
                {
                    throw new NoSuchFrameException("Failed to switch to frame hierarchy 'span[data-cse=\"encryptedCardNumber\"] >>> iframe': no such frame");
                }
                return ToolResult.success(call.callId(), "Filled card number inside iframe");
            }
        });

        final ContextLevel initialLevel = ContextLevel.MINIMAL;
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, initialLevel);

        final AtomicReference<String> observedToolError = new AtomicReference<>();
        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int currentTurn = turn.incrementAndGet();
            if (currentTurn == 1)
            {
                return new LlmResponse("Trying frame fill with wrapper span", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c1", "frame_fill", MAPPER.createObjectNode())));
            }
            if (currentTurn == 2)
            {
                req.messages().stream()
                        .filter(m -> m.content() != null && m.content().contains("Frame error:"))
                        .map(m -> m.content())
                        .findFirst()
                        .ifPresent(observedToolError::set);
                return new LlmResponse("Retrying with valid iframe selector", new TokenUsage(10, 10, 20), "mock",
                        List.of(
                                new ToolCall("c2", "frame_fill", MAPPER.createObjectNode()),
                                new ToolCall("c3", "complete_step", MAPPER.createObjectNode().put("summary", "Recovered after frame error"))
                        ));
            }
            return new LlmResponse("Done", new TokenUsage(5, 5, 10), "mock",
                    List.of(new ToolCall("c4", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 10);
        Assertions.assertDoesNotThrow(() -> step.execute(this.context));

        Assertions.assertEquals(2, callCount.get(), "Agent must retry tool after recoverable NoSuchFrameException");
        Assertions.assertNotNull(observedToolError.get(), "Recoverable frame error hint must be fed back to the LLM");
        Assertions.assertTrue(observedToolError.get().contains("<iframe>"),
                "Error message must guide LLM to target <iframe>/<frame> elements, got: " + observedToolError.get());
        Assertions.assertEquals(initialLevel.escalate(),
                this.context.getTransientData().get(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL),
                "Active context level must escalate on NoSuchFrameException");
    }

    @Test
    public void testNoSuchWindowExceptionIsRecoverableAndEscalatesContextLevel() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final AtomicInteger callCount = new AtomicInteger(0);
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("popup_click", "Clicks element in popup", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                if (callCount.incrementAndGet() == 1)
                {
                    throw new NoSuchWindowException("no such window: target window already closed");
                }
                return ToolResult.success(call.callId(), "Clicked on main window");
            }
        });

        final ContextLevel initialLevel = ContextLevel.MINIMAL;
        this.context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, initialLevel);

        final AtomicReference<String> observedToolError = new AtomicReference<>();
        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            final int currentTurn = turn.incrementAndGet();
            if (currentTurn == 1)
            {
                return new LlmResponse("Clicking popup button", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("w1", "popup_click", MAPPER.createObjectNode())));
            }
            req.messages().stream()
                    .filter(m -> m.content() != null && m.content().contains("Window/tab error:"))
                    .map(m -> m.content())
                    .findFirst()
                    .ifPresent(observedToolError::set);
            return new LlmResponse("Continuing on active window", new TokenUsage(10, 10, 20), "mock",
                    List.of(
                            new ToolCall("w2", "popup_click", MAPPER.createObjectNode()),
                            new ToolCall("w3", "complete_step", MAPPER.createObjectNode().put("summary", "Recovered after closed popup"))
                    ));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 10);
        Assertions.assertDoesNotThrow(() -> step.execute(this.context));

        Assertions.assertEquals(2, callCount.get(), "Agent must retry after recoverable NoSuchWindowException");
        Assertions.assertNotNull(observedToolError.get(), "Recoverable window/tab error hint must be fed back to the LLM");
        Assertions.assertTrue(observedToolError.get().contains("no longer available"),
                "Error message must explain closed window/tab state, got: " + observedToolError.get());
        Assertions.assertEquals(initialLevel.escalate(),
                this.context.getTransientData().get(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL),
                "Active context level must escalate on NoSuchWindowException");
    }

    @Test
    public void testNoSuchFrameExceptionWithFatalSessionCauseTriggersStopCriterion6()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("dead_session_frame", "Throws wrapped dead session", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                throw new NoSuchFrameException("Failed to switch to frame", new NoSuchSessionException("Session ID is null"));
            }
        });

        final AgentLoopLlmCaller caller = (req, ctx) ->
                new LlmResponse("Trying frame action", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("d1", "dead_session_frame", MAPPER.createObjectNode())));

        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, new QualityJudgeToolInterceptor(), caller, 10);
        final ConclusiveFailureException thrown = Assertions.assertThrows(ConclusiveFailureException.class, () -> step.execute(this.context));
        Assertions.assertTrue(thrown.getMessage().contains("Fatal environment failure"));
    }

    @Test
    public void testRecoverOpenWindowHandlesEmptyDeadSessionAndFallbackRace()
    {
        Assertions.assertFalse(AgentToolLoopStep.recoverOpenWindow(null));

        // 1. Empty handles -> fatal (false)
        final WebDriver emptyDriver = (WebDriver) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {WebDriver.class},
                (proxy, method, args) -> "getWindowHandles".equals(method.getName()) ? Set.of() : null);
        Assertions.assertFalse(AgentToolLoopStep.recoverOpenWindow(emptyDriver));

        // 2. Dead session -> fatal (false)
        final WebDriver deadDriver = (WebDriver) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {WebDriver.class},
                (proxy, method, args) ->
                {
                    if ("getWindowHandles".equals(method.getName()))
                    {
                        throw new NoSuchSessionException("Browser session closed");
                    }
                    return null;
                });
        Assertions.assertFalse(AgentToolLoopStep.recoverOpenWindow(deadDriver));

        // 3. First handle closes concurrently, second handle succeeds even when defaultContent throws UnhandledAlertException
        final List<String> switchedHandles = new ArrayList<>();
        final WebDriver[] fallbackRef = new WebDriver[1];
        final WebDriver.TargetLocator locator = (WebDriver.TargetLocator) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {WebDriver.TargetLocator.class},
                (proxy, method, args) ->
                {
                    if ("window".equals(method.getName()))
                    {
                        final String handle = String.valueOf(args[0]);
                        if ("stale-popup".equals(handle))
                        {
                            throw new NoSuchWindowException("Popup closed mid-switch");
                        }
                        switchedHandles.add(handle);
                        return fallbackRef[0];
                    }
                    if ("defaultContent".equals(method.getName()))
                    {
                        throw new UnhandledAlertException("Alert open on main window");
                    }
                    return null;
                });
        final Set<String> orderedHandles = new LinkedHashSet<>(List.of("stale-popup", "main-window"));
        fallbackRef[0] = (WebDriver) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {WebDriver.class},
                (proxy, method, args) ->
                {
                    if ("getWindowHandles".equals(method.getName()))
                    {
                        return orderedHandles;
                    }
                    if ("switchTo".equals(method.getName()))
                    {
                        return locator;
                    }
                    return null;
                });

        FrameContextManager.setActiveFramePath("#old-frame");
        try
        {
            Assertions.assertTrue(AgentToolLoopStep.recoverOpenWindow(fallbackRef[0]));
            Assertions.assertEquals(List.of("main-window"), switchedHandles);
            Assertions.assertNull(FrameContextManager.getActiveFramePath(), "Active frame path must be cleared after window recovery");
        }
        finally
        {
            FrameContextManager.resetActiveFramePath();
        }

        // 4. Dead session thrown from defaultContent() must return false (Stop Criterion 6)
        final WebDriver[] deadDefaultRef = new WebDriver[1];
        final WebDriver.TargetLocator deadDefaultLocator = (WebDriver.TargetLocator) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {WebDriver.TargetLocator.class},
                (proxy, method, args) ->
                {
                    if ("window".equals(method.getName()))
                    {
                        return deadDefaultRef[0];
                    }
                    if ("defaultContent".equals(method.getName()))
                    {
                        throw new NoSuchSessionException("Session died during defaultContent");
                    }
                    return null;
                });
        deadDefaultRef[0] = (WebDriver) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {WebDriver.class},
                (proxy, method, args) ->
                {
                    if ("getWindowHandles".equals(method.getName()))
                    {
                        return Set.of("main-window");
                    }
                    if ("switchTo".equals(method.getName()))
                    {
                        return deadDefaultLocator;
                    }
                    return null;
                });
        Assertions.assertFalse(AgentToolLoopStep.recoverOpenWindow(deadDefaultRef[0]));

        // 5. Window closing during defaultContent() must advance to the next open handle
        final List<String> retrySwitchedHandles = new ArrayList<>();
        final AtomicReference<String> activeHandle = new AtomicReference<>();
        final WebDriver[] closingDefaultRef = new WebDriver[1];
        final WebDriver.TargetLocator closingDefaultLocator = (WebDriver.TargetLocator) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {WebDriver.TargetLocator.class},
                (proxy, method, args) ->
                {
                    if ("window".equals(method.getName()))
                    {
                        final String handle = String.valueOf(args[0]);
                        activeHandle.set(handle);
                        retrySwitchedHandles.add(handle);
                        return closingDefaultRef[0];
                    }
                    if ("defaultContent".equals(method.getName()))
                    {
                        if ("closing-tab".equals(activeHandle.get()))
                        {
                            throw new NoSuchWindowException("Tab closed right before defaultContent");
                        }
                        return closingDefaultRef[0];
                    }
                    return null;
                });
        final Set<String> retryHandles = new LinkedHashSet<>(List.of("closing-tab", "surviving-main"));
        closingDefaultRef[0] = (WebDriver) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {WebDriver.class},
                (proxy, method, args) ->
                {
                    if ("getWindowHandles".equals(method.getName()))
                    {
                        return retryHandles;
                    }
                    if ("switchTo".equals(method.getName()))
                    {
                        return closingDefaultLocator;
                    }
                    return null;
                });
        Assertions.assertTrue(AgentToolLoopStep.recoverOpenWindow(closingDefaultRef[0]));
        Assertions.assertEquals(List.of("closing-tab", "surviving-main"), retrySwitchedHandles);
    }

    @Test
    public void testCrossStepTargetMemoryRecordsAndSurfacesPriorSelectorsAndExcludesVisualChecks() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_element_state", "Asserts state", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\",\"matched\":true}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Done");
            }
        });

        final ExecutionContext flowCtx = new ExecutionContext(new SessionData());
        final PlaybookStep step1 = new PlaybookStep("Verify that the cookie privacy banner is displayed.");
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step1);
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, step1.getInstruction());

        final AgentLoopLlmCaller step1Caller = (req, ctx) -> new LlmResponse(
                "Verified visible",
                new TokenUsage(10, 10, 20),
                "mock",
                List.of(
                        new ToolCall("a-1", "assert_element_state",
                                MAPPER.createObjectNode().put("selector", ".js-cookies [role=\"dialog\"]").put("state", "visible")),
                        new ToolCall("c-1", "complete_step", MAPPER.createObjectNode().put("summary", "Visible"))));
        new AgentToolLoopStep(this.registry, new CompositeToolInterceptor(), step1Caller, 30).execute(flowCtx);

        // Step 2: Non-visual negative verification sees prior observed selector in user prompt
        final PlaybookStep step2 = new PlaybookStep("Verify that there is no cookie privacy banner visible.");
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step2);
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, step2.getInstruction());

        final AtomicReference<String> step2Prompt = new AtomicReference<>();
        final AgentLoopLlmCaller step2Caller = (req, ctx) ->
        {
            step2Prompt.set(req.messages().stream()
                    .filter(m -> m.role() == Role.USER)
                    .map(ChatMessage::content)
                    .collect(Collectors.joining("\n")));
            return new LlmResponse(
                    "Verified hidden",
                    new TokenUsage(10, 10, 20),
                    "mock",
                    List.of(
                            new ToolCall("a-2", "assert_element_state",
                                    MAPPER.createObjectNode().put("selector", ".js-cookies [role=\"dialog\"]").put("state", "hidden")),
                            new ToolCall("c-2", "complete_step", MAPPER.createObjectNode().put("summary", "Hidden"))));
        };
        new AgentToolLoopStep(this.registry, new CompositeToolInterceptor(), step2Caller, 30).execute(flowCtx);

        Assertions.assertNotNull(step2Prompt.get());
        Assertions.assertTrue(step2Prompt.get().contains("### Previously Observed Selectors (Prior Steps):"),
                "Non-visual step must surface prior observed selectors: " + step2Prompt.get());
        Assertions.assertTrue(step2Prompt.get().contains("assert_element_state(visible): .js-cookies [role=\"dialog\"]"),
                "Prior assert_element_state selector must be listed: " + step2Prompt.get());

        // Step 3: Visual-only assertion omits prior DOM selectors section
        final PlaybookStep step3 = new PlaybookStep("Verify that the main content area is fully loaded (visual).");
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step3);
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, step3.getInstruction());

        final AtomicReference<String> step3Prompt = new AtomicReference<>();
        final AgentLoopLlmCaller step3Caller = (req, ctx) ->
        {
            step3Prompt.set(req.messages().stream()
                    .filter(m -> m.role() == Role.USER)
                    .map(ChatMessage::content)
                    .collect(Collectors.joining("\n")));
            return new LlmResponse("Visual OK", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("c-3", "complete_step", MAPPER.createObjectNode().put("summary", "Visual OK"))));
        };
        new AgentToolLoopStep(this.registry, new CompositeToolInterceptor(), step3Caller, 30).execute(flowCtx);

        Assertions.assertNotNull(step3Prompt.get());
        Assertions.assertFalse(step3Prompt.get().contains("### Previously Observed Selectors (Prior Steps):"),
                "Visual-only step must not include DOM target history");
    }

    @Test
    public void testCrossStepTargetMemoryFiltersNonDomCallsMasksSecretsAndBoundsHistory()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("apiSecret", "TopSecret999!", true);
        final ExecutionContext ctx = new ExecutionContext(sessionData);

        // Non-DOM, ephemeral, and coord/marker targets are ignored and do NOT leak via executedActions fallback
        final ToolCall scriptCall = new ToolCall("js-1", "execute_script", MAPPER.createObjectNode().put("script", "window.scrollTo(0,10)"));
        final ToolCall fillFormCall = new ToolCall("ff-1", "fill_form", MAPPER.createObjectNode().set("fields", MAPPER.createObjectNode().put("#u", "val")));
        final ToolCall urlCall = new ToolCall("u-1", "assert_url", MAPPER.createObjectNode().put("expectedUrl", "/home"));
        final ToolCall tabCall = new ToolCall("t-1", "switch_tab", MAPPER.createObjectNode().put("target", "tab-2"));
        final ToolCall markerCall = new ToolCall("m-1", "click", MAPPER.createObjectNode().put("target", "marker:3"));
        AgentToolLoopStep.recordObservedStepTargets(
                ctx,
                "Navigate and inspect",
                List.of(
                        new ToolCall("n-1", "navigate", MAPPER.createObjectNode().put("url", "https://example.test")),
                        new ToolCall("q-1", "query_dom", MAPPER.createObjectNode().put("selector", ".modal")),
                        new ToolCall("s-1", "store", MAPPER.createObjectNode().put("variableName", "count").put("selector", ".row")),
                        new ToolCall("c-1", "click", MAPPER.createObjectNode().put("target", "coord:10,20")),
                        scriptCall,
                        fillFormCall,
                        urlCall,
                        tabCall,
                        markerCall,
                        new ToolCall("done", "complete_step", MAPPER.createObjectNode())),
                List.of(
                        Action.fromToolCall(scriptCall),
                        Action.fromToolCall(fillFormCall),
                        Action.fromToolCall(urlCall),
                        Action.fromToolCall(tabCall),
                        Action.fromToolCall(markerCall)));
        Assertions.assertNull(ctx.getTransientData().get(ExecutionContext.KEY_RECENT_STEP_TARGETS),
                "Only DOM-targeting actions/assertions should be recorded");

        // Replay fallback (empty executedCalls) records valid DOM actions while excluding non-DOM/marker actions
        AgentToolLoopStep.recordObservedStepTargets(
                ctx,
                "Replay click cookie accept",
                Collections.emptyList(),
                List.of(
                        Action.fromToolCall(scriptCall),
                        Action.fromToolCall(fillFormCall),
                        Action.fromToolCall(markerCall),
                        Action.fromToolCall(new ToolCall("r-1", "click", MAPPER.createObjectNode().put("selector", "#accept-cookies")))));
        @SuppressWarnings("unchecked")
        final List<String> afterReplay = (List<String>) ctx.getTransientData().get(ExecutionContext.KEY_RECENT_STEP_TARGETS);
        Assertions.assertNotNull(afterReplay);
        Assertions.assertEquals(1, afterReplay.size());
        Assertions.assertTrue(afterReplay.get(0).contains("#accept-cookies"), afterReplay.get(0));
        Assertions.assertFalse(afterReplay.get(0).contains("scrollTo") || afterReplay.get(0).contains("marker:"), afterReplay.get(0));

        // Secret masking and consecutive duplicate suppression for sanitized variable selectors
        sessionData.putDynamic("itemName", "WidgetA", false);
        final ToolCall sanitizedClick = new ToolCall("clk-var", "click",
                MAPPER.createObjectNode().put("selector", "tr:has-text(\"${itemName}\") td.price"));
        AgentToolLoopStep.recordObservedStepTargets(ctx, "Click WidgetA", List.of(sanitizedClick), Collections.emptyList());
        AgentToolLoopStep.recordObservedStepTargets(ctx, "Click WidgetA", List.of(sanitizedClick), Collections.emptyList());

        @SuppressWarnings("unchecked")
        final List<String> afterVarDedup = (List<String>) ctx.getTransientData().get(ExecutionContext.KEY_RECENT_STEP_TARGETS);
        Assertions.assertNotNull(afterVarDedup);
        Assertions.assertEquals(2, afterVarDedup.size(), "Consecutive duplicate sanitized entries must be suppressed");
        Assertions.assertTrue(afterVarDedup.get(1).contains("${itemName}"), afterVarDedup.get(1));

        final List<ToolCall> sensitiveCalls = List.of(
                new ToolCall("f-1", "fill", MAPPER.createObjectNode().put("selector", "#input-TopSecret999!").put("text", "val")));
        AgentToolLoopStep.recordObservedStepTargets(ctx, "Enter TopSecret999!", sensitiveCalls, Collections.emptyList());
        AgentToolLoopStep.recordObservedStepTargets(ctx, "Enter TopSecret999!", sensitiveCalls, Collections.emptyList());

        @SuppressWarnings("unchecked")
        final List<String> afterDedup = (List<String>) ctx.getTransientData().get(ExecutionContext.KEY_RECENT_STEP_TARGETS);
        Assertions.assertNotNull(afterDedup);
        Assertions.assertEquals(3, afterDedup.size(), "Consecutive duplicate entries must be suppressed");
        Assertions.assertFalse(afterDedup.get(2).contains("TopSecret999!"), "Secret value must be masked in target memory");

        // Eviction keeps at most 15 entries
        for (int i = 0; i < 18; i++)
        {
            AgentToolLoopStep.recordObservedStepTargets(
                    ctx,
                    "Step " + i,
                    List.of(new ToolCall("clk-" + i, "click", MAPPER.createObjectNode().put("selector", "#btn-" + i))),
                    Collections.emptyList());
        }

        @SuppressWarnings("unchecked")
        final List<String> bounded = (List<String>) ctx.getTransientData().get(ExecutionContext.KEY_RECENT_STEP_TARGETS);
        Assertions.assertNotNull(bounded);
        Assertions.assertEquals(15, bounded.size(), "Target history must be capped at 15 entries");
        Assertions.assertTrue(bounded.get(0).contains("#btn-3"), "Oldest entries should be evicted first: " + bounded.get(0));
        Assertions.assertTrue(bounded.get(14).contains("#btn-17"));
    }

    @Test
    public void testCrossStepTargetMemoryExcludesFailedStepsAndDeduplicatesSanitizedStepTargets() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("click", "Clicks", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_element_state", "Asserts state", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                throw new AssertionError("Element should be hidden {.bad-wildcard}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("fail_step", "Fails step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Failed");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Done");
            }
        });

        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("productName", "RoadBikeX", false);
        final ExecutionContext flowCtx = new ExecutionContext(sessionData);

        // 1. Step ending via fail_step after an executed click must NOT pollute target memory
        final PlaybookStep failStep = new PlaybookStep("Click missing target");
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, failStep);
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, failStep.getInstruction());
        final AtomicInteger failTurn = new AtomicInteger(0);
        final AgentLoopLlmCaller failCaller = (req, ctx) ->
        {
            if (failTurn.incrementAndGet() == 1)
            {
                return new LlmResponse("Click", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("c-bad", "click", MAPPER.createObjectNode().put("selector", ".wrong-btn"))));
            }
            return new LlmResponse("Fail", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("f-1", "fail_step", MAPPER.createObjectNode().put("reason", "Wrong control"))));
        };
        Assertions.assertThrows(ConclusiveFailureException.class,
                () -> new AgentToolLoopStep(this.registry, new CompositeToolInterceptor(), failCaller, 30).execute(flowCtx));
        Assertions.assertNull(flowCtx.getTransientData().get(ExecutionContext.KEY_RECENT_STEP_TARGETS),
                "fail_step must not record targets into KEY_RECENT_STEP_TARGETS");

        // 2. Step aborting via Stop Criterion 2 AssertionError must NOT record the failing assertion selector
        final PlaybookStep assertFailStep = new PlaybookStep("Verify banner is hidden");
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, assertFailStep);
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, assertFailStep.getInstruction());
        final AgentLoopLlmCaller assertFailCaller = (req, ctx) -> new LlmResponse(
                "Assert", new TokenUsage(10, 10, 20), "mock",
                List.of(new ToolCall("a-bad", "assert_element_state",
                        MAPPER.createObjectNode().put("selector", ".bad-wildcard").put("state", "hidden"))));
        Assertions.assertThrows(AssertionError.class,
                () -> new AgentToolLoopStep(this.registry, new CompositeToolInterceptor(), assertFailCaller, 30).execute(flowCtx));
        Assertions.assertNull(flowCtx.getTransientData().get(ExecutionContext.KEY_RECENT_STEP_TARGETS),
                "Failed assertion must not record .bad-wildcard into KEY_RECENT_STEP_TARGETS");

        // 3. Successful step with sanitized selector deduplicates when ExecuteActionsStep replays post-hook with step.getToolCalls()
        final PlaybookStep okStep = new PlaybookStep("Click '${productName}' card");
        okStep.setRawInstruction("Click '${productName}' card");
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, okStep);
        flowCtx.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", okStep.getRawInstruction());
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click 'RoadBikeX' card");
        final AgentLoopLlmCaller okCaller = (req, ctx) -> new LlmResponse(
                "Clicked", new TokenUsage(10, 10, 20), "mock",
                List.of(
                        new ToolCall("c-ok", "click", MAPPER.createObjectNode().put("selector", "div:has-text(\"RoadBikeX\") button")),
                        new ToolCall("done", "complete_step", MAPPER.createObjectNode().put("summary", "Clicked"))));
        new AgentToolLoopStep(this.registry, new CompositeToolInterceptor(), okCaller, 30).execute(flowCtx);

        // Simulate ExecuteActionsStep endHookStep calling recordObservedStepTargets with sanitized step.getToolCalls()
        AgentToolLoopStep.recordObservedStepTargets(flowCtx, okStep.getRawInstruction(), okStep.getToolCalls(), okStep.getActions());
        @SuppressWarnings("unchecked")
        final List<String> recorded = (List<String>) flowCtx.getTransientData().get(ExecutionContext.KEY_RECENT_STEP_TARGETS);
        Assertions.assertNotNull(recorded);
        Assertions.assertEquals(1, recorded.size(), "Post-step hook must deduplicate identical sanitized step targets: " + recorded);
        Assertions.assertTrue(recorded.get(0).contains("${productName}"), recorded.get(0));
    }

    @Test
    public void testBareSensitivePlaceholderRecoveredInNavigateAndPromptIncludesReminderWithoutLeakingSecret() throws Exception
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("publicUrl", "https://shop.example.test/home", false);
        sessionData.putDynamic("storefront.auth.password", "TestSecret123!", true);
        final ExecutionContext securedContext = new ExecutionContext(sessionData);

        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final AtomicReference<String> executedPassword = new AtomicReference<>();
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("navigate", "Navigates", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedPassword.set(call.arguments().path("password").asText());
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Navigated");
            }
        });

        final String rawInstr = "Navigate to ${publicUrl} with basic auth username 'demoUser' and password '${storefront.auth.password}'.";
        final PlaybookStep pbStep = new PlaybookStep(rawInstr);
        pbStep.setRawInstruction(rawInstr);
        securedContext.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, pbStep);
        securedContext.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", rawInstr);
        securedContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, sessionData.resolveNonSensitiveVariables(rawInstr));

        final AtomicReference<String> capturedUserPrompt = new AtomicReference<>();
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            capturedUserPrompt.set(req.messages().stream()
                    .filter(m -> m.role() == Role.USER)
                    .map(ChatMessage::content)
                    .collect(Collectors.joining("\n")));
            return new LlmResponse("Navigating with credentials", new TokenUsage(10, 10, 20), "mock",
                    List.of(
                            new ToolCall("n-1", "navigate", MAPPER.createObjectNode()
                                    .put("url", "https://shop.example.test/home")
                                    .put("username", "demoUser")
                                    .put("password", "storefront.auth.password")),
                            new ToolCall("c-1", "complete_step", MAPPER.createObjectNode().put("summary", "Navigated"))));
        };

        final ToolInterceptor composite = new CompositeToolInterceptor(new NavigationProvenanceInterceptor());
        final AgentToolLoopStep step = new AgentToolLoopStep(this.registry, composite, caller, 30);
        step.execute(securedContext);

        final String userPrompt = capturedUserPrompt.get();
        Assertions.assertNotNull(userPrompt);
        Assertions.assertFalse(userPrompt.contains("TestSecret123!"), "Secret value must never appear in LLM prompt");
        Assertions.assertFalse(userPrompt.contains("[SENSITIVE_VALUE]"), "Prompt must not bait LLM with literal [SENSITIVE_VALUE]");
        Assertions.assertTrue(userPrompt.contains("- storefront.auth.password: (sensitive — pass ${storefront.auth.password} verbatim)"),
                "Active Session Variables must list referenced sensitive placeholder: " + userPrompt);
        Assertions.assertTrue(userPrompt.contains("${storefront.auth.password}")
                        && userPrompt.contains("Pass sensitive ${variableName} placeholders verbatim"),
                "Prompt should remind LLM to pass referenced sensitive placeholder verbatim: " + userPrompt);

        Assertions.assertEquals("TestSecret123!", executedPassword.get(),
                "Recovered placeholder must resolve to actual secret before navigate execution");
        Assertions.assertFalse(pbStep.getToolCalls().isEmpty());
        Assertions.assertEquals("${storefront.auth.password}",
                pbStep.getToolCalls().get(0).arguments().path("password").asText(),
                "Recorded tool call must persist canonical ${...} placeholder");
    }

    @Test
    public void testSystemPropertySensitivePlaceholdersIncludedInActiveSessionVariablesEvenWhenEmptySessionData() throws Exception
    {
        final String customPropKey = "storefront.auth.password";
        final String neoKey = "neodymium.basicAuth.password";
        final String prevCustomProp = System.getProperty(customPropKey);
        final String prevNeo = System.getProperty(neoKey);
        System.setProperty(customPropKey, "PropSecret987!");
        System.setProperty(neoKey, "NeoBasicSecret654!");

        try
        {
            final SessionData emptySessionData = new SessionData();
            final ExecutionContext propCtx = new ExecutionContext(emptySessionData);

            final ObjectNode schema = MAPPER.createObjectNode();
            schema.put("type", "object");
            final AtomicReference<String> executedPassword = new AtomicReference<>();
            this.registry.register(new AiTool()
            {
                private final ToolDefinition def = new ToolDefinition("navigate", "Navigates", schema);

                @Override
                public ToolDefinition getDefinition()
                {
                    return this.def;
                }

                @Override
                public ToolResult execute(final ToolCall call, final ToolContext ctx)
                {
                    executedPassword.set(call.arguments().path("password").asText());
                    return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
                }
            });
            this.registry.register(new AiTool()
            {
                private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

                @Override
                public ToolDefinition getDefinition()
                {
                    return this.def;
                }

                @Override
                public ToolResult execute(final ToolCall call, final ToolContext ctx)
                {
                    return ToolResult.success(call.callId(), "Done");
                }
            });

            // Case 1: Custom property secret (storefront.auth.password)
            final String instr1 = "Navigate to https://shop.example.test/home with basic auth username 'storefront' and password '${storefront.auth.password}'.";
            final PlaybookStep step1 = new PlaybookStep(instr1);
            step1.setRawInstruction(instr1);
            propCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step1);
            propCtx.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", instr1);
            propCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, instr1);

            final AtomicReference<String> prompt1 = new AtomicReference<>();
            final AgentLoopLlmCaller caller1 = (req, ctx) ->
            {
                prompt1.set(req.messages().stream()
                        .filter(m -> m.role() == Role.USER)
                        .map(ChatMessage::content)
                        .collect(Collectors.joining("\n")));
                return new LlmResponse("Nav", new TokenUsage(10, 10, 20), "mock",
                        List.of(
                                new ToolCall("n-1", "navigate", MAPPER.createObjectNode()
                                        .put("url", "https://shop.example.test/home")
                                        .put("username", "storefront")
                                        .put("password", "storefront.auth.password")),
                                new ToolCall("c-1", "complete_step", MAPPER.createObjectNode().put("summary", "Nav"))));
            };
            new AgentToolLoopStep(this.registry, new CompositeToolInterceptor(new NavigationProvenanceInterceptor()), caller1, 30)
                    .execute(propCtx);

            Assertions.assertFalse(prompt1.get().contains("PropSecret987!"), "System property secret must never appear in prompt");
            Assertions.assertFalse(prompt1.get().contains("[SENSITIVE_VALUE]"), "Prompt must not bait LLM with literal [SENSITIVE_VALUE]");
            Assertions.assertTrue(prompt1.get().contains("- storefront.auth.password: (sensitive — pass ${storefront.auth.password} verbatim)"),
                    "Sensitive system property must appear in Active Session Variables: " + prompt1.get());
            Assertions.assertTrue(prompt1.get().contains("Current step references session variable(s): ${storefront.auth.password}."),
                    "Referenced sensitive property must appear in Current step references: " + prompt1.get());
            Assertions.assertEquals("PropSecret987!", executedPassword.get());
            Assertions.assertEquals("${storefront.auth.password}", step1.getToolCalls().get(0).arguments().path("password").asText());

            // Case 2: neodymium.* sensitive key referenced in step must NOT be filtered out by neodymium. prefix check
            final String instr2 = "Navigate to https://shop.example.test/home with basic auth username 'storefront' and password '${neodymium.basicAuth.password}'.";
            final PlaybookStep step2 = new PlaybookStep(instr2);
            step2.setRawInstruction(instr2);
            propCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step2);
            propCtx.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", instr2);
            propCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, instr2);

            final AtomicReference<String> prompt2 = new AtomicReference<>();
            final AgentLoopLlmCaller caller2 = (req, ctx) ->
            {
                prompt2.set(req.messages().stream()
                        .filter(m -> m.role() == Role.USER)
                        .map(ChatMessage::content)
                        .collect(Collectors.joining("\n")));
                return new LlmResponse("Nav", new TokenUsage(10, 10, 20), "mock",
                        List.of(
                                new ToolCall("n-2", "navigate", MAPPER.createObjectNode()
                                        .put("url", "https://shop.example.test/home")
                                        .put("username", "storefront")
                                        .put("password", "${neodymium.basicAuth.password}")),
                                new ToolCall("c-2", "complete_step", MAPPER.createObjectNode().put("summary", "Nav"))));
            };
            new AgentToolLoopStep(this.registry, new CompositeToolInterceptor(new NavigationProvenanceInterceptor()), caller2, 30)
                    .execute(propCtx);

            Assertions.assertFalse(prompt2.get().contains("NeoBasicSecret654!"), "Secret must never leak into prompt");
            Assertions.assertFalse(prompt2.get().contains("[SENSITIVE_VALUE]"), "Prompt must not bait LLM with literal [SENSITIVE_VALUE]");
            Assertions.assertTrue(prompt2.get().contains("- neodymium.basicAuth.password: (sensitive — pass ${neodymium.basicAuth.password} verbatim)"),
                    "Step-referenced neodymium.* sensitive key must not be hidden by prefix filter: " + prompt2.get());
            Assertions.assertTrue(prompt2.get().contains("Current step references session variable(s): ${neodymium.basicAuth.password}."),
                    prompt2.get());
            Assertions.assertEquals("NeoBasicSecret654!", executedPassword.get());
        }
        finally
        {
            if (prevCustomProp == null)
            {
                System.clearProperty(customPropKey);
            }
            else
            {
                System.setProperty(customPropKey, prevCustomProp);
            }
            if (prevNeo == null)
            {
                System.clearProperty(neoKey);
            }
            else
            {
                System.setProperty(neoKey, prevNeo);
            }
        }
    }

    @Test
    public void testCompoundStepSubStepsRecoverBareSensitivePlaceholderAndIncludeReminder() throws Exception
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("publicUser", "demoUser", false);
        sessionData.putDynamic("storefront.auth.password", "TestSecret123!", true);
        final ExecutionContext securedContext = new ExecutionContext(sessionData);

        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final AtomicReference<String> executedPassword = new AtomicReference<>();
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("fill", "Fills input", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                if ("#password".equals(call.arguments().path("selector").asText()))
                {
                    executedPassword.set(call.arguments().path("text").asText());
                }
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Filled");
            }
        });

        final PlaybookStep parent = new PlaybookStep("Enter login credentials:");
        final PlaybookStep sub1 = new PlaybookStep("Type 'demoUser' into username and verify > 12");
        sub1.setRawInstruction("Type '${publicUser}' into username and verify > ${storedPreviousCount}");
        final PlaybookStep sub2 = new PlaybookStep("Type '${storefront.auth.password}' into password");
        sub2.setRawInstruction("Type '${storefront.auth.password}' into password");
        parent.setSubSteps(List.of(sub1, sub2));
        sessionData.putDynamic("storedPreviousCount", "12", false);
        securedContext.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, parent);
        securedContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Enter login credentials:");
        securedContext.getTransientData().put(ExecutionContext.KEY_INTERNAL_MILESTONES,
                List.of("Type 'demoUser' into username and verify > 12", "Type '${storefront.auth.password}' into password"));

        final AtomicReference<String> capturedUserPrompt = new AtomicReference<>();
        final AgentLoopLlmCaller caller = (req, ctx) ->
        {
            capturedUserPrompt.set(req.messages().stream()
                    .filter(m -> m.role() == Role.USER)
                    .map(ChatMessage::content)
                    .collect(Collectors.joining("\n")));
            return new LlmResponse("Filling password", new TokenUsage(10, 10, 20), "mock",
                    List.of(
                            new ToolCall("f-1", "fill", MAPPER.createObjectNode()
                                    .put("selector", "#password")
                                    .put("text", "storefront.auth.password")),
                            new ToolCall("c-1", "complete_step", MAPPER.createObjectNode().put("summary", "Filled"))));
        };

        final AgentToolLoopStep step = new AgentToolLoopStep(
                this.registry, new CompositeToolInterceptor(), caller, 30);
        step.execute(securedContext);

        final String userPrompt = capturedUserPrompt.get();
        Assertions.assertNotNull(userPrompt);
        Assertions.assertFalse(userPrompt.contains("TestSecret123!"), "Secret value must never leak into prompt");
        Assertions.assertFalse(userPrompt.contains("[SENSITIVE_VALUE]"), "Prompt must not bait LLM with literal [SENSITIVE_VALUE]");
        Assertions.assertTrue(userPrompt.contains("- storefront.auth.password: (sensitive — pass ${storefront.auth.password} verbatim)"),
                "Milestone-referenced sensitive placeholder must appear in Active Session Variables: " + userPrompt);
        Assertions.assertTrue(userPrompt.contains("${publicUser}") && userPrompt.contains("${storedPreviousCount}"),
                "Non-sensitive rawInstruction refs inside compound sub-steps must be preserved: " + userPrompt);
        Assertions.assertTrue(userPrompt.contains("${storefront.auth.password}")
                        && userPrompt.contains("Pass sensitive ${variableName} placeholders verbatim"),
                "Milestone-referenced sensitive placeholder must appear in reminder: " + userPrompt);
        Assertions.assertEquals("TestSecret123!", executedPassword.get(),
                "Bare sensitive placeholder inside compound step sub-step must be recovered and resolved");
        Assertions.assertEquals("${storefront.auth.password}",
                parent.getToolCalls().get(0).arguments().path("text").asText());
    }

    @Test
    public void testOptionA1UnexpandedPromptGuardRetrySentinelAndStepScopedRecording() throws Exception
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("searchTerm", "table", false);
        sessionData.putDynamic("random", "3000", false);
        sessionData.putDynamic("secret.pin", "9017", true);
        sessionData.putDynamic("basicAuth.password", "SuperSecretAuth!", true);

        final ExecutionContext flowCtx = new ExecutionContext(sessionData);
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final List<String> executedArgs = new ArrayList<>();

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("navigate", "Navigates", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedArgs.add("nav:" + call.arguments().path("password").asText());
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_text", "Asserts text", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedArgs.add("assert:" + call.arguments().path("selector").asText() + "=" + call.arguments().path("expectedText").asText());
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Done");
            }
        });

        // Part A: Step with ${basicAuth.password}: guard rejects literal [SENSITIVE_VALUE], retry succeeds with ${basicAuth.password}
        final PlaybookStep authStep = new PlaybookStep("Open https://shop.example.test/admin with username 'admin' and password '${basicAuth.password}'");
        authStep.setRawInstruction(authStep.getInstruction());
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, authStep);
        flowCtx.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", authStep.getRawInstruction());
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, authStep.getInstruction());

        final AtomicInteger authTurn = new AtomicInteger(0);
        final AtomicReference<String> authPrompt = new AtomicReference<>();
        final AgentLoopLlmCaller authCaller = (req, ctx) ->
        {
            if (authTurn.incrementAndGet() == 1)
            {
                authPrompt.set(req.userMessage());
                return new LlmResponse("Try sentinel", new TokenUsage(10, 10, 20), "mock",
                        List.of(new ToolCall("n-bad", "navigate", MAPPER.createObjectNode()
                                .put("url", "https://shop.example.test/admin")
                                .put("username", "admin")
                                .put("password", "[SENSITIVE_VALUE]"))));
            }
            return new LlmResponse("Use placeholder", new TokenUsage(10, 10, 20), "mock",
                    List.of(
                            new ToolCall("n-ok", "navigate", MAPPER.createObjectNode()
                                    .put("url", "https://shop.example.test/admin")
                                    .put("username", "admin")
                                    .put("password", "${basicAuth.password}")),
                            new ToolCall("c-ok", "complete_step", MAPPER.createObjectNode().put("summary", "Authed"))));
        };

        new AgentToolLoopStep(this.registry, null, authCaller, 30).execute(flowCtx);
        Assertions.assertFalse(authPrompt.get().contains("[SENSITIVE_VALUE]"));
        Assertions.assertFalse(authPrompt.get().contains("random"));
        Assertions.assertFalse(authPrompt.get().contains("secret.pin"));
        Assertions.assertTrue(executedArgs.contains("nav:SuperSecretAuth!"));
        Assertions.assertEquals("${basicAuth.password}", authStep.getToolCalls().get(0).arguments().path("password").asText());

        // Part B: Unexpanded prompt for ${searchTerm}, guard preserves literal selector .products table #echo,
        // and recorded calls/actions keep .products table, Editable, 82901749, 82743000 intact.
        final PlaybookStep searchStep = new PlaybookStep("Verify .products table shows \"table\" instead of \"Editable\", order \"82901749\", code \"82743000\"");
        searchStep.setRawInstruction("Verify .products table shows \"${searchTerm}\" instead of \"Editable\", order \"82901749\", code \"82743000\"");
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, searchStep);
        flowCtx.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", searchStep.getRawInstruction());
        flowCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, searchStep.getInstruction());

        final AtomicReference<String> searchPrompt = new AtomicReference<>();
        final AtomicInteger searchTurns = new AtomicInteger(0);
        final AgentLoopLlmCaller searchCaller = (req, ctx) ->
        {
            searchTurns.incrementAndGet();
            searchPrompt.set(req.userMessage());
            return new LlmResponse("Assert row", new TokenUsage(10, 10, 20), "mock",
                    List.of(
                            new ToolCall("a-1", "assert_text", MAPPER.createObjectNode()
                                    .put("selector", ".products table #echo")
                                    .put("expectedText", "${searchTerm}")),
                            new ToolCall("a-2", "assert_text", MAPPER.createObjectNode()
                                    .put("selector", ".products table #state")
                                    .put("expectedText", "Editable")),
                            new ToolCall("a-3", "assert_text", MAPPER.createObjectNode()
                                    .put("selector", ".products table #order")
                                    .put("expectedText", "82901749")),
                            new ToolCall("a-4", "assert_text", MAPPER.createObjectNode()
                                    .put("selector", ".products table #code")
                                    .put("expectedText", "82743000")),
                            new ToolCall("c-2", "complete_step", MAPPER.createObjectNode().put("summary", "Verified all"))));
        };

        new AgentToolLoopStep(this.registry, null, searchCaller, 30).execute(flowCtx);
        Assertions.assertEquals(1, searchTurns.get());
        Assertions.assertTrue(searchPrompt.get().contains("\"${searchTerm}\""),
                "Prompt must preserve unexpanded ${searchTerm} template: " + searchPrompt.get());
        Assertions.assertTrue(searchPrompt.get().contains("- searchTerm: \"table\""));
        Assertions.assertFalse(searchPrompt.get().contains("random"));
        Assertions.assertTrue(executedArgs.contains("assert:.products table #echo=table"));

        Assertions.assertEquals(".products table #echo", searchStep.getToolCalls().get(0).arguments().path("selector").asText());
        Assertions.assertEquals("${searchTerm}", searchStep.getToolCalls().get(0).arguments().path("expectedText").asText());
        Assertions.assertEquals(".products table #state", searchStep.getToolCalls().get(1).arguments().path("selector").asText());
        Assertions.assertEquals("Editable", searchStep.getToolCalls().get(1).arguments().path("expectedText").asText());
        Assertions.assertEquals("82901749", searchStep.getToolCalls().get(2).arguments().path("expectedText").asText());
        Assertions.assertEquals("82743000", searchStep.getToolCalls().get(3).arguments().path("expectedText").asText());
        Assertions.assertEquals(".products table #echo", searchStep.getActions().get(0).getTarget());
        Assertions.assertEquals("Editable", searchStep.getActions().get(1).getValue());
        Assertions.assertEquals("82901749", searchStep.getActions().get(2).getValue());
        Assertions.assertEquals("82743000", searchStep.getActions().get(3).getValue());

        // Part C: GitHub #487 Scenario 1 LlmSanitizerHelper wire round-trip ("82901749" -> "82[MASKED_VAR_secret.pin]49"
        // -> "82${secret.pin}49") must NOT deadlock against ToolCallPlaceholderGuard in default chain.
        executedArgs.clear();
        final PlaybookStep rtStep = new PlaybookStep("Verify order \"82901749\" for \"table\"");
        rtStep.setRawInstruction("Verify order \"82901749\" for \"${searchTerm}\"");
        final ExecutionContext rtCtx = new ExecutionContext(sessionData);
        rtCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, rtStep);
        rtCtx.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", rtStep.getRawInstruction());
        rtCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, rtStep.getInstruction());

        final AtomicInteger rtTurns = new AtomicInteger(0);
        final ExecutionContext previousActive = ExecutionContext.getActiveContext();
        ExecutionContext.setActiveContext(rtCtx);
        try
        {
            final AgentLoopLlmCaller rtCaller = (req, ctx) ->
            {
                rtTurns.incrementAndGet();
                final SanitizedPayload payload = LlmSanitizerHelper.sanitizeRequest(req);
                final LlmRequest sanitizedReq = LlmSanitizerHelper.toSanitizedRequest(req, payload);
                Assertions.assertTrue(sanitizedReq.userMessage().contains("82[MASKED_VAR_secret.pin]49"),
                    "Wire sanitizer masks colliding secret substring: " + sanitizedReq.userMessage());
                final LlmResponse rawResp = new LlmResponse("Assert order", new TokenUsage(10, 10, 20), "mock",
                    List.of(
                        new ToolCall("rt-1", "assert_text", MAPPER.createObjectNode()
                            .put("selector", ".products table #order")
                            .put("expectedText", "82[MASKED_VAR_secret.pin]49")),
                        new ToolCall("rt-2", "complete_step", MAPPER.createObjectNode().put("summary", "Verified order"))));
                return LlmSanitizerHelper.unmaskResponse(rawResp, payload.maskToVariableMap());
            };
            new AgentToolLoopStep(this.registry, null, rtCaller, 10).execute(rtCtx);
        }
        finally
        {
            ExecutionContext.setActiveContext(previousActive);
        }
        Assertions.assertEquals(1, rtTurns.get(), "LlmSanitizerHelper unmask round-trip must complete in 1 turn without guard deadlock");
        Assertions.assertTrue(executedArgs.contains("assert:.products table #order=82901749"),
            "Resolved assertion must receive full runtime order number: " + executedArgs);
    }

    @Test
    public void testTurnTwoMilestonesUnexpandedSyntheticParentOmittedAndInteractiveEditRefreshesVars() throws Exception
    {
        registerMockSuccessTool("click", "Clicks element", "{\"status\":\"SUCCESS\"}");
        registerMockSuccessTool("assert_text", "Asserts text", "{\"status\":\"SUCCESS\"}");

        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("searchTerm", "table", false);
        sessionData.putDynamic("editedVar", "desk-lamp", false);
        sessionData.putDynamic("synthSecret", "ShouldNotRenderInScoping", false);

        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final MockTargetExecutor compoundExecutor = new MockTargetExecutor();
        compoundExecutor.enqueueState(new BrowserSutState("<div id='echo'>Echo</div>", Collections.emptyList(), "h1"));
        final AiSession session = AiSession.mock(ExecutionMode.LLM_ONLY, sessionData, new LlmRegistry(), eventBus, compoundExecutor);
        final ExecutionContext compoundCtx = session.getExecutionContext();
        compoundCtx.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, compoundExecutor);

        // 1. Compound step with synthetic parent header + pre-resolved KEY_INTERNAL_MILESTONES keeps Turn 2+ unexpanded and omits synthetic parent
        final PlaybookStep synthParent = new PlaybookStep("Substeps begining with ${synthSecret}");
        synthParent.setRawInstruction("Substeps begining with ${synthSecret}");
        final PlaybookStep compound = new PlaybookStep("Search and verify:");
        compound.setRawInstruction("Search and verify:");
        compound.setParent(synthParent);
        final PlaybookStep sub1 = new PlaybookStep("Enter \"table\" (hint: #btn-table)");
        sub1.setRawInstruction("Enter \"${searchTerm}\" (hint: #btn-${searchTerm})");
        final PlaybookStep sub2 = new PlaybookStep("Verify \"table\" shows");
        sub2.setRawInstruction("Verify \"${searchTerm}\" shows");
        compound.setSubSteps(List.of(sub1, sub2));

        compoundCtx.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        compoundCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, compound);
        compoundCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Search and verify:");
        compoundCtx.getTransientData().put(ExecutionContext.KEY_INTERNAL_MILESTONES,
            List.of("Enter \"table\" (hint: #btn-table)", "Verify \"table\" shows"));

        final AtomicReference<String> turn1Prompt = new AtomicReference<>();
        final AtomicReference<String> turn2Prompt = new AtomicReference<>();
        final AtomicInteger turn = new AtomicInteger(0);
        final AgentLoopLlmCaller compoundCaller = (req, ctx) ->
        {
            final int t = turn.incrementAndGet();
            if (t == 1)
            {
                turn1Prompt.set(req.userMessage());
                return new LlmResponse("Step 1", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("c1", "click", MAPPER.createObjectNode().put("selector", "#btn-${searchTerm}"))));
            }
            turn2Prompt.set(req.messages().get(req.messages().size() - 1).content());
            return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                List.of(
                    new ToolCall("a1", "assert_text", MAPPER.createObjectNode().put("selector", "#echo").put("expectedText", "${searchTerm}")),
                    new ToolCall("done", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
        };

        new AgentToolLoopStep(this.registry, null, compoundCaller, 10).execute(compoundCtx);
        Assertions.assertFalse(turn1Prompt.get().contains("### Scoping Context:"),
            "Synthetic 'Substeps begining with ...' parent must not appear in Scoping Context");
        Assertions.assertTrue(turn1Prompt.get().contains("`#btn-${searchTerm}`"),
            "Substep hint should keep unexpanded placeholder in Target Selector Hint");
        Assertions.assertTrue(turn2Prompt.get().contains("\"${searchTerm}\""),
            "Turn 2+ compound milestones prompt must preserve unexpanded ${searchTerm}");
        Assertions.assertFalse(turn2Prompt.get().contains("\"table\""),
            "Turn 2+ compound milestones must not leak resolved literal");

        // 2. Interactive step edit preserves ${editedVar} on step.instruction and appends refreshed Active Session Variables
        final PlaybookStep editStep = new PlaybookStep("Enter \"${searchTerm}\"");
        editStep.setRawInstruction("Enter \"${searchTerm}\"");
        final ExecutionEventBus editBus = new ExecutionEventBus();
        final AiSession editSession = AiSession.mock(ExecutionMode.LLM_ONLY, sessionData, new LlmRegistry(), editBus, new MockTargetExecutor());
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("edit-refresh-run");
        final InteractiveConsoleListener listener = new InteractiveConsoleListener(engine, editSession, true);
        editBus.registerListener(listener);

        final ExecutionContext editCtx = editSession.getExecutionContext();
        editCtx.getTransientData().put(ExecutionContext.KEY_SESSION, editSession);
        editCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, editStep);
        editCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Enter \"table\"");
        editCtx.getTransientData().put("KEY_REQUIRE_CONFIRMATION_ONCE", Boolean.TRUE);

        final AtomicBoolean editDone = new AtomicBoolean(false);
        final Thread editThread = new Thread(() ->
        {
            try
            {
                final Field pauseField = InteractiveConsoleEngine.class.getDeclaredField("currentPauseId");
                pauseField.setAccessible(true);
                @SuppressWarnings("unchecked")
                final AtomicReference<String> currentPause = (AtomicReference<String>) pauseField.get(engine);
                final Field pendingField = InteractiveConsoleEngine.class.getDeclaredField("pendingAction");
                pendingField.setAccessible(true);
                @SuppressWarnings("unchecked")
                final AtomicReference<JsonObject> pending = (AtomicReference<JsonObject>) pendingField.get(engine);
                final Field lockField = InteractiveConsoleEngine.class.getDeclaredField("lock");
                lockField.setAccessible(true);
                final Object lock = lockField.get(engine);

                String lastHandledPause = null;
                boolean submittedUpdate = false;
                for (int attempts = 0; attempts < 200 && !editDone.get(); attempts++)
                {
                    final String pauseId = currentPause.get();
                    if (pauseId != null && !pauseId.equals(lastHandledPause))
                    {
                        final JsonObject actionObj = new JsonObject();
                        if (!submittedUpdate)
                        {
                            editStep.setRawInstruction("Verify \"${editedVar}\"");
                            actionObj.addProperty("action", "UPDATE_STEP");
                            submittedUpdate = true;
                        }
                        else
                        {
                            actionObj.addProperty("action", "RUN");
                        }
                        pending.set(actionObj);
                        lastHandledPause = pauseId;
                        synchronized (lock)
                        {
                            lock.notifyAll();
                        }
                    }
                    Thread.sleep(25);
                }
            }
            catch (final Exception ignored)
            {
            }
        });
        editThread.setDaemon(true);
        editThread.start();

        final AtomicReference<String> postEditPrompt = new AtomicReference<>();
        final AgentLoopLlmCaller editCaller = (req, ctx) ->
        {
            postEditPrompt.set(req.messages().get(req.messages().size() - 1).content());
            return new LlmResponse("Edited", new TokenUsage(10, 10, 20), "mock",
                List.of(
                    new ToolCall("ed1", "assert_text", MAPPER.createObjectNode().put("selector", "#out").put("expectedText", "${editedVar}")),
                    new ToolCall("ed2", "complete_step", MAPPER.createObjectNode().put("summary", "Verified edited var"))));
        };

        try
        {
            new AgentToolLoopStep(this.registry, null, editCaller, 10).execute(editCtx);
        }
        finally
        {
            editDone.set(true);
        }
        Assertions.assertNotNull(postEditPrompt.get());
        Assertions.assertTrue(postEditPrompt.get().contains("Updated Test Instruction:\nVerify \"${editedVar}\""),
            "Edited instruction must stay unexpanded: " + postEditPrompt.get());
        Assertions.assertTrue(postEditPrompt.get().contains("### Active Session Variables:")
            && postEditPrompt.get().contains("- editedVar: \"desk-lamp\""),
            "Edited prompt must include refreshed Active Session Variables: " + postEditPrompt.get());
        Assertions.assertEquals("Verify \"${editedVar}\"", editStep.getInstruction(),
            "PlaybookStep.instruction must preserve placeholder after interactive edit");
    }

    @Test
    public void testCompoundSecretPromptHintFallbacksAndSteplessScope() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode().put("type", "object");
        final List<String> filledTexts = new ArrayList<>();
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("fill", "Fill field", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                filledTexts.add(call.arguments().path("selector").asText() + "=" + call.arguments().path("text").asText());
                return ToolResult.success(call.callId(), "Filled");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("click", "Click", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Clicked");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Complete", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Done");
            }
        });

        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("api.password", "SuperSecret42!", true);
        sessionData.putDynamic("authHeader", "Bearer ${api.password}", false);
        sessionData.putDynamic("password", "Secret!123", true);
        sessionData.putDynamic("unscopedSecret", "Hidden!99", true);
        sessionData.putDynamic("searchTerm", "table", false);

        // Compound non-sensitive var embedding secret renders sentinel-free without plaintext;
        // unreferenced bare sensitive key stays literal while step-scoped bare sensitive key recovers to ${password}
        final MockTargetExecutor exec = new MockTargetExecutor();
        exec.enqueueState(new BrowserSutState("<input id='help'/><input id='pwd'/>", Collections.emptyList(), "h1"));
        final AiSession session1 = AiSession.mock(ExecutionMode.LLM_ONLY, sessionData, new LlmRegistry(), new ExecutionEventBus(), exec);
        final ExecutionContext ctx1 = session1.getExecutionContext();
        ctx1.getTransientData().put(ExecutionContext.KEY_SESSION, session1);
        ctx1.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, exec);
        final PlaybookStep step1 = new PlaybookStep("Send ${authHeader}, fill \"unscopedSecret\" into #help and enter ${password} into #pwd");
        step1.setRawInstruction("Send ${authHeader}, fill \"unscopedSecret\" into #help and enter ${password} into #pwd");
        ctx1.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step1);
        ctx1.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, step1.getInstruction());

        final AtomicReference<String> prompt1 = new AtomicReference<>();
        final AgentLoopLlmCaller caller1 = (req, ctx) ->
        {
            prompt1.set(req.userMessage());
            return new LlmResponse("Fill", new TokenUsage(10, 10, 20), "mock", List.of(
                new ToolCall("f1", "fill", MAPPER.createObjectNode().put("selector", "#help").put("text", "unscopedSecret")),
                new ToolCall("f2", "fill", MAPPER.createObjectNode().put("selector", "#pwd").put("text", "password")),
                new ToolCall("d1", "complete_step", MAPPER.createObjectNode().put("summary", "Filled"))));
        };
        new AgentToolLoopStep(this.registry, new ToolCallPlaceholderGuard(), caller1, 10).execute(ctx1);
        Assertions.assertTrue(prompt1.get().contains("- authHeader: (sensitive — pass ${authHeader} verbatim)"),
            "Compound var embedding secret must be listed as sensitive: " + prompt1.get());
        Assertions.assertFalse(prompt1.get().contains("SuperSecret42!"));
        Assertions.assertFalse(prompt1.get().contains("[MASKED_"));
        Assertions.assertEquals(List.of("#help=unscopedSecret", "#pwd=Secret!123"), filledTexts);

        // H4 & M7a: parent ${searchTerm} header (no hint) still picks up sub1 hint and retains sub2 hint in Turn 2+ milestones
        final MockTargetExecutor exec2 = new MockTargetExecutor();
        exec2.enqueueState(new BrowserSutState("<button id='btn-table'/>", Collections.emptyList(), "h1"));
        final AiSession session2 = AiSession.mock(ExecutionMode.LLM_ONLY, sessionData, new LlmRegistry(), new ExecutionEventBus(), exec2);
        final ExecutionContext ctx2 = session2.getExecutionContext();
        ctx2.getTransientData().put(ExecutionContext.KEY_SESSION, session2);
        ctx2.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, exec2);
        final PlaybookStep compound = new PlaybookStep("Search \"${searchTerm}\" in catalog:");
        compound.setRawInstruction("Search \"${searchTerm}\" in catalog:");
        final PlaybookStep sub1 = new PlaybookStep("Click result (hint: #btn-table)");
        sub1.setRawInstruction("Click result (hint: #btn-${searchTerm})");
        final PlaybookStep sub2 = new PlaybookStep("Click ok (hint: #ok-table)");
        sub2.setRawInstruction("Click ok (hint: #ok-${searchTerm})");
        compound.setSubSteps(List.of(sub1, sub2));
        ctx2.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, compound);
        ctx2.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Search \"table\" in catalog:");
        ctx2.getTransientData().put(ExecutionContext.KEY_INTERNAL_MILESTONES,
            List.of("Click result (hint: #btn-table)", "Click ok (hint: #ok-table)"));

        final AtomicReference<String> turn1CompPrompt = new AtomicReference<>();
        final AtomicReference<String> turn2CompPrompt = new AtomicReference<>();
        final AtomicInteger compTurn = new AtomicInteger(0);
        final AgentLoopLlmCaller compCaller = (req, ctx) ->
        {
            if (compTurn.incrementAndGet() == 1)
            {
                turn1CompPrompt.set(req.userMessage());
                return new LlmResponse("T1", new TokenUsage(10, 10, 20), "mock",
                    List.of(new ToolCall("c1", "click", MAPPER.createObjectNode().put("selector", "#btn-${searchTerm}"))));
            }
            turn2CompPrompt.set(req.messages().get(req.messages().size() - 1).content());
            return new LlmResponse("T2", new TokenUsage(10, 10, 20), "mock", List.of(
                new ToolCall("c2", "click", MAPPER.createObjectNode().put("selector", "#ok-${searchTerm}")),
                new ToolCall("d2", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
        };
        new AgentToolLoopStep(this.registry, new ToolCallPlaceholderGuard(), compCaller, 10).execute(ctx2);
        Assertions.assertTrue(turn1CompPrompt.get().contains("Target element selector: `#btn-${searchTerm}`"),
            "Parent ${...} header without hint must still surface substep hint: " + turn1CompPrompt.get());
        Assertions.assertTrue(turn2CompPrompt.get().contains("(hint: #ok-${searchTerm})"),
            "Turn 2 milestones must keep unexpanded 2nd substep hint: " + turn2CompPrompt.get());

        // H5 & M7b: "If (hint: #btn-${searchTerm}) is visible, click it" must not throw IllegalArgumentException;
        // step-less 0-var instruction must not advertise unreferenced variables
        final AiSession session3 = AiSession.mock(ExecutionMode.LLM_ONLY, sessionData, new LlmRegistry(), new ExecutionEventBus(), new MockTargetExecutor());
        final ExecutionContext ctx3 = session3.getExecutionContext();
        ctx3.getTransientData().put(ExecutionContext.KEY_SESSION, session3);
        final PlaybookStep ifStep = new PlaybookStep("If (hint: #btn-${searchTerm}) is visible, click it");
        ifStep.setRawInstruction("If (hint: #btn-${searchTerm}) is visible, click it");
        ctx3.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, ifStep);
        ctx3.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "If is visible, click it");
        final AtomicReference<String> ifPrompt = new AtomicReference<>();
        new AgentToolLoopStep(this.registry, null, (req, ctx) ->
        {
            ifPrompt.set(req.userMessage());
            return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                List.of(new ToolCall("d3", "complete_step", MAPPER.createObjectNode().put("summary", "Ok"))));
        }, 10).execute(ctx3);
        Assertions.assertTrue(ifPrompt.get().contains("If #btn-${searchTerm} is visible, click it"), ifPrompt.get());

        final AiSession session4 = AiSession.mock(ExecutionMode.LLM_ONLY, sessionData, new LlmRegistry(), new ExecutionEventBus(), new MockTargetExecutor());
        final ExecutionContext ctx4 = session4.getExecutionContext();
        ctx4.getTransientData().put(ExecutionContext.KEY_SESSION, session4);
        ctx4.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click Checkout");
        final AtomicReference<String> stepLessPrompt = new AtomicReference<>();
        new AgentToolLoopStep(this.registry, new ToolCallPlaceholderGuard(), (req, ctx) ->
        {
            stepLessPrompt.set(req.userMessage());
            return new LlmResponse("Done", new TokenUsage(10, 10, 20), "mock",
                List.of(new ToolCall("d4", "complete_step", MAPPER.createObjectNode().put("summary", "Ok"))));
        }, 10).execute(ctx4);
        Assertions.assertFalse(stepLessPrompt.get().contains("### Active Session Variables:"),
            "Step-less 0-placeholder instruction must not advertise unallowlisted vars: " + stepLessPrompt.get());

        // Pass 3 H3 & L8: buildResolvedAction uses step-scoped secrets-only scrubbing, and programmatic parent keeps ${...} unexpanded
        final SessionData h3Data = new SessionData();
        h3Data.putDynamic("cvv", "421", true);
        h3Data.putDynamic("secret.pin", "9017", true);
        h3Data.putDynamic("searchTerm", "table", false);

        final PlaybookStep progParent = new PlaybookStep("Search \"${searchTerm}\" section");
        progParent.setRawInstruction(null);
        final PlaybookStep childStep = new PlaybookStep("Enter ${cvv}");
        childStep.setRawInstruction("Enter ${cvv}");
        childStep.setParent(progParent);

        final List<ActionExecutedEvent> telemetryEvents = new ArrayList<>();
        final ExecutionEventBus h3Bus = new ExecutionEventBus();
        h3Bus.registerListener(ev ->
        {
            if (ev instanceof final ActionExecutedEvent aee)
            {
                telemetryEvents.add(aee);
            }
        });
        final AiSession h3Session = AiSession.mock(ExecutionMode.LLM_ONLY, h3Data, new LlmRegistry(), h3Bus, new MockTargetExecutor());
        final ExecutionContext h3Ctx = h3Session.getExecutionContext();
        h3Ctx.getTransientData().put(ExecutionContext.KEY_SESSION, h3Session);
        h3Ctx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, childStep);
        h3Ctx.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", "Enter ${cvv}");
        h3Ctx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Enter [REDACTED]");

        final AtomicReference<String> h3Prompt = new AtomicReference<>();
        new AgentToolLoopStep(this.registry, new ToolCallPlaceholderGuard(), (req, ctx) ->
        {
            h3Prompt.set(req.userMessage());
            return new LlmResponse("Fill", new TokenUsage(10, 10, 20), "mock", List.of(
                new ToolCall("f-cvv", "fill", MAPPER.createObjectNode()
                    .put("selector", "#cvv")
                    .put("text", "421 9017")),
                new ToolCall("d-cvv", "complete_step", MAPPER.createObjectNode().put("summary", "Ok"))));
        }, 10).execute(h3Ctx);
        Assertions.assertTrue(h3Prompt.get().contains("### Scoping Context:\nSearch \"${searchTerm}\" section"),
            "Programmatic parent with null rawInstruction must preserve ${searchTerm}: " + h3Prompt.get());
        Assertions.assertEquals(1, telemetryEvents.size());
        Assertions.assertEquals("${cvv} [REDACTED]", telemetryEvents.get(0).getResolvedAction().getValue());
        Assertions.assertFalse(telemetryEvents.get(0).getResolvedAction().getValue().contains("421"));
        Assertions.assertFalse(telemetryEvents.get(0).getResolvedAction().getValue().contains("secret.pin"));
    }

    @Test
    public void testScopingMilestonesFallbackNormalizeAndChildParentOrder() throws Exception
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final List<String> executedFillTexts = new ArrayList<>();
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("fill", "Fills input", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                executedFillTexts.add(call.arguments().path("text").asText());
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });
        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("complete_step", "Completes step", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Done");
            }
        });

        // Part 1 (H1 & L2): Single-shot ignores stale fallback/milestones when step & subSteps exist,
        // restricts normalizePlaceholders to explicitStepVariables (so bare unreferenced stored secret stays literal),
        // and attaches child.setParent(parent) before sanitizing reasoning.
        final SessionData data = new SessionData();
        data.putDynamic("searchTerm", "table", false);
        data.putDynamic("childVar", "Shoes", false);
        data.putDynamic("staleFallbackVar", "FallVal", false);
        data.putDynamic("staleMilestoneVar", "MileVal", false);
        data.putStored("storedPin", "9017", true);

        final PlaybookStep parent = new PlaybookStep("Search \"${searchTerm}\" section");
        parent.setRawInstruction("Search \"${searchTerm}\" section");
        final PlaybookStep child = new PlaybookStep("Verify ${childVar}");
        child.setRawInstruction("Verify ${childVar}");
        child.setReasoning("Checking table for Shoes");
        parent.setSubSteps(List.of(child));
        Assertions.assertNull(child.getParent());

        final AiSession session = AiSession.mock(ExecutionMode.LLM_ONLY, data, new LlmRegistry(), new ExecutionEventBus(), new MockTargetExecutor());
        final ExecutionContext ctx = session.getExecutionContext();
        ctx.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        ctx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, parent);
        ctx.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", "Search \"${searchTerm}\" section");
        ctx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Stale fallback ${staleFallbackVar}");
        ctx.getTransientData().put(ExecutionContext.KEY_INTERNAL_MILESTONES, List.of("Stale milestone ${staleMilestoneVar}"));

        final AtomicReference<String> capturedPrompt = new AtomicReference<>();
        new AgentToolLoopStep(this.registry, new ToolCallPlaceholderGuard(), (req, lCtx) ->
        {
            capturedPrompt.set(req.userMessage());
            return new LlmResponse("Run", new TokenUsage(10, 10, 20), "mock", List.of(
                new ToolCall("f1", "fill", MAPPER.createObjectNode().put("selector", "#q1").put("text", "storedPin")),
                new ToolCall("d1", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
        }, 10).execute(ctx);

        Assertions.assertTrue(capturedPrompt.get().contains("Current step references session variable(s): ${childVar}, ${searchTerm}."),
            capturedPrompt.get());
        Assertions.assertFalse(capturedPrompt.get().contains("staleFallbackVar"), capturedPrompt.get());
        Assertions.assertFalse(capturedPrompt.get().contains("staleMilestoneVar"), capturedPrompt.get());
        Assertions.assertEquals(List.of("storedPin"), executedFillTexts);
        Assertions.assertSame(parent, child.getParent());
        Assertions.assertEquals("Checking ${searchTerm} for ${childVar}", child.getReasoning());

        // Part 2 (H1 multi-turn L1600): Multi-turn normalizePlaceholders uses explicitStepVariables, not stored variables
        executedFillTexts.clear();
        final SessionData data2 = new SessionData();
        data2.putDynamic("searchTerm", "table", false);
        data2.putDynamic("stepPin", "4210", true);
        data2.putStored("storedPin", "9017", true);

        final PlaybookStep mtStep = new PlaybookStep("Search ${searchTerm} with ${stepPin}");
        mtStep.setRawInstruction("Search ${searchTerm} with ${stepPin}");
        final AiSession mtSession = AiSession.mock(ExecutionMode.LLM_ONLY, data2, new LlmRegistry(), new ExecutionEventBus(), new MockTargetExecutor());
        final ExecutionContext mtCtx = mtSession.getExecutionContext();
        mtCtx.getTransientData().put(ExecutionContext.KEY_SESSION, mtSession);
        mtCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, mtStep);
        mtCtx.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", "Search ${searchTerm} with ${stepPin}");
        mtCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Search table with [REDACTED]");

        final AtomicInteger turnCounter = new AtomicInteger(0);
        new AgentToolLoopStep(this.registry, new ToolCallPlaceholderGuard(), (req, lCtx) ->
        {
            final int turnIdx = turnCounter.getAndIncrement();
            if (turnIdx == 0)
            {
                return new LlmResponse("Turn 1", new TokenUsage(10, 10, 20), "mock", List.of(
                    new ToolCall("t1", "fill", MAPPER.createObjectNode().put("selector", "#t1").put("text", "storedPin"))));
            }
            if (turnIdx == 1)
            {
                return new LlmResponse("Turn 2", new TokenUsage(10, 10, 20), "mock", List.of(
                    new ToolCall("t2", "fill", MAPPER.createObjectNode().put("selector", "#t2").put("text", "stepPin"))));
            }
            if (turnIdx == 2)
            {
                return new LlmResponse("Turn 3", new TokenUsage(10, 10, 20), "mock", List.of(
                    new ToolCall("t3", "fill", MAPPER.createObjectNode().put("selector", "#t3").put("text", "$searchTerm"))));
            }
            return new LlmResponse("Turn 4", new TokenUsage(10, 10, 20), "mock", List.of(
                new ToolCall("d2", "complete_step", MAPPER.createObjectNode().put("summary", "Done"))));
        }, 10).execute(mtCtx);

        Assertions.assertEquals(List.of("storedPin", "4210", "table"), executedFillTexts);
    }
}
