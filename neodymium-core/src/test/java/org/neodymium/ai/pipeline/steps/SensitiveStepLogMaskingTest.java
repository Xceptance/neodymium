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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonObject;
import com.xceptance.neodymium.ai.console.InteractiveConsoleEngine;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.client.LlmRegistry;
import org.neodymium.ai.client.LlmRequest;
import org.neodymium.ai.client.LlmResponse;
import org.neodymium.ai.client.MockLlmProvider;
import org.neodymium.ai.client.SutAttachment;
import org.neodymium.ai.client.TokenUsage;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.event.ExecutionEventBus;
import org.neodymium.ai.event.InteractiveConsoleListener;
import org.neodymium.ai.event.structural.StepStartedEvent;
import org.neodymium.ai.executor.MockSutState;
import org.neodymium.ai.executor.MockTargetExecutor;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.model.UnresolvableVariableException;
import org.neodymium.ai.pipeline.ConclusiveFailureException;
import org.neodymium.ai.pipeline.DivergenceException;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.pipeline.ExpectedBugNotReproducedException;
import org.neodymium.ai.pipeline.HealingRequiredException;
import org.neodymium.ai.pipeline.PipelineException;
import org.neodymium.ai.pipeline.PipelineStep;
import org.neodymium.ai.pipeline.StepStats;
import org.neodymium.ai.pipeline.StepTimeoutExceededException;
import org.neodymium.ai.pipeline.StepTurnLimitExceededException;
import org.neodymium.ai.runner.StateMachineRunner;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.tool.AiTool;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolContext;
import org.neodymium.ai.tool.ToolDefinition;
import org.neodymium.ai.tool.ToolRegistry;
import org.neodymium.ai.tool.ToolResult;
import org.neodymium.ai.tool.guard.InterceptionVerdict;
import org.neodymium.ai.util.ScreenshotHasher;
import org.openqa.selenium.InvalidElementStateException;

