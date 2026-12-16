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
package org.neodymium.ai.runner;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.codeborne.selenide.WebDriverRunner;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LoggerContext;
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
import org.neodymium.ai.client.TokenUsage;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.event.ExecutionEventBus;
import org.neodymium.ai.event.structural.SessionFinishedEvent;
import org.neodymium.ai.executor.MockSutState;
import org.neodymium.ai.executor.MockTargetExecutor;
import org.neodymium.ai.model.ContextLevel;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ConclusiveFailureException;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.pipeline.HealingRequiredException;
import org.neodymium.ai.pipeline.PipelineException;
import org.neodymium.ai.pipeline.PipelineStep;
import org.neodymium.ai.pipeline.steps.AgentToolLoopStep;
import org.neodymium.ai.pipeline.steps.ExecuteActionsStep;
import org.neodymium.ai.pipeline.structural.TryCatchStep;
import org.neodymium.ai.prompt.VerificationIssue;
import org.neodymium.ai.session.AiSession;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.NoAlertPresentException;
import org.openqa.selenium.WebDriver;

/**
 * Dedicated unit tests for {@link StateMachineRunner}.
 * Validates thread context restoration, state machine execution loop,
 * and exception safety in step processing.
 *
 * @author AI-generated: Gemini 3.6 Flash
 * @author Xceptance GmbH 2026
 */
public class StateMachineRunnerTest
{
    private static final List<String> MANAGED_PROPERTIES = List.of(
        "neodymium.ai.visualRca.enabled",
        "neodymium.ai.provider",
        "neodymium.ai.gemini.apiKey",
        "neodymium.ai.apiKey",
        "neodymium.ai.global.provider",
        "neodymium.ai.global.apiKey"
    );

    private final Map<String, String> savedProperties = new HashMap<>();
    private ExecutionContext outerContext;

    @BeforeEach
    public void setUp()
    {
        this.savedProperties.clear();
        for (final String key : MANAGED_PROPERTIES)
        {
            this.savedProperties.put(key, System.getProperty(key));
        }
        this.outerContext = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(this.outerContext);
    }

    @AfterEach
    public void tearDown()
    {
        if (WebDriverRunner.hasWebDriverStarted())
        {
            WebDriverRunner.closeWebDriver();
        }
        ExecutionContext.setActiveContext(null);
        for (final Map.Entry<String, String> entry : this.savedProperties.entrySet())
        {
            if (entry.getValue() == null)
            {
                System.clearProperty(entry.getKey());
            }
            else
            {
                System.setProperty(entry.getKey(), entry.getValue());
            }
        }
        AiConfiguration.resetInstance();
    }

    @Test
    public void testStateMachineRunnerRestoresPreviousThreadLocalContextOnSuccess() throws PipelineException
    {
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);

        final AiSession session = AiSession.mock(new SessionData(), registry, new ExecutionEventBus(), new MockTargetExecutor());
        final StateMachineRunner runner = new StateMachineRunner(session);

        final ExecutionContext innerContext = session.getExecutionContext();
        final List<String> executedOrder = new ArrayList<>();

        innerContext.pushStep(ctx -> executedOrder.add("step1"));

        runner.run();