/**
 * Regression tests verifying sensitive session variable values are never leaked in plaintext
 * across {@link ExecuteActionsStep}, {@link AgentToolLoopStep}, {@link StateMachineRunner},
 * and {@link VisualBaselineGateStep} logs, trace dumps, and exception messages (GitLab #166).
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
public final class SensitiveStepLogMaskingTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String SECRET = "IncorrectPassword999!";
    private static final String SENSITIVE_KEY = "invalidPassword";
    private static final String PUBLIC_KEY = "fieldName";
    private static final String PUBLIC_VALUE = "Password";
    private static final String STEP_TEMPLATE = "Type '${" + SENSITIVE_KEY + "}' into the ${" + PUBLIC_KEY + "} input field";

    private static final List<String> TARGET_LOGGERS = List.of(
        ExecuteActionsStep.class.getName(),
        AgentToolLoopStep.class.getName(),
        StateMachineRunner.class.getName(),
        VisualBaselineGateStep.class.getName()
    );

    private record CapturedLog(Level level, String loggerName, String message)
    {
    }

    private static final class InMemoryLogAppender extends AbstractAppender
    {
        private final List<CapturedLog> events = new ArrayList<>();

        private InMemoryLogAppender()
        {
            super("SensitiveStepLogMaskingTestAppender", null, null, false, null);
        }

        @Override
        public void append(final LogEvent event)
        {
            synchronized (this.events)
            {
                this.events.add(new CapturedLog(
                    event.getLevel(),
                    event.getLoggerName(),
                    event.getMessage() != null ? event.getMessage().getFormattedMessage() : ""
                ));
            }
        }

        private List<CapturedLog> snapshot()
        {
            synchronized (this.events)
            {
                return new ArrayList<>(this.events);
            }
        }

        private void clear()
        {
            synchronized (this.events)
            {
                this.events.clear();
            }
        }
    }

    private final Map<String, Level> priorExplicitLoggerLevels = new LinkedHashMap<>();
    private InMemoryLogAppender appender;

    @BeforeEach
    public void setUpLogCapture()
    {
        final LoggerContext loggerContext = (LoggerContext) LogManager.getContext(false);
        final Configuration config = loggerContext.getConfiguration();

        this.appender = new InMemoryLogAppender();
        this.appender.start();

        this.priorExplicitLoggerLevels.clear();
        for (final String loggerName : TARGET_LOGGERS)
        {
            final LoggerConfig existing = config.getLoggers().get(loggerName);
            if (existing != null)
            {
                this.priorExplicitLoggerLevels.put(loggerName, existing.getLevel());
            }
            Configurator.setLevel(loggerName, Level.TRACE);
            final LoggerConfig targetConfig = config.getLoggers().get(loggerName);
            if (targetConfig != null)
            {
                targetConfig.addAppender(this.appender, Level.ALL, null);
            }
        }
        loggerContext.updateLoggers();
    }

    @AfterEach
    public void tearDownLogCapture()
    {
        try
        {
            final LoggerContext loggerContext = (LoggerContext) LogManager.getContext(false);
            final Configuration config = loggerContext.getConfiguration();
            for (final String loggerName : TARGET_LOGGERS)
            {
                final LoggerConfig loggerConfig = config.getLoggers().get(loggerName);
                if (loggerConfig != null && this.appender != null)
                {
                    loggerConfig.removeAppender(this.appender.getName());
                }
                if (this.priorExplicitLoggerLevels.containsKey(loggerName))
                {
                    Configurator.setLevel(loggerName, this.priorExplicitLoggerLevels.get(loggerName));
                }
                else
                {
                    config.removeLogger(loggerName);
                }
            }
            if (this.appender != null)
            {
                this.appender.stop();
            }
            loggerContext.updateLoggers();
        }
        finally
        {
            System.clearProperty("neodymium.ai.step.maxTurns");
            AiConfiguration.resetInstance();
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    public void testLiveExecutionMasksSensitiveVariableAcrossStepDebugAgentInfoAndTraceLogs() throws Exception
    {
        final SessionData sessionData = createSessionData();
        final AtomicReference<String> executedFillText = new AtomicReference<>();
        final ToolRegistry toolRegistry = createFillAndCompleteRegistry(executedFillText);

        final MockLlmProvider mockLlm = new MockLlmProvider();
        mockLlm.addResponse(new LlmResponse(
            "{\"thought\":\"Filling password input field\",\"tool_call\":{\"name\":\"fill\",\"arguments\":{\"selector\":\"#password\",\"text\":\"[MASKED_VAR_" + SENSITIVE_KEY + "]\"}}}",
            new TokenUsage(10, 10, 20),
            "mock"
        ));
        mockLlm.addResponse(new LlmResponse(
            "{\"thought\":\"Completed step\",\"tool_call\":{\"name\":\"complete_step\",\"arguments\":{\"summary\":\"Typed password\"}}}",
            new TokenUsage(10, 10, 20),
            "mock"
        ));

        final LlmRegistry llmRegistry = new LlmRegistry();
        llmRegistry.setDefaultProvider(mockLlm);
        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new MockSutState("<input id=\"password\" type=\"password\"/>", "init-hash"));
        executor.enqueueState(new MockSutState("<input id=\"password\" type=\"password\"/>", "post-hash"));

        final AiSession session = AiSession.mock(ExecutionMode.LLM_ONLY, sessionData, llmRegistry, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);
        context.getTransientData().put("KEY_TOOL_REGISTRY", toolRegistry);

        final PlaybookStep step = new PlaybookStep(STEP_TEMPLATE);
        context.getTransientData().put("playbook.steps", List.of(step));
        context.getTransientData().put("playbook.flatSteps", List.of(step));

        final PipelineStep mapped = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session, context);
        drainSteps(mapped, context);

        assertEquals(SECRET, executedFillText.get(),
            "fill tool must still execute with the resolved sensitive secret");
        assertEquals(1, step.getToolCalls().size());
        assertEquals("${" + SENSITIVE_KEY + "}", step.getToolCalls().get(0).arguments().path("text").asText(),
            "Recorded ToolCall must retain placeholder");

        final LlmRequest wireRequest = mockLlm.getLastRequest();
        assertNotNull(wireRequest);
        assertFalse(wireRequest.userMessage().contains(SECRET),
            "Outbound wire LlmRequest must not contain plaintext secret");

        final String currentInstruction = (String) context.getTransientData().get(ExecutionContext.KEY_CURRENT_INSTRUCTION);
        assertNotNull(currentInstruction);
        assertFalse(currentInstruction.contains(SECRET),
            "KEY_CURRENT_INSTRUCTION must not contain eager plaintext secret");
        assertTrue(currentInstruction.contains("${" + SENSITIVE_KEY + "}"),
            "KEY_CURRENT_INSTRUCTION should keep sensitive variable placeholder");
        assertTrue(currentInstruction.contains(PUBLIC_VALUE + " input field"),
            "Non-sensitive variable should remain resolved in KEY_CURRENT_INSTRUCTION");

        final List<CapturedLog> logs = this.appender.snapshot();
        assertLogFired(logs, Level.DEBUG, ExecuteActionsStep.class.getName(), "Instruction:");
        assertLogFired(logs, Level.INFO, AgentToolLoopStep.class.getName(), "Starting Agent Tool Loop for instruction:");
        assertLogFired(logs, Level.INFO, AgentToolLoopStep.class.getName(), "Agent Turn #1");
        assertLogFired(logs, Level.TRACE, AgentToolLoopStep.class.getName(), "Conversation context for Turn #1:");
        assertTrue(logs.stream().anyMatch(entry -> entry.message().contains(PUBLIC_VALUE + " input field")),
            "Non-sensitive variable value should remain visible in logs");
        assertNoSecretInLogs(logs);
    }

    @Test
    public void testExecuteActionsStepSkipLogsAndFailureExceptionsMaskSensitiveVariable() throws Exception
    {
        // A1. Interactive pause SKIP on recorded top-level step (INFO)
        runInteractiveSkipInExecuteActions(false);
        assertLogFired(this.appender.snapshot(), Level.INFO, ExecuteActionsStep.class.getName(), "Skipping step execution per user request");
        assertNoSecretInLogs(this.appender.snapshot());
        this.appender.clear();

        // A2. Interactive pause SKIP on recorded sub-step (WARN, includes parent instruction)
        runInteractiveSkipInExecuteActions(true);
        assertLogFired(this.appender.snapshot(), Level.WARN, ExecuteActionsStep.class.getName(), "Skipping sub-step execution per user request");
        assertNoSecretInLogs(this.appender.snapshot());
        this.appender.clear();

        // B1. PlaybookStepStatus.SKIPPED via StepStartedEvent listener on top-level step (INFO)
        runStatusSkippedInExecuteActions(false);
        assertLogFired(this.appender.snapshot(), Level.INFO, ExecuteActionsStep.class.getName(), "Skipping step execution per user request");
        assertNoSecretInLogs(this.appender.snapshot());
        this.appender.clear();

        // B2. PlaybookStepStatus.SKIPPED via StepStartedEvent listener on sub-step (WARN)
        runStatusSkippedInExecuteActions(true);
        assertLogFired(this.appender.snapshot(), Level.WARN, ExecuteActionsStep.class.getName(), "Skipping sub-step execution per user request");
        assertNoSecretInLogs(this.appender.snapshot());
        this.appender.clear();

        // C. REPLAY_STRICT missing recording throws ConclusiveFailureException without secret
        final SessionData strictData = createSessionData();
        final MockTargetExecutor strictExecutor = new MockTargetExecutor();
        final AiSession strictSession = AiSession.mock(ExecutionMode.REPLAY_STRICT, strictData, new LlmRegistry(), new ExecutionEventBus(), strictExecutor);
        final ExecutionContext strictContext = strictSession.getExecutionContext();
        strictContext.getTransientData().put(ExecutionContext.KEY_SESSION, strictSession);
        strictContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, strictExecutor);
        strictContext.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PlaybookStep strictStep = new PlaybookStep(STEP_TEMPLATE);
        final PipelineStep strictMapped = ExecuteActionsStep.mapPlaybookStepToPipelineStep(strictStep, strictSession, strictContext);
        final ConclusiveFailureException strictEx = assertThrows(ConclusiveFailureException.class, () -> drainSteps(strictMapped, strictContext));
        assertFalse(strictEx.getMessage().contains(SECRET),
            "REPLAY_STRICT missing recording exception must not leak plaintext secret");
        assertNoSecretInLogs(this.appender.snapshot());
        this.appender.clear();

        // D. (bug) unexpected success logs ERROR and throws ExpectedBugNotReproducedException without secret
        final SessionData bugData = createSessionData();
        final MockTargetExecutor bugExecutor = new MockTargetExecutor();
        final AiSession bugSession = AiSession.mock(ExecutionMode.REPLAY_STRICT, bugData, new LlmRegistry(), new ExecutionEventBus(), bugExecutor);
        final ExecutionContext bugContext = bugSession.getExecutionContext();
        bugContext.getTransientData().put(ExecutionContext.KEY_SESSION, bugSession);
        bugContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, bugExecutor);
        bugContext.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PlaybookStep bugStep = new PlaybookStep(STEP_TEMPLATE);
        bugStep.setRecordedStatus(PlaybookStepStatus.SUCCESS);
        bugStep.setBug(true);
        final PipelineStep bugMapped = ExecuteActionsStep.mapPlaybookStepToPipelineStep(bugStep, bugSession, bugContext);
        final ExpectedBugNotReproducedException bugEx = assertThrows(ExpectedBugNotReproducedException.class, () -> drainSteps(bugMapped, bugContext));
        assertFalse(bugEx.getMessage().contains(SECRET),
            "ExpectedBugNotReproducedException message must not leak plaintext secret");
        assertLogFired(this.appender.snapshot(), Level.ERROR, ExecuteActionsStep.class.getName(), "Expected bug but step succeeded");
        assertNoSecretInLogs(this.appender.snapshot());
    }

    @Test
    public void testAgentToolLoopInteractiveSkipLogsMaskSensitiveVariable() throws Exception
    {
        // Top-level step interactive SKIP inside AgentToolLoopStep (INFO)
        runInteractiveSkipInAgentLoop(false);
        assertLogFired(this.appender.snapshot(), Level.INFO, AgentToolLoopStep.class.getName(), "Skipping step execution per user request");
        assertNoSecretInLogs(this.appender.snapshot());
        this.appender.clear();

        // Sub-step with parent interactive SKIP inside AgentToolLoopStep (WARN)
        runInteractiveSkipInAgentLoop(true);
        assertLogFired(this.appender.snapshot(), Level.WARN, AgentToolLoopStep.class.getName(), "Skipping sub-step execution per user request");
        assertNoSecretInLogs(this.appender.snapshot());
    }

    @Test
    public void testTurnLimitAndTimeoutExceptionsMaskSensitiveVariable()
    {
        // 1. StepTurnLimitExceededException with maxTurns = 1
        System.setProperty("neodymium.ai.step.maxTurns", "1");
        AiConfiguration.resetInstance();

        final SessionData turnData = createSessionData();
        final ToolRegistry turnToolRegistry = createActionToolRegistry("loop_action", 0L);
        final MockLlmProvider turnLlm = new MockLlmProvider();
        turnLlm.addResponse(new LlmResponse(
            "Turn 1",
            new TokenUsage(10, 10, 20),
            "mock",
            List.of(new ToolCall("c-1", "loop_action", MAPPER.createObjectNode()))
        ));

        final LlmRegistry turnLlmRegistry = new LlmRegistry();
        turnLlmRegistry.setDefaultProvider(turnLlm);
        final MockTargetExecutor turnExecutor = new MockTargetExecutor();
        turnExecutor.enqueueState(new MockSutState("<input id=\"password\"/>", "turn-hash"));

        final AiSession turnSession = AiSession.mock(ExecutionMode.LLM_ONLY, turnData, turnLlmRegistry, new ExecutionEventBus(), turnExecutor);
        final ExecutionContext turnContext = turnSession.getExecutionContext();
        turnContext.getTransientData().put(ExecutionContext.KEY_SESSION, turnSession);
        turnContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, turnExecutor);
        turnContext.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);
        turnContext.getTransientData().put("KEY_TOOL_REGISTRY", turnToolRegistry);

        final PlaybookStep turnStep = new PlaybookStep(STEP_TEMPLATE);
        final PipelineStep turnMapped = ExecuteActionsStep.mapPlaybookStepToPipelineStep(turnStep, turnSession, turnContext);
        final StepTurnLimitExceededException turnEx = assertThrows(StepTurnLimitExceededException.class, () -> drainSteps(turnMapped, turnContext));
        assertFalse(turnEx.getMessage().contains(SECRET),
            "StepTurnLimitExceededException.getMessage() must not leak plaintext secret");
        assertFalse(turnEx.getInstruction().contains(SECRET),
            "StepTurnLimitExceededException.getInstruction() must not leak plaintext secret");
        assertNoSecretInLogs(this.appender.snapshot());
        this.appender.clear();

        // 2. StepTimeoutExceededException with step.setTimeoutMs(1000L)
        System.clearProperty("neodymium.ai.step.maxTurns");
        AiConfiguration.resetInstance();

        final SessionData timeoutData = createSessionData();
        final ToolRegistry timeoutRegistry = createActionToolRegistry("slow_action", 1150L);
        final MockLlmProvider timeoutLlm = new MockLlmProvider();
        timeoutLlm.addResponse(new LlmResponse(
            "Turn 1 slow",
            new TokenUsage(10, 10, 20),
            "mock",
            List.of(new ToolCall("c-1", "slow_action", MAPPER.createObjectNode()))
        ));

        final LlmRegistry timeoutLlmRegistry = new LlmRegistry();
        timeoutLlmRegistry.setDefaultProvider(timeoutLlm);
        final MockTargetExecutor timeoutExecutor = new MockTargetExecutor();
        timeoutExecutor.enqueueState(new MockSutState("<input id=\"password\"/>", "timeout-hash"));

        final AiSession timeoutSession = AiSession.mock(ExecutionMode.LLM_ONLY, timeoutData, timeoutLlmRegistry, new ExecutionEventBus(), timeoutExecutor);
        final ExecutionContext timeoutContext = timeoutSession.getExecutionContext();
        timeoutContext.getTransientData().put(ExecutionContext.KEY_SESSION, timeoutSession);
        timeoutContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, timeoutExecutor);
        timeoutContext.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);
        timeoutContext.getTransientData().put("KEY_TOOL_REGISTRY", timeoutRegistry);

        final PlaybookStep timeoutStep = new PlaybookStep(STEP_TEMPLATE);
        timeoutStep.setTimeoutMs(1000L);
        final PipelineStep timeoutMapped = ExecuteActionsStep.mapPlaybookStepToPipelineStep(timeoutStep, timeoutSession, timeoutContext);
        final StepTimeoutExceededException timeoutEx = assertThrows(StepTimeoutExceededException.class, () -> drainSteps(timeoutMapped, timeoutContext));
        assertFalse(timeoutEx.getMessage().contains(SECRET),
            "StepTimeoutExceededException.getMessage() must not leak plaintext secret");
        assertFalse(timeoutEx.getInstruction().contains(SECRET),
            "StepTimeoutExceededException.getInstruction() must not leak plaintext secret");
        assertNoSecretInLogs(this.appender.snapshot());
    }

    @Test
    public void testDirectAgentLoopAndDomEchoInTraceLogMaskSensitiveVariable() throws Exception
    {
        // 1. Direct AgentToolLoopStep invocation with raw secret in KEY_CURRENT_INSTRUCTION and LLM thought
        final SessionData directData = createSessionData();
        final ToolRegistry directRegistry = createFillAndCompleteRegistry(new AtomicReference<>());
        final ExecutionContext directContext = new ExecutionContext(directData);
        directContext.getTransientData().put(
            ExecutionContext.KEY_CURRENT_INSTRUCTION,
            "Type '" + SECRET + "' into the " + PUBLIC_VALUE + " input field"
        );

        final AgentLoopLlmCaller directCaller = (req, ctx) -> new LlmResponse(
            "{\"thought\":\"Echoing secret " + SECRET + " while completing\",\"tool_call\":{\"name\":\"complete_step\",\"arguments\":{\"summary\":\"Done\"}}}",
            new TokenUsage(10, 10, 20),
            "mock"
        );
        final AgentToolLoopStep directLoop = new AgentToolLoopStep(
            directRegistry,
            (call, toolCtx) -> InterceptionVerdict.allow("ok"),
            directCaller,
            30
        );
        directLoop.execute(directContext);

        final List<CapturedLog> directLogs = this.appender.snapshot();
        assertLogFired(directLogs, Level.INFO, AgentToolLoopStep.class.getName(), "Starting Agent Tool Loop for instruction:");
        assertLogFired(directLogs, Level.INFO, AgentToolLoopStep.class.getName(), "Agent Turn #1");
        assertLogFired(directLogs, Level.INFO, AgentToolLoopStep.class.getName(), "Thought:");
        assertLogFired(directLogs, Level.TRACE, AgentToolLoopStep.class.getName(), "Conversation context for Turn #1:");
        assertNoSecretInLogs(directLogs);
        this.appender.clear();

        // 2. DOM snapshot echoing raw secret must be masked in TRACE conversation dump
        final SessionData domData = createSessionData();
        final ToolRegistry domRegistry = createFillAndCompleteRegistry(new AtomicReference<>());
        final MockLlmProvider domLlm = new MockLlmProvider();
        domLlm.addResponse(new LlmResponse(
            "{\"thought\":\"Done\",\"tool_call\":{\"name\":\"complete_step\",\"arguments\":{\"summary\":\"Done\"}}}",
            new TokenUsage(10, 10, 20),
            "mock"
        ));
        final LlmRegistry domLlmRegistry = new LlmRegistry();
        domLlmRegistry.setDefaultProvider(domLlm);
        final MockTargetExecutor domExecutor = new MockTargetExecutor();
        domExecutor.enqueueState(new MockSutState("<input id=\"password\" value=\"" + SECRET + "\"/>", "dom-echo-hash"));

        final AiSession domSession = AiSession.mock(ExecutionMode.LLM_ONLY, domData, domLlmRegistry, new ExecutionEventBus(), domExecutor);
        final ExecutionContext domContext = domSession.getExecutionContext();
        domContext.getTransientData().put(ExecutionContext.KEY_SESSION, domSession);
        domContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, domExecutor);
        domContext.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);
        domContext.getTransientData().put("KEY_TOOL_REGISTRY", domRegistry);

        final PlaybookStep domStep = new PlaybookStep(STEP_TEMPLATE);
        final PipelineStep domMapped = ExecuteActionsStep.mapPlaybookStepToPipelineStep(domStep, domSession, domContext);
        drainSteps(domMapped, domContext);

        final List<CapturedLog> domLogs = this.appender.snapshot();
        assertLogFired(domLogs, Level.TRACE, AgentToolLoopStep.class.getName(), "Conversation context for Turn #1:");
        assertNoSecretInLogs(domLogs);
    }

    @Test
    public void testLeafStepStillThrowsUnresolvableVariableExceptionWhenSensitiveVariablePresent()
    {
        final SessionData sessionData = createSessionData();
        final MockTargetExecutor executor = new MockTargetExecutor();
        final AiSession session = AiSession.mock(ExecutionMode.REPLAY_STRICT, sessionData, new LlmRegistry(), new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PlaybookStep step = new PlaybookStep("Type '${" + SENSITIVE_KEY + "}' and '${missingVar}'");
        final PipelineStep mapped = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session, context);

        final UnresolvableVariableException ex = assertThrows(UnresolvableVariableException.class, () -> drainSteps(mapped, context));
        assertEquals("missingVar", ex.getVariableName());
        assertFalse(ex.getMessage().contains(SECRET));
        assertNoSecretInLogs(this.appender.snapshot());
    }

    @Test
    public void testStateMachineRunnerStepStatsBugAndOptionalLogsMaskSensitiveVariable() throws Exception
    {
        // 1. Successful step via StateMachineRunner -> StepStats DEBUG summary (logStats)
        final SessionData okData = createSessionData();
        final ToolRegistry okRegistry = createFillAndCompleteRegistry(new AtomicReference<>());
        final MockLlmProvider okLlm = new MockLlmProvider();
        okLlm.addResponse(new LlmResponse(
            "{\"thought\":\"Completing\",\"tool_call\":{\"name\":\"complete_step\",\"arguments\":{\"summary\":\"Done\"}}}",
            new TokenUsage(10, 10, 20),
            "mock"
        ));
        final LlmRegistry okLlmRegistry = new LlmRegistry();
        okLlmRegistry.setDefaultProvider(okLlm);
        final MockTargetExecutor okExecutor = new MockTargetExecutor();
        okExecutor.enqueueState(new MockSutState("<input id=\"password\"/>", "stats-hash"));
        okExecutor.enqueueState(new MockSutState("<input id=\"password\"/>", "stats-post-hash"));

        final AiSession okSession = AiSession.mock(ExecutionMode.LLM_ONLY, okData, okLlmRegistry, new ExecutionEventBus(), okExecutor);
        final ExecutionContext okContext = okSession.getExecutionContext();
        okContext.getTransientData().put("KEY_TOOL_REGISTRY", okRegistry);

        final PlaybookStep okStep = new PlaybookStep(STEP_TEMPLATE);
        okContext.pushStep(ExecuteActionsStep.mapPlaybookStepToPipelineStep(okStep, okSession, okContext));
        new StateMachineRunner(okSession).run();

        assertLogFired(this.appender.snapshot(), Level.DEBUG, StateMachineRunner.class.getName(), "Step 1:");
        assertNoSecretInLogs(this.appender.snapshot());
        this.appender.clear();

        // 2. (optional) failing step via StateMachineRunner -> WARN Optional step execution FAILED
        final SessionData optData = createSessionData();
        final MockTargetExecutor optExecutor = new MockTargetExecutor();
        final LlmRegistry optLlmRegistry = new LlmRegistry();
        optLlmRegistry.setDefaultProvider(new MockLlmProvider());
        final AiSession optSession = AiSession.mock(ExecutionMode.REPLAY_STRICT, optData, optLlmRegistry, new ExecutionEventBus(), optExecutor);
        final ExecutionContext optContext = optSession.getExecutionContext();
        optContext.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PlaybookStep optStep = new PlaybookStep(STEP_TEMPLATE);
        optStep.setOptional(true);
        optContext.pushStep(ExecuteActionsStep.mapPlaybookStepToPipelineStep(optStep, optSession, optContext));
        new StateMachineRunner(optSession).run();

        assertLogFired(this.appender.snapshot(), Level.WARN, StateMachineRunner.class.getName(), "Optional step execution FAILED");
        assertNoSecretInLogs(this.appender.snapshot());
        this.appender.clear();

        // 3. (bug) failing step via StateMachineRunner -> INFO Expected bug hit
        final SessionData bugData = createSessionData();
        final MockTargetExecutor bugExecutor = new MockTargetExecutor();
        final LlmRegistry bugLlmRegistry = new LlmRegistry();
        bugLlmRegistry.setDefaultProvider(new MockLlmProvider());
        final AiSession bugSession = AiSession.mock(ExecutionMode.REPLAY_STRICT, bugData, bugLlmRegistry, new ExecutionEventBus(), bugExecutor);
        final ExecutionContext bugContext = bugSession.getExecutionContext();
        bugContext.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PlaybookStep bugStep = new PlaybookStep(STEP_TEMPLATE);
        bugStep.setBug(true);
        bugContext.pushStep(ExecuteActionsStep.mapPlaybookStepToPipelineStep(bugStep, bugSession, bugContext));
        new StateMachineRunner(bugSession).run();

        assertLogFired(this.appender.snapshot(), Level.INFO, StateMachineRunner.class.getName(), "Expected bug hit");
        assertNoSecretInLogs(this.appender.snapshot());
    }

    @Test
    public void testStateMachineRunnerFailureSummaryBoxAndFailureReasonMaskSensitiveVariable()
    {
        final SessionData failData = createSessionData();
        final MockTargetExecutor failExecutor = new MockTargetExecutor();
        final LlmRegistry failLlmRegistry = new LlmRegistry();
        failLlmRegistry.setDefaultProvider(new MockLlmProvider());
        final AiSession failSession = AiSession.mock(ExecutionMode.REPLAY_STRICT, failData, failLlmRegistry, new ExecutionEventBus(), failExecutor);
        final ExecutionContext failContext = failSession.getExecutionContext();

        final PlaybookStep failStep = new PlaybookStep(STEP_TEMPLATE);
        final PipelineStep failingStep = c ->
        {
            c.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, failStep);
            @SuppressWarnings("unchecked")
            final List<StepStats> statsList =
                (List<StepStats>) c.getTransientData()
                    .computeIfAbsent("execution.stepStatsList", k -> new ArrayList<>());
            statsList.add(new StepStats(
                "Type '[MASKED_VAR_" + SENSITIVE_KEY + "]' into the " + PUBLIC_VALUE + " input field",
                System.currentTimeMillis()
            ));
            throw new ConclusiveFailureException(
                "Outer failure wrapper",
                new IllegalStateException("Element value '" + SECRET + "' did not match expected")
            );
        };
        failContext.pushStep(failingStep);

        assertThrows(ConclusiveFailureException.class, () -> new StateMachineRunner(failSession).run());

        assertNotNull(failStep.getFailureReason());
        assertFalse(failStep.getFailureReason().contains(SECRET),
            "PlaybookStep.getFailureReason() must not contain plaintext secret");
        assertLogFired(this.appender.snapshot(), Level.ERROR, StateMachineRunner.class.getName(), "Step Execution Failed:");
        assertLogFired(this.appender.snapshot(), Level.DEBUG, StateMachineRunner.class.getName(), "Failure Reason:");
        assertNoSecretInLogs(this.appender.snapshot());
    }

    @Test
    public void testVisualBaselineGateStepMasksSensitiveInstructionAcrossLogsAndExceptions() throws Exception
    {
        final String whitePng = encodeSolidColorPng(Color.WHITE);
        final String blackPng = encodeSolidColorPng(Color.BLACK);
        final String whiteHash = ScreenshotHasher.computeSsimMatrix(whitePng);
        final String rawSecretInstruction = "Verify login with '" + SECRET + "' (visual)";

        // 1. Pure verification match in REPLAY_STRICT -> DEBUG + INFO bypass log
        final SessionData matchData = createSessionData();
        final MockTargetExecutor matchExecutor = new MockTargetExecutor();
        final MockSutState whiteState = new MockSutState("<html></html>", List.of(new SutAttachment("image/png", "ok.png", whitePng)), "h1");
        matchExecutor.enqueueState(whiteState);
        matchExecutor.enqueueState(whiteState);
        final AiSession matchSession = AiSession.mock(ExecutionMode.REPLAY_STRICT, matchData, new LlmRegistry(), new ExecutionEventBus(), matchExecutor);
        final ExecutionContext matchCtx = matchSession.getExecutionContext();
        matchCtx.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        matchCtx.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, matchExecutor);
        matchCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, rawSecretInstruction);

        final PlaybookStep matchStep = new PlaybookStep(STEP_TEMPLATE + " (visual)");
        matchStep.setScreenshotHash(whiteHash);
        assertTrue(new VisualBaselineGateStep(matchStep, matchSession).executeGate(matchCtx));
        assertLogFired(this.appender.snapshot(), Level.DEBUG, VisualBaselineGateStep.class.getName(), "[Visual SSIM Check]");
        assertLogFired(this.appender.snapshot(), Level.INFO, VisualBaselineGateStep.class.getName(), "Bypassing LLM call/actions");
        assertNoSecretInLogs(this.appender.snapshot());
        this.appender.clear();

        // 2. Pure verification mismatch in REPLAY_STRICT -> WARN + DivergenceException
        final SessionData divData = createSessionData();
        final MockTargetExecutor divExecutor = new MockTargetExecutor();
        final MockSutState blackState = new MockSutState("<html></html>", List.of(new SutAttachment("image/png", "bad.png", blackPng)), "h2");
        for (int i = 0; i < 6; i++)
        {
            divExecutor.enqueueState(blackState);
        }
        final AiSession divSession = AiSession.mock(ExecutionMode.REPLAY_STRICT, divData, new LlmRegistry(), new ExecutionEventBus(), divExecutor);
        final ExecutionContext divCtx = divSession.getExecutionContext();
        divCtx.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        divCtx.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, divExecutor);
        divCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, rawSecretInstruction);

        final PlaybookStep divStep = new PlaybookStep(STEP_TEMPLATE + " (visual)");
        divStep.setScreenshotHash(whiteHash);
        final DivergenceException divEx = assertThrows(DivergenceException.class,
            () -> new VisualBaselineGateStep(divStep, divSession).executeGate(divCtx));
        assertFalse(divEx.getMessage().contains(SECRET), "DivergenceException must not leak plaintext secret");
        assertLogFired(this.appender.snapshot(), Level.WARN, VisualBaselineGateStep.class.getName(), "SSIM score below threshold");
        assertNoSecretInLogs(this.appender.snapshot());
        this.appender.clear();

        // 3. Pure verification mismatch in REPLAY_WITH_HEALING -> WARN + HealingRequiredException
        final SessionData healData = createSessionData();
        final MockTargetExecutor healExecutor = new MockTargetExecutor();
        for (int i = 0; i < 6; i++)
        {
            healExecutor.enqueueState(blackState);
        }
        final AiSession healSession = AiSession.mock(ExecutionMode.REPLAY_WITH_HEALING, healData, new LlmRegistry(), new ExecutionEventBus(), healExecutor);
        final ExecutionContext healCtx = healSession.getExecutionContext();
        healCtx.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_WITH_HEALING);
        healCtx.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, healExecutor);
        healCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, rawSecretInstruction);

        final PlaybookStep healStep = new PlaybookStep(STEP_TEMPLATE + " (visual)");
        healStep.setScreenshotHash(whiteHash);
        final HealingRequiredException healEx = assertThrows(HealingRequiredException.class,
            () -> new VisualBaselineGateStep(healStep, healSession).executeGate(healCtx));
        assertFalse(healEx.getMessage().contains(SECRET), "HealingRequiredException must not leak plaintext secret");
        assertLogFired(this.appender.snapshot(), Level.WARN, VisualBaselineGateStep.class.getName(), "SSIM score below threshold");
        assertNoSecretInLogs(this.appender.snapshot());
        this.appender.clear();

        // 4. executePostActionCheck: missing SSIM matrix WARN, match INFO, and mismatch DivergenceException
        final PlaybookStep postStep = new PlaybookStep("Fill '" + SECRET + "' (visual)");
        postStep.setScreenshotHash(whiteHash);
        postStep.getActions().add(new Action("TYPE", "#password", "${" + SENSITIVE_KEY + "}"));

        final SessionData postData = createSessionData();
        final MockTargetExecutor postExecutor = new MockTargetExecutor();
        final AiSession postSession = AiSession.mock(ExecutionMode.REPLAY_STRICT, postData, new LlmRegistry(), new ExecutionEventBus(), postExecutor);
        final ExecutionContext postCtx = postSession.getExecutionContext();
        postCtx.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        postCtx.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, postExecutor);
        postCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, rawSecretInstruction);

        // 4a. No image attachment -> Failed to extract SSIM matrix WARN
        postCtx.getTransientData().put(ExecutionContext.KEY_POST_ACTION_STATE, new MockSutState("<html></html>", "no-img"));
        new VisualBaselineGateStep(postStep, postSession).executePostActionCheck(postCtx);
        assertLogFired(this.appender.snapshot(), Level.WARN, VisualBaselineGateStep.class.getName(), "Failed to extract SSIM matrix");
        assertNoSecretInLogs(this.appender.snapshot());
        this.appender.clear();

        // 4b. Matching post-action screenshot -> DEBUG + INFO
        postCtx.getTransientData().put(ExecutionContext.KEY_POST_ACTION_STATE, whiteState);
        new VisualBaselineGateStep(postStep, postSession).executePostActionCheck(postCtx);
        assertLogFired(this.appender.snapshot(), Level.DEBUG, VisualBaselineGateStep.class.getName(), "[Post-Action Visual SSIM Check]");
        assertLogFired(this.appender.snapshot(), Level.INFO, VisualBaselineGateStep.class.getName(), "Post-action visual SSIM match");
        assertNoSecretInLogs(this.appender.snapshot());
        this.appender.clear();

        // 4c. Mismatching post-action screenshot -> WARN + DivergenceException
        postCtx.getTransientData().put(ExecutionContext.KEY_POST_ACTION_STATE, blackState);
        final DivergenceException postDivEx = assertThrows(DivergenceException.class,
            () -> new VisualBaselineGateStep(postStep, postSession).executePostActionCheck(postCtx));
        assertFalse(postDivEx.getMessage().contains(SECRET), "Post-action DivergenceException must not leak plaintext secret");
        assertLogFired(this.appender.snapshot(), Level.WARN, VisualBaselineGateStep.class.getName(), "SSIM score below threshold");
        assertNoSecretInLogs(this.appender.snapshot());
    }

    @Test
    public void testAgentToolLoopToolExecutionErrorsAndCompleteSummaryMaskSensitiveVariable() throws Exception
    {
        // 1. assert_text throwing base AssertionError with plaintext secret -> Stop Criterion 2 masked in log & exception
        final SessionData assertData = createSessionData();
        final ToolRegistry assertRegistry = new ToolRegistry();
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        assertRegistry.register(new AiTool()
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
                throw new AssertionError("Expected text 'foo' but element had '" + SECRET + "'");
            }
        });

        final ExecutionContext assertContext = new ExecutionContext(assertData);
        assertContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, STEP_TEMPLATE);
        final AgentLoopLlmCaller assertCaller = (req, ctx) -> new LlmResponse(
            "{\"thought\":\"Asserting text\",\"tool_call\":{\"name\":\"assert_text\",\"arguments\":{\"selector\":\"#password\",\"text\":\"foo\"}}}",
            new TokenUsage(10, 10, 20),
            "mock"
        );
        final AgentToolLoopStep assertLoop = new AgentToolLoopStep(
            assertRegistry,
            (call, toolCtx) -> InterceptionVerdict.allow("ok"),
            assertCaller,
            30
        );

        final AssertionError thrownAssert = assertThrows(AssertionError.class, () -> assertLoop.execute(assertContext));
        assertFalse(thrownAssert.getMessage().contains(SECRET),
            "Sanitized base AssertionError must not leak plaintext secret");
        assertLogFired(this.appender.snapshot(), Level.ERROR, AgentToolLoopStep.class.getName(), "Stop Criterion 2 triggered");
        assertNoSecretInLogs(this.appender.snapshot());
        this.appender.clear();

        // 2. Mutating tool throwing InvalidElementStateException with plaintext secret, recovering on retry, followed by complete_step summary echoing secret
        final SessionData editData = createSessionData();
        final ToolRegistry editRegistry = new ToolRegistry();
        final AtomicReference<Integer> fillAttempts = new AtomicReference<>(0);
        editRegistry.register(new AiTool()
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
                if (fillAttempts.getAndSet(fillAttempts.get() + 1) == 0)
                {
                    throw new InvalidElementStateException("Cannot edit field holding '" + SECRET + "'");
                }
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });
        editRegistry.register(new AiTool()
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

        final ExecutionContext editContext = new ExecutionContext(editData);
        editContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, STEP_TEMPLATE);
        final AtomicReference<Integer> turnRef = new AtomicReference<>(0);
        final AgentLoopLlmCaller editCaller = (req, ctx) ->
        {
            final int t = turnRef.getAndSet(turnRef.get() + 1);
            if (t == 0)
            {
                return new LlmResponse(
                    "{\"thought\":\"Filling field\",\"tool_call\":{\"name\":\"fill\",\"arguments\":{\"selector\":\"#password\",\"text\":\"${" + SENSITIVE_KEY + "}\"}}}",
                    new TokenUsage(10, 10, 20),
                    "mock"
                );
            }
            if (t == 1)
            {
                return new LlmResponse(
                    "{\"thought\":\"Retrying active field\",\"tool_call\":{\"name\":\"fill\",\"arguments\":{\"selector\":\"#password-input\",\"text\":\"${" + SENSITIVE_KEY + "}\"}}}",
                    new TokenUsage(10, 10, 20),
                    "mock"
                );
            }
            return new LlmResponse(
                "{\"thought\":\"Finishing\",\"tool_call\":{\"name\":\"complete_step\",\"arguments\":{\"summary\":\"Filled value '" + SECRET + "' successfully\"}}}",
                new TokenUsage(10, 10, 20),
                "mock"
            );
        };
        final AgentToolLoopStep editLoop = new AgentToolLoopStep(
            editRegistry,
            (call, toolCtx) -> InterceptionVerdict.allow("ok"),
            editCaller,
            30
        );
        editLoop.execute(editContext);

        assertLogFired(this.appender.snapshot(), Level.WARN, AgentToolLoopStep.class.getName(), "Tool syntax error in 'fill'");
        assertLogFired(this.appender.snapshot(), Level.INFO, AgentToolLoopStep.class.getName(), "Goal Accomplished:");
        assertNoSecretInLogs(this.appender.snapshot());
    }

    private static SessionData createSessionData()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic(SENSITIVE_KEY, SECRET, true);
        sessionData.putDynamic(PUBLIC_KEY, PUBLIC_VALUE, false);
        return sessionData;
    }

    private static ToolRegistry createFillAndCompleteRegistry(final AtomicReference<String> executedFillText)
    {
        final ToolRegistry registry = new ToolRegistry();
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        registry.register(new AiTool()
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
                final String text = call.arguments().path("text").asText("");
                executedFillText.set(text);
                final ObjectNode res = MAPPER.createObjectNode();
                res.put("status", "SUCCESS");
                res.put("message", "fill on '#password' with value \"" + text + "\"");
                return ToolResult.success(call.callId(), res.toString());
            }
        });

        registry.register(new AiTool()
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
        return registry;
    }

    private static ToolRegistry createActionToolRegistry(final String toolName, final long sleepMs)
    {
        final ToolRegistry registry = new ToolRegistry();
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition(toolName, "Test action tool", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx) throws Exception
            {
                if (sleepMs > 0L)
                {
                    Thread.sleep(sleepMs);
                }
                return ToolResult.success(call.callId(), "{\"status\":\"SUCCESS\"}");
            }
        });
        return registry;
    }

    private static void runInteractiveSkipInExecuteActions(final boolean asSubStep) throws PipelineException
    {
        final SessionData sessionData = createSessionData();
        final MockTargetExecutor executor = new MockTargetExecutor();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("exec-skip-" + asSubStep);
        final AiSession session = AiSession.mock(ExecutionMode.REPLAY_STRICT, sessionData, new LlmRegistry(), eventBus, executor);
        final InteractiveConsoleListener listener = new InteractiveConsoleListener(engine, session, true);
        eventBus.registerListener(listener);

        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PlaybookStep step = new PlaybookStep(STEP_TEMPLATE);
        step.setStatus(PlaybookStepStatus.SUCCESS);
        if (asSubStep)
        {
            final PlaybookStep parent = new PlaybookStep("Parent include with ${" + SENSITIVE_KEY + "}");
            parent.getSubSteps().add(step);
            step.setParent(parent);
            context.getTransientData().put("playbook.steps", List.of(parent));
            context.getTransientData().put("playbook.flatSteps", List.of(step));
        }
        else
        {
            context.getTransientData().put("playbook.steps", List.of(step));
            context.getTransientData().put("playbook.flatSteps", List.of(step));
        }

        final AtomicReference<AssertionError> timeoutError = new AtomicReference<>();
        final Thread skipThread = startSkipSubmitter(engine, Thread.currentThread(), timeoutError);
        final PipelineStep mapped = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session, context);
        try
        {
            drainSteps(mapped, context);
        }
        finally
        {
            skipThread.interrupt();
            joinThreadQuietly(skipThread);
        }
        assertNull(timeoutError.get());
    }

    private static void runStatusSkippedInExecuteActions(final boolean asSubStep) throws PipelineException
    {
        final SessionData sessionData = createSessionData();
        final MockTargetExecutor executor = new MockTargetExecutor();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        eventBus.registerListener(event ->
        {
            if (event instanceof final StepStartedEvent started && started.getStep() != null)
            {
                started.getStep().setStatus(PlaybookStepStatus.SKIPPED);
            }
        });

        final AiSession session = AiSession.mock(ExecutionMode.REPLAY_STRICT, sessionData, new LlmRegistry(), eventBus, executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PlaybookStep step = new PlaybookStep(STEP_TEMPLATE);
        if (asSubStep)
        {
            final PlaybookStep parent = new PlaybookStep("Parent include with ${" + SENSITIVE_KEY + "}");
            parent.getSubSteps().add(step);
            step.setParent(parent);
            context.getTransientData().put("playbook.steps", List.of(parent));
            context.getTransientData().put("playbook.flatSteps", List.of(step));
        }
        else
        {
            context.getTransientData().put("playbook.steps", List.of(step));
            context.getTransientData().put("playbook.flatSteps", List.of(step));
        }

        final PipelineStep mapped = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session, context);
        drainSteps(mapped, context);
    }

    private static void runInteractiveSkipInAgentLoop(final boolean asSubStep) throws PipelineException
    {
        final SessionData sessionData = createSessionData();
        final ToolRegistry toolRegistry = createFillAndCompleteRegistry(new AtomicReference<>());
        final MockLlmProvider mockLlm = new MockLlmProvider();
        mockLlm.addResponse(new LlmResponse(
            "{\"thought\":\"Proposing fill\",\"tool_call\":{\"name\":\"fill\",\"arguments\":{\"selector\":\"#password\",\"text\":\"[MASKED_VAR_" + SENSITIVE_KEY + "]\"}}}",
            new TokenUsage(10, 10, 20),
            "mock"
        ));

        final LlmRegistry llmRegistry = new LlmRegistry();
        llmRegistry.setDefaultProvider(mockLlm);
        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(new MockSutState("<input id=\"password\"/>", "loop-skip-hash"));

        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("loop-skip-" + asSubStep);
        final AiSession session = AiSession.mock(ExecutionMode.LLM_ONLY, sessionData, llmRegistry, eventBus, executor);
        final InteractiveConsoleListener listener = new InteractiveConsoleListener(engine, session, true);
        eventBus.registerListener(listener);

        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);
        context.getTransientData().put("KEY_TOOL_REGISTRY", toolRegistry);

        final PlaybookStep step = new PlaybookStep(STEP_TEMPLATE);
        if (asSubStep)
        {
            final PlaybookStep parent = new PlaybookStep("Parent include with ${" + SENSITIVE_KEY + "}");
            parent.getSubSteps().add(step);
            step.setParent(parent);
            context.getTransientData().put("playbook.steps", List.of(parent));
            context.getTransientData().put("playbook.flatSteps", List.of(step));
        }
        else
        {
            context.getTransientData().put("playbook.steps", List.of(step));
            context.getTransientData().put("playbook.flatSteps", List.of(step));
        }

        final AtomicReference<AssertionError> timeoutError = new AtomicReference<>();
        final Thread skipThread = startSkipSubmitter(engine, Thread.currentThread(), timeoutError);
        final PipelineStep mapped = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session, context);
        try
        {
            drainSteps(mapped, context);
        }
        finally
        {
            skipThread.interrupt();
            joinThreadQuietly(skipThread);
        }
        assertNull(timeoutError.get());
    }

    private static Thread startSkipSubmitter(
        final InteractiveConsoleEngine engine,
        final Thread callerThread,
        final AtomicReference<AssertionError> timeoutError
    )
    {
        final Thread thread = new Thread(() ->
        {
            try
            {
                int attempts = 0;
                while (engine.getCurrentPauseId() == null && attempts < 400)
                {
                    Thread.sleep(25L);
                    attempts++;
                }
                if (engine.getCurrentPauseId() == null)
                {
                    timeoutError.set(new AssertionError("Timed out waiting for InteractiveConsoleEngine pauseId"));
                    callerThread.interrupt();
                    return;
                }
                final JsonObject skipAction = new JsonObject();
                skipAction.addProperty("runId", engine.getRunId());
                skipAction.addProperty("pauseId", engine.getCurrentPauseId());
                skipAction.addProperty("action", "SKIP");
                engine.submitAction(skipAction);
            }
            catch (final Exception ignored)
            {
            }
        });
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private static String encodeSolidColorPng(final Color color) throws IOException
    {
        final BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = img.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, 200, 200);
        g.dispose();
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return Base64.getEncoder().encodeToString(out.toByteArray());
    }

    private static void joinThreadQuietly(final Thread thread)
    {
        try
        {
            thread.join(2000L);
        }
        catch (final InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }
    }

    private static void drainSteps(final PipelineStep firstStep, final ExecutionContext context) throws PipelineException
    {
        final ExecutionContext previous = ExecutionContext.getActiveContext();
        ExecutionContext.setActiveContext(context);
        try
        {
            firstStep.execute(context);
            while (context.hasSteps())
            {
                context.popStep().execute(context);
            }
        }
        finally
        {
            ExecutionContext.setActiveContext(previous);
        }
    }

    private static void assertLogFired(
        final List<CapturedLog> logs,
        final Level expectedLevel,
        final String expectedLogger,
        final String expectedSubstring
    )
    {
        final boolean matched = logs.stream().anyMatch(entry ->
            entry.level().equals(expectedLevel)
                && entry.loggerName().equals(expectedLogger)
                && entry.message().contains(expectedSubstring));
        assertTrue(matched,
            "Expected " + expectedLevel + " log on " + expectedLogger + " containing '" + expectedSubstring + "' to fire");
    }

    private static void assertNoSecretInLogs(final List<CapturedLog> logs)
    {
        for (final CapturedLog entry : logs)
        {
            assertFalse(entry.message().contains(SECRET),
                "Plaintext secret leaked in " + entry.level() + " log on " + entry.loggerName() + ": " + entry.message());
        }
    }
}