        assertEquals(1, executedOrder.size());
        assertEquals("step1", executedOrder.get(0));
        assertSame(this.outerContext, ExecutionContext.getActiveContext(), "StateMachineRunner must restore previous ThreadLocal ExecutionContext on success");
    }

    @Test
    public void testStateMachineRunnerRestoresPreviousThreadLocalContextOnFailure()
    {
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);

        final AiSession session = AiSession.mock(new SessionData(), registry, new ExecutionEventBus(), new MockTargetExecutor());
        final StateMachineRunner runner = new StateMachineRunner(session);

        final ExecutionContext innerContext = session.getExecutionContext();
        innerContext.pushStep(ctx -> {
            throw new ConclusiveFailureException("Step execution failed intentionally");
        });

        assertThrows(ConclusiveFailureException.class, () -> runner.run());

        assertSame(this.outerContext, ExecutionContext.getActiveContext(), "StateMachineRunner must restore previous ThreadLocal ExecutionContext on failure");
    }

    @Test
    public void testReplayStrictAllowsEmptyActionsForRecordedStep() throws PipelineException
    {
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);

        final AiSession session = AiSession.mock(new SessionData(), registry, new ExecutionEventBus(), new MockTargetExecutor());

        final PlaybookStep recordedStep = new PlaybookStep("When string A is not equal A, click button");
        recordedStep.setStatus(PlaybookStepStatus.SUCCESS);

        session.getExecutionContext().getTransientData().put(ExecutionContext.KEY_SESSION, session);
        session.getExecutionContext().getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, new MockTargetExecutor());
        session.getExecutionContext().getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, recordedStep);
        session.getExecutionContext().getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PipelineStep step = ExecuteActionsStep.mapPlaybookStepToPipelineStep(recordedStep, session, session.getExecutionContext());
        assertDoesNotThrow(() -> step.execute(session.getExecutionContext()));
    }

    @Test
    public void testStateMachineRunnerCapturesVisualRichOnFailureForVisualRca()
    {
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);

        final MockTargetExecutor mockExecutor = new MockTargetExecutor();
        final AiSession session = AiSession.mock(new SessionData(), registry, new ExecutionEventBus(), mockExecutor);
        final StateMachineRunner runner = new StateMachineRunner(session);

        final ExecutionContext innerContext = session.getExecutionContext();
        innerContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, mockExecutor);
        innerContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Verify order summary shows $31.98");
        innerContext.pushStep(ctx -> {
            throw new ConclusiveFailureException("Verification assertion failed");
        });

        assertThrows(ConclusiveFailureException.class, () -> runner.run());

        final List<ContextLevel> capturedLevels = mockExecutor.getCapturedContextLevels();
        assertTrue(capturedLevels.contains(ContextLevel.VISUAL_RICH),
                "StateMachineRunner must capture state with ContextLevel.VISUAL_RICH during failure Visual RCA analysis");
    }

    @Test
    public void testUnexecutedStepsMarkedSkippedOnStepFailure()
    {
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);

        final MockTargetExecutor mockExecutor = new MockTargetExecutor();
        final AiSession session = AiSession.mock(new SessionData(), registry, new ExecutionEventBus(), mockExecutor);
        final StateMachineRunner runner = new StateMachineRunner(session);

        final PlaybookStep step1 = new PlaybookStep("Step 1: Open website");
        step1.setStatus(PlaybookStepStatus.SUCCESS);

        final PlaybookStep step2 = new PlaybookStep("Step 2: Click button");
        step2.setStatus(PlaybookStepStatus.RUNNING);

        final PlaybookStep step3 = new PlaybookStep("Step 3: Verify text");
        step3.setStatus(PlaybookStepStatus.PENDING);

        final PlaybookStep step4 = new PlaybookStep("Step 4: Submit form");
        step4.setStatus(PlaybookStepStatus.SUCCESS);

        final List<PlaybookStep> playbookSteps = List.of(step1, step2, step3, step4);

        final ExecutionContext innerContext = session.getExecutionContext();
        innerContext.getTransientData().put("playbook.steps", new ArrayList<>(playbookSteps));
        innerContext.getTransientData().put("playbook.flatSteps", new ArrayList<>(playbookSteps));
        innerContext.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step2);

        innerContext.pushStep(ctx -> {
            throw new ConclusiveFailureException("Failed to click button");
        });

        assertThrows(ConclusiveFailureException.class, () -> runner.run());

        assertEquals(PlaybookStepStatus.SUCCESS, step1.getStatus(), "Step 1 before failure should remain SUCCESS");
        assertEquals(PlaybookStepStatus.NOT_RUN, step3.getStatus(), "Step 3 after failure should be NOT_RUN");
        assertEquals("Not executed because step #2 failed.", step3.getNotRunReason());
        assertEquals(PlaybookStepStatus.NOT_RUN, step4.getStatus(), "Step 4 after failure should be NOT_RUN even if stale status was present");
        assertEquals("Not executed because step #2 failed.", step4.getNotRunReason());
    }

    @Test
    public void testCompositeStepFailurePartitionsActionsAndSetsAccurateSubStepStatuses()
    {
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);

        final MockTargetExecutor mockExecutor = new MockTargetExecutor();
        final AiSession session = AiSession.mock(new SessionData(), registry, new ExecutionEventBus(), mockExecutor);
        final StateMachineRunner runner = new StateMachineRunner(session);

        final PlaybookStep parent = new PlaybookStep("Add to cart");
        final PlaybookStep sub1 = new PlaybookStep("Open search field");
        final PlaybookStep sub2 = new PlaybookStep("Type searchTerm into search field");
        final PlaybookStep sub3 = new PlaybookStep("Click first product");
        final PlaybookStep sub4 = new PlaybookStep("Add to cart button");

        parent.getSubSteps().addAll(List.of(sub1, sub2, sub3, sub4));
        sub1.setParent(parent);
        sub2.setParent(parent);
        sub3.setParent(parent);
        sub4.setParent(parent);

        final Action act1 = new Action("CLICK", "#search-btn", "Open search");
        final Action act2 = new Action("TYPE", "#search-input", List.of("yoyo"), "Type search term", "");
        final List<Action> executedActions = new ArrayList<>(List.of(act1, act2));
        parent.setActions(executedActions);

        final ExecutionContext innerContext = session.getExecutionContext();
        innerContext.getTransientData().put("playbook.steps", new ArrayList<>(List.of(parent)));
        innerContext.getTransientData().put("playbook.flatSteps", new ArrayList<>(List.of(parent)));
        innerContext.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, parent);

        innerContext.pushStep(ctx -> {
            throw new ConclusiveFailureException("Step timeout of 60s exceeded");
        });

        assertThrows(ConclusiveFailureException.class, () -> runner.run());

        assertEquals(PlaybookStepStatus.FAILED, parent.getStatus());
        assertEquals("Step timeout of 60s exceeded", parent.getFailureReason());

        // Sub 1: Had action 1 -> SUCCESS
        assertEquals(PlaybookStepStatus.SUCCESS, sub1.getStatus());
        assertEquals(1, sub1.getActions().size());
        assertEquals(act1, sub1.getActions().get(0));

        // Sub 2: Had action 2 -> SUCCESS
        assertEquals(PlaybookStepStatus.SUCCESS, sub2.getStatus());
        assertEquals(1, sub2.getActions().size());
        assertEquals(act2, sub2.getActions().get(0));

        // Sub 3: First sub-step with no actions executed before timeout -> FAILED
        assertEquals(PlaybookStepStatus.FAILED, sub3.getStatus());
        assertEquals("Step timeout of 60s exceeded", sub3.getFailureReason());
        assertTrue(sub3.getActions().isEmpty());

        // Sub 4: Subsequent unreached sub-step -> NOT_RUN
        assertEquals(PlaybookStepStatus.NOT_RUN, sub4.getStatus());
        assertEquals("Not executed because sub-step #3 failed.", sub4.getNotRunReason());
        assertTrue(sub4.getActions().isEmpty());

        // Check attribution on parent actions
        assertEquals(0, act1.getSubStepIndex());
        assertEquals("Open search field", act1.getSubStepInstruction());
        assertEquals(1, act2.getSubStepIndex());
        assertEquals("Type searchTerm into search field", act2.getSubStepInstruction());
    }

    @Test
    public void testCompositeSubStepFailureSetsSubStepSpecificLabelInNotRunReason()
    {
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);

        final MockTargetExecutor mockExecutor = new MockTargetExecutor();
        final AiSession session = AiSession.mock(new SessionData(), registry, new ExecutionEventBus(), mockExecutor);
        final StateMachineRunner runner = new StateMachineRunner(session);

        final PlaybookStep parent = new PlaybookStep("Parent complex flow");
        final PlaybookStep sub1 = new PlaybookStep("Sub 1: select category");
        sub1.setStatus(PlaybookStepStatus.SUCCESS);
        final PlaybookStep sub2 = new PlaybookStep("Sub 2: select filter");
        sub2.setStatus(PlaybookStepStatus.RUNNING);
        parent.setSubSteps(List.of(sub1, sub2));

        final PlaybookStep downstreamStep = new PlaybookStep("Step 2: checkout");
        downstreamStep.setStatus(PlaybookStepStatus.PENDING);

        final List<PlaybookStep> playbookSteps = List.of(parent, downstreamStep);

        final ExecutionContext innerContext = session.getExecutionContext();
        innerContext.getTransientData().put("playbook.steps", new ArrayList<>(playbookSteps));
        innerContext.getTransientData().put("playbook.flatSteps", new ArrayList<>(playbookSteps));
        innerContext.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, sub2);

        innerContext.pushStep(ctx -> {
            throw new ConclusiveFailureException("Failed to select filter");
        });

        assertThrows(ConclusiveFailureException.class, () -> runner.run());

        assertEquals(PlaybookStepStatus.NOT_RUN, downstreamStep.getStatus());
        assertEquals("Not executed because step #1.2 failed.", downstreamStep.getNotRunReason(),
            "Downstream step notRunReason must mention parent and sub-step index (#1.2)");
    }

    @Test
    public void testMarkRemainingStepsAsSkippedPreservesCompletedSuccessfulSteps()
    {
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);

        final MockTargetExecutor mockExecutor = new MockTargetExecutor();
        final AiSession session = AiSession.mock(new SessionData(), registry, new ExecutionEventBus(), mockExecutor);
        final StateMachineRunner runner = new StateMachineRunner(session);

        final PlaybookStep step1 = new PlaybookStep("Step 1: browse");
        step1.setStatus(PlaybookStepStatus.SUCCESS);
        step1.setDurationMs(1500L);
        step1.setStartTimeMs(1000L);

        final PlaybookStep step2 = new PlaybookStep("Step 2: search");
        step2.setStatus(PlaybookStepStatus.RUNNING);

        final PlaybookStep step3 = new PlaybookStep("Step 3: checkout");
        step3.setStatus(PlaybookStepStatus.PENDING);

        final List<PlaybookStep> playbookSteps = List.of(step1, step2, step3);

        final ExecutionContext innerContext = session.getExecutionContext();
        innerContext.getTransientData().put("playbook.steps", new ArrayList<>(playbookSteps));
        innerContext.getTransientData().put("playbook.flatSteps", new ArrayList<>(playbookSteps));
        innerContext.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step2);

        innerContext.pushStep(ctx -> {
            throw new ConclusiveFailureException("Search failed");
        });

        assertThrows(ConclusiveFailureException.class, () -> runner.run());

        // Step 1 was completed and must NOT be marked NOT_RUN or have its durations cleared
        assertEquals(PlaybookStepStatus.SUCCESS, step1.getStatus(), "Completed step 1 must remain SUCCESS");
        assertEquals(1500L, step1.getDurationMs(), "Completed step 1 duration must be preserved");
        assertNull(step1.getNotRunReason(), "Completed step 1 must not have notRunReason");

        // Step 3 was pending and must be marked NOT_RUN
        assertEquals(PlaybookStepStatus.NOT_RUN, step3.getStatus(), "Unexecuted downstream step must be marked NOT_RUN");
        assertEquals("Not executed because step #2 failed.", step3.getNotRunReason(),
            "Downstream step notRunReason must reference step #2");
    }

    @Test
    public void testStateMachineRunnerSkipsVisualRcaWhenDisabledViaSessionDataDynamicOverride()
    {
        System.setProperty("neodymium.ai.visualRca.enabled", "true");
        AiConfiguration.resetInstance();

        final MockLlmProvider mockProvider = new MockLlmProvider();
        mockProvider.addResponse(new LlmResponse("Visual RCA should not be called", new TokenUsage(10, 5, 15), "mock-model"));
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);
        registry.registerProvider(mockProvider);

        final MockTargetExecutor mockExecutor = new MockTargetExecutor();
        final AiSession session = AiSession.mock(new SessionData(), registry, new ExecutionEventBus(), mockExecutor);
        session.data().putDynamic("neodymium.ai.visualRca.enabled", false, false);
        final StateMachineRunner runner = new StateMachineRunner(session);

        final ExecutionContext innerContext = session.getExecutionContext();
        innerContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, mockExecutor);
        innerContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Verify #non-existent-element is visible");
        innerContext.pushStep(ctx -> {
            throw new ConclusiveFailureException("Element not found");
        });

        assertThrows(ConclusiveFailureException.class, runner::run);

        assertFalse(mockExecutor.getCapturedContextLevels().contains(ContextLevel.VISUAL_RICH),
            "StateMachineRunner must skip VISUAL_RICH capture for Visual RCA when disabled via session.data().");
        assertNull(innerContext.getTransientData().get(ExecutionContext.KEY_VISUAL_RCA_SUMMARY),
            "Visual RCA summary must remain null when disabled via session.data().");
        assertNull(innerContext.getTransientData().get(ExecutionContext.KEY_RCA_CALL_COUNT),
            "RCA call count must remain null when disabled via session.data().");
        assertTrue(mockProvider.hasQueuedResponses(),
            "Queued mock LLM response must remain unconsumed.");
        assertNull(mockProvider.getLastRequest(),
            "No LLM request should reach provider when Visual RCA is disabled via session.data().");
        assertSame(this.outerContext, ExecutionContext.getActiveContext(),
            "Outer ThreadLocal ExecutionContext must be restored.");
        assertTrue(AiConfiguration.getInstance().isVisualRcaEnabled(),
            "Outer context without override must still observe Visual RCA enabled.");
    }

    @Test
    public void testStateMachineRunnerVisualRcaIncludesActiveFormValidationMetadata()
    {
        final Map<String, Object> invalidField = new LinkedHashMap<>();
        invalidField.put("label", "Province");
        invalidField.put("tag", "input");
        invalidField.put("type", "text");
        invalidField.put("name", "state");
        invalidField.put("id", "shipping-state");
        invalidField.put("validationMessage", "Please fill out this field.");
        invalidField.put("focused", true);

        WebDriverRunner.setWebDriver(createMockJsDriver(List.of(invalidField)));

        final MockLlmProvider mockProvider = new MockLlmProvider();
        mockProvider.addResponse(new LlmResponse("Checkout blocked on required Province field.", new TokenUsage(25, 12, 37), "mock-model"));
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);
        registry.registerProvider(mockProvider);

        final MockTargetExecutor mockExecutor = new MockTargetExecutor();
        final AiSession session = AiSession.mock(new SessionData(), registry, new ExecutionEventBus(), mockExecutor);
        final StateMachineRunner runner = new StateMachineRunner(session);

        final ExecutionContext innerContext = session.getExecutionContext();
        innerContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, mockExecutor);
        innerContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Wait for confirmation message");
        innerContext.pushStep(ctx -> {
            throw new ConclusiveFailureException("Timed out waiting for confirmation");
        });

        assertThrows(ConclusiveFailureException.class, runner::run);

        final LlmRequest sentRequest = mockProvider.getLastRequest();
        assertTrue(sentRequest != null, "StateMachineRunner must invoke LLM provider for Visual RCA");
        assertTrue(sentRequest.userMessage().contains("## Active Form Validation State"),
            "Visual RCA prompt must contain Active Form Validation State section");
        assertTrue(sentRequest.userMessage().contains("label=\"Province\""),
            "Visual RCA prompt must include invalid field label metadata");
        assertTrue(sentRequest.userMessage().contains("id=\"shipping-state\""),
            "Visual RCA prompt must include invalid field id metadata");
        assertTrue(sentRequest.userMessage().contains("[focused]"),
            "Visual RCA prompt must preserve focused indicator");
    }

    @Test
    public void testStateMachineRunnerMasksSensitiveValueInsideActiveFormValidationMetadata()
    {
        final Map<String, Object> invalidField = new LinkedHashMap<>();
        invalidField.put("label", "Token");
        invalidField.put("tag", "input");
        invalidField.put("type", "text");
        invalidField.put("id", "token-input");
        invalidField.put("validationMessage", "Value 'SuperSecretValidity999!' is invalid");
        invalidField.put("focused", true);

        WebDriverRunner.setWebDriver(createMockJsDriver(List.of(invalidField)));

        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("secretToken", "SuperSecretValidity999!", true);

        final MockLlmProvider mockProvider = new MockLlmProvider();
        mockProvider.addResponse(new LlmResponse("Token validation failed.", new TokenUsage(25, 12, 37), "mock-model"));
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);
        registry.registerProvider(mockProvider);

        final MockTargetExecutor mockExecutor = new MockTargetExecutor();
        final AiSession session = AiSession.mock(sessionData, registry, new ExecutionEventBus(), mockExecutor);
        final StateMachineRunner runner = new StateMachineRunner(session);

        final ExecutionContext innerContext = session.getExecutionContext();
        innerContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, mockExecutor);
        innerContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Submit form");
        innerContext.pushStep(ctx -> {
            throw new ConclusiveFailureException("Timed out waiting for confirmation");
        });

        assertThrows(ConclusiveFailureException.class, runner::run);

        final LlmRequest sentRequest = mockProvider.getLastRequest();
        assertTrue(sentRequest != null, "StateMachineRunner must invoke LLM provider for Visual RCA");
        assertTrue(sentRequest.userMessage().contains("[MASKED_VAR_secretToken]"),
            "Sensitive value in activeFormValidationState must be masked");
        assertFalse(sentRequest.userMessage().contains("SuperSecretValidity999!"),
            "Raw sensitive value must never reach VisualRcaPrompt");
    }

    @Test
    public void testStateMachineRunnerSkipsVisualRcaByDefaultInReplayStrictWithoutApiKey()
    {
        System.clearProperty("neodymium.ai.visualRca.enabled");
        System.clearProperty("neodymium.ai.global.provider");
        System.clearProperty("neodymium.ai.global.apiKey");
        System.setProperty("neodymium.ai.provider", "gemini");
        System.setProperty("neodymium.ai.gemini.apiKey", "   ");
        AiConfiguration.resetInstance();

        final LlmRegistry registry = new LlmRegistry();
        LlmRegistry.bootstrap(registry, AiConfiguration.getInstance(), ExecutionMode.REPLAY_STRICT);

        final MockTargetExecutor mockExecutor = new MockTargetExecutor();
        final AiSession session = AiSession.mock(ExecutionMode.REPLAY_STRICT, new SessionData(), registry, new ExecutionEventBus(), mockExecutor);
        final StateMachineRunner runner = new StateMachineRunner(session);

        final ExecutionContext innerContext = session.getExecutionContext();
        innerContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, mockExecutor);
        innerContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click #checkout");
        innerContext.pushStep(ctx -> {
            throw new ConclusiveFailureException("Selector not found");
        });

        assertThrows(ConclusiveFailureException.class, runner::run);

        assertFalse(mockExecutor.getCapturedContextLevels().contains(ContextLevel.VISUAL_RICH),
            "StateMachineRunner must skip VISUAL_RICH capture for Visual RCA by default in REPLAY_STRICT.");
        assertNull(innerContext.getTransientData().get(ExecutionContext.KEY_VISUAL_RCA_SUMMARY),
            "Visual RCA summary must remain null by default in REPLAY_STRICT.");
        assertNull(innerContext.getTransientData().get(ExecutionContext.KEY_RCA_CALL_COUNT),
            "RCA call count must remain null by default in REPLAY_STRICT.");
        assertTrue(registry.hasPendingBootstrap(),
            "REPLAY_STRICT failure must not instantiate or trigger lazy LLM bootstrap.");
    }

    @Test
    public void testStateMachineRunnerRunsVisualRcaInReplayStrictWhenExplicitlyOptedIn()
    {
        System.setProperty("neodymium.ai.visualRca.enabled", "true");
        AiConfiguration.resetInstance();

        final MockLlmProvider mockProvider = new MockLlmProvider();
        mockProvider.addResponse(new LlmResponse("Opted-in Visual RCA diagnosis.", new TokenUsage(12, 8, 20), "mock-model"));
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);
        registry.registerProvider(mockProvider);

        final MockTargetExecutor mockExecutor = new MockTargetExecutor();
        final AiSession session = AiSession.mock(ExecutionMode.REPLAY_STRICT, new SessionData(), registry, new ExecutionEventBus(), mockExecutor);
        final StateMachineRunner runner = new StateMachineRunner(session);

        final ExecutionContext innerContext = session.getExecutionContext();
        innerContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, mockExecutor);
        innerContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click #checkout");
        innerContext.pushStep(ctx -> {
            throw new ConclusiveFailureException("Selector not found");
        });

        assertThrows(ConclusiveFailureException.class, runner::run);

        assertEquals("Opted-in Visual RCA diagnosis.", innerContext.getTransientData().get(ExecutionContext.KEY_VISUAL_RCA_SUMMARY));
        assertEquals(1, innerContext.getTransientData().get(ExecutionContext.KEY_RCA_CALL_COUNT));
    }

    @Test
    public void testStateMachineRunnerTraceLoggingDoesNotTriggerLazyBootstrap() throws PipelineException
    {
        System.clearProperty("neodymium.ai.global.provider");
        System.clearProperty("neodymium.ai.global.apiKey");
        System.setProperty("neodymium.ai.provider", "gemini");
        System.setProperty("neodymium.ai.gemini.apiKey", "   ");
        AiConfiguration.resetInstance();

        final String loggerName = StateMachineRunner.class.getName();
        final LoggerContext loggerContext = (LoggerContext) LogManager.getContext(false);
        final Configuration logConfig = loggerContext.getConfiguration();
        final LoggerConfig priorLoggerConfig = logConfig.getLoggers().get(loggerName);
        final Level priorExplicitLevel = priorLoggerConfig != null ? priorLoggerConfig.getLevel() : null;

        try
        {
            Configurator.setLevel(loggerName, Level.TRACE);

            final LlmRegistry registry = new LlmRegistry();
            LlmRegistry.bootstrap(registry, AiConfiguration.getInstance(), ExecutionMode.REPLAY_STRICT);

            final AiSession session = AiSession.mock(ExecutionMode.REPLAY_STRICT, new SessionData(), registry, new ExecutionEventBus(), new MockTargetExecutor());
            final StateMachineRunner runner = new StateMachineRunner(session);
            session.getExecutionContext().pushStep(ctx -> {
            });

            runner.run();

            assertTrue(registry.hasPendingBootstrap(),
                "TRACE startup capability logging must not materialize deferred lazy bootstrap.");
            assertNull(registry.getDefaultProvider(),
                "Default provider must remain null when TRACE logging runs on deferred REPLAY_STRICT registry.");
        }
        finally
        {
            if (priorLoggerConfig != null)
            {
                Configurator.setLevel(loggerName, priorExplicitLevel);
            }
            else
            {
                logConfig.removeLogger(loggerName);
            }
            loggerContext.updateLoggers();
        }
    }

    @Test
    public void testCollectSessionWarningsMergesAndDispatchesInSessionFinishedEvent() throws Exception
    {
        final ExecutionEventBus bus = new ExecutionEventBus();
        final List<SessionFinishedEvent> finishedEvents = new ArrayList<>();
        bus.registerListener(event -> {
            if (event instanceof SessionFinishedEvent sfe)
            {
                finishedEvents.add(sfe);
            }
        });

        final AiSession session = AiSession.mock(ExecutionMode.LLM_ONLY, new SessionData(), new LlmRegistry(), bus, new MockTargetExecutor());
        final ExecutionContext context = session.getExecutionContext();

        final VerificationIssue issue = new VerificationIssue(
            "GuestOrderTest.yaml:42",
            "Verify shipping form",
            "Expected fee did not render",
            "FAIL", "Shipping fee absent",
            "PASS", "DOM changed",
            "PASS", "No error",
            null
        );
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_WARNINGS, List.of("Execution warning A", "Execution warning A"));
        context.getTransientData().put(ExecutionContext.KEY_VERIFICATION_WARNINGS, List.of(issue, "Optional step warning B"));

        final StateMachineRunner runner = new StateMachineRunner(session);
        context.pushStep(ctx -> {
        });
        runner.run();

        assertEquals(1, finishedEvents.size());
        final List<String> warnings = finishedEvents.get(0).getWarnings();
        assertEquals(3, warnings.size(), "SessionFinishedEvent must carry deduplicated execution and formatted verification warnings");
        assertEquals("Execution warning A", warnings.get(0));
        assertEquals(
            "[Semantic Verification] Step GuestOrderTest.yaml:42 (\"Verify shipping form\"): Expected fee did not render [Intent: FAIL, Visual: PASS, Error Check: PASS]",
            warnings.get(1)
        );
        assertEquals("Optional step warning B", warnings.get(2));
    }

    @Test
    public void testStateMachineRunnerClearsRemainingStepsTryCatchAndScratchStateOnFailure()
    {
        final AiSession session = AiSession.mock(ExecutionMode.REPLAY_STRICT, new SessionData(), new LlmRegistry(), new ExecutionEventBus(), new MockTargetExecutor());
        final ExecutionContext context = session.getExecutionContext();

        final AtomicBoolean leftoverExecuted = new AtomicBoolean(false);
        final AtomicBoolean staleHandlerInvoked = new AtomicBoolean(false);

        final Map<Class<? extends PipelineException>, PipelineStep> handlers = new HashMap<>();
        handlers.put(HealingRequiredException.class, ctx -> staleHandlerInvoked.set(true));

        final TryCatchStep tryCatch = new TryCatchStep(ctx -> {
            throw new ConclusiveFailureException("Simulated primary failure");
        }, handlers);

        // LIFO stack: push subsequent step first, then failing TryCatchStep on top
        context.pushStep(ctx -> leftoverExecuted.set(true));
        context.pushStep(tryCatch);

        // Seed per-step scratch keys that endHookStep / VerifyOutcomeStep normally clean up
        context.getTransientData().put(ExecutionContext.KEY_PRE_CLICK_COORD_TILE_MATRIX, "matrix-data");
        context.getTransientData().put(ExecutionContext.KEY_PRE_HEALING_TARGETS, List.of("#btn"));
        context.getTransientData().put(ExecutionContext.KEY_POST_ACTION_STATE, new MockSutState("<div>post</div>", List.of(), "h1"));
        context.getTransientData().put(ExecutionContext.KEY_PRE_ACTION_STATE, new MockSutState("<div>pre</div>", List.of(), "h0"));
        context.getTransientData().put(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY, "stale tool summary");
        context.getTransientData().put("KEY_IS_FULL_PAGE_SCREENSHOT", Boolean.TRUE);

        final StateMachineRunner runner = new StateMachineRunner(session);
        assertThrows(ConclusiveFailureException.class, runner::run);

        assertFalse(context.hasSteps(), "Remaining steps must be cleared from ExecutionContext on failure");
        assertNull(context.peekTryCatch(), "Active TryCatch scope must be cleared from ExecutionContext on failure");
        assertFalse(context.getTransientData().containsKey(ExecutionContext.KEY_PRE_CLICK_COORD_TILE_MATRIX));
        assertFalse(context.getTransientData().containsKey(ExecutionContext.KEY_PRE_HEALING_TARGETS));
        assertFalse(context.getTransientData().containsKey(ExecutionContext.KEY_POST_ACTION_STATE));
        assertFalse(context.getTransientData().containsKey(ExecutionContext.KEY_PRE_ACTION_STATE));
        assertFalse(context.getTransientData().containsKey(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY));
        assertFalse(context.getTransientData().containsKey("KEY_IS_FULL_PAGE_SCREENSHOT"));

        // Subsequent teardown run must not execute leftover steps or trigger stale TryCatch handlers
        context.pushStep(ctx -> {
            throw new HealingRequiredException("Teardown healing failure");
        });
        assertThrows(HealingRequiredException.class, () -> new StateMachineRunner(session).run());
        assertFalse(leftoverExecuted.get(), "Leftover step from failed run must never execute during subsequent run");
        assertFalse(staleHandlerInvoked.get(), "Orphaned TryCatch handler must never catch exceptions from subsequent run");
    }

    private interface MockJsDriver extends WebDriver, JavascriptExecutor
    {
    }

    private WebDriver createMockJsDriver(final Object scriptResult)
    {
        final WebDriver.TargetLocator noAlertLocator = (WebDriver.TargetLocator) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { WebDriver.TargetLocator.class },
            (proxy, method, args) -> {
                if ("alert".equals(method.getName()))
                {
                    throw new NoAlertPresentException("No alert");
                }
                return null;
            }
        );

        return (MockJsDriver) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { MockJsDriver.class },
            (proxy, method, args) -> {
                switch (method.getName())
                {
                    case "getCurrentUrl":
                        return "https://localhost:8543/verla-perfect/checkout.html";
                    case "getTitle":
                        return "Paiement";
                    case "switchTo":
                        return noAlertLocator;
                    case "executeScript":
                        return scriptResult;
                    default:
                        return null;
                }
            }
        );
    }
}

