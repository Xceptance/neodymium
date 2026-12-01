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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonObject;
import com.xceptance.neodymium.ai.console.InteractiveConsoleEngine;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.neodymium.ai.client.LlmRegistry;
import org.neodymium.ai.client.LlmResponse;
import org.neodymium.ai.client.MockLlmProvider;
import org.neodymium.ai.client.SutAttachment;
import org.neodymium.ai.client.TokenUsage;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.event.ExecutionEventBus;
import org.neodymium.ai.event.InteractiveConsoleListener;
import org.neodymium.ai.event.structural.SessionFinishedEvent;
import org.neodymium.ai.event.structural.StepFinishedEvent;
import org.neodymium.ai.executor.ActionDefinition;
import org.neodymium.ai.executor.MockSutState;
import org.neodymium.ai.executor.MockTargetExecutor;
import org.neodymium.ai.executor.TargetExecutor;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.model.ContextLevel;
import org.neodymium.ai.model.DomFeatureVector;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.model.UnresolvableVariableException;
import org.neodymium.ai.executor.SutState;
import org.neodymium.ai.pipeline.ConclusiveFailureException;
import org.neodymium.ai.pipeline.DivergenceException;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.pipeline.HealingRequiredException;
import org.neodymium.ai.pipeline.PipelineException;
import org.neodymium.ai.pipeline.PipelineStep;
import org.neodymium.ai.pipeline.structural.SequenceStep;
import org.neodymium.ai.pipeline.structural.TryCatchStep;
import org.neodymium.ai.report.DiskReportFormat;
import org.neodymium.ai.report.PreliminaryReportListener;
import org.neodymium.ai.report.TestExecutionReport;
import org.neodymium.ai.report.TestExecutionReport.ReportActionEntry;
import org.neodymium.ai.report.TestExecutionReport.ReportStepEntry;
import org.neodymium.ai.runner.StateMachineRunner;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.tool.AiTool;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolContext;
import org.neodymium.ai.tool.ToolDefinition;
import org.neodymium.ai.tool.ToolRegistry;
import org.neodymium.ai.tool.ToolResult;
import org.neodymium.ai.util.ScreenshotHasher;

/**
 * Dedicated unit tests for {@link ExecuteActionsStep}.
 * Validates step mapping, instruction preparation, and replay execution paths.
 *
 * @author AI-generated: Gemini 3.6 Flash
 * @author Xceptance GmbH 2026
 */
public final class ExecuteActionsStepTest
{
    /**
     * Verifies that mapping and executing a step in REPLAY_STRICT mode throws ConclusiveFailureException
     * when the step has no recorded tool calls and is not a visual/composite step.
     */
    @Test
    public void testReplayStrictThrowsWhenStepHasNoRecordedToolCalls()
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, registry, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PlaybookStep emptyStep = new PlaybookStep();
        emptyStep.setInstruction("Click the checkout button");

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(emptyStep, session, context);

        final ConclusiveFailureException ex = assertThrows(ConclusiveFailureException.class, () ->
        {
            pipelineStep.execute(context);
            // Execute any pushed sequence steps
            while (context.hasSteps())
            {
                context.popStep().execute(context);
            }
        });

        assertTrue(ex.getMessage().contains("No recorded tool calls found for step"));
    }

    @Test
    public void testReplayStrictSucceedsWhenRecordedStepCompletedWithZeroActions() throws PipelineException
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, registry, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PlaybookStep recordedStep = new PlaybookStep();
        recordedStep.setInstruction("When this string '' is not empty, enter '' as state.");
        recordedStep.setStatus(PlaybookStepStatus.SUCCESS);

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(recordedStep, session, context);

        // Must succeed without throwing ConclusiveFailureException
        pipelineStep.execute(context);
        while (context.hasSteps())
        {
            context.popStep().execute(context);
        }

        assertEquals(PlaybookStepStatus.SUCCESS, recordedStep.getStatus());
    }

    @Test
    public void testReplayStrictSucceedsWhenStatusIsPendingWithRecordedStatusSuccess() throws PipelineException
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, registry, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PlaybookStep recordedStep = new PlaybookStep();
        recordedStep.setInstruction("When this string '' is not empty, enter '' as state.");
        recordedStep.setStatus(PlaybookStepStatus.PENDING);
        recordedStep.setRecordedStatus(PlaybookStepStatus.SUCCESS);

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(recordedStep, session, context);

        // Must succeed without throwing ConclusiveFailureException
        pipelineStep.execute(context);
        while (context.hasSteps())
        {
            context.popStep().execute(context);
        }

        assertEquals(PlaybookStepStatus.SUCCESS, recordedStep.getStatus());
    }

    @Test
    public void testReplayVisualBypassSetsSuccessAndDispatchesStepFinishedEvent() throws PipelineException, IOException
    {
        final BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 200, 200);
        g.dispose();

        final String base64Png = encodeToBase64(img);
        final String recordedMatrix = ScreenshotHasher.computeSsimMatrix(base64Png);

        final MockTargetExecutor executor = new MockTargetExecutor();
        final SutAttachment screenshot = new SutAttachment("image/png", "shot.png", base64Png);
        final MockSutState visualState = new MockSutState("<html><body>Confirmed</body></html>", List.of(screenshot), "hash-vis-replay");
        executor.enqueueState(visualState);

        final SessionData sessionData = new SessionData();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final AtomicReference<StepFinishedEvent> finishedEventRef = new AtomicReference<>();
        eventBus.registerListener(event ->
        {
            if (event instanceof StepFinishedEvent sfe)
            {
                finishedEventRef.set(sfe);
            }
        });

        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), eventBus, executor);
        final ExecutionContext context = session.getExecutionContext();

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PlaybookStep visualStep = new PlaybookStep("Green checkmark is displayed (visual: full)");
        visualStep.setScreenshotHash(recordedMatrix);

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(visualStep, session, context);
        pipelineStep.execute(context);
        while (context.hasSteps())
        {
            context.popStep().execute(context);
        }

        assertEquals(PlaybookStepStatus.SUCCESS, visualStep.getStatus());
        assertNotNull(visualStep.getSsimScore());
        assertTrue(visualStep.getSsimScore() >= 0.99);
        assertNotNull(finishedEventRef.get(), "StepFinishedEvent must be dispatched when visual gate bypasses step");
        assertEquals(PlaybookStepStatus.SUCCESS, finishedEventRef.get().getStatus());
        assertEquals(visualStep, finishedEventRef.get().getStep());
    }

    @Test
    public void testPrepareInstructionStrippingControlTags()
    {
        final String raw = "Check cart header (layout) (hint: #cart-badge) (no-replay) (bug: BUG-123) (timeout: 5000ms) (visual:full)";
        final String prepared = ExecuteActionsStep.prepareInstruction(raw);
        assertEquals("Check cart header", prepared);

        final String raw2 = "Click submit (hint) (optional)";
        final String prepared2 = ExecuteActionsStep.prepareInstruction(raw2);
        assertEquals("Click submit", prepared2);
    }

    @Test
    public void testPrepareInstructionPreservesNewlines()
    {
        final String raw = "Locate promo code (hint: #code):\n  - clear content (bug)\n  - type 'FREEGIFT' (no-replay)\n  - submit form";
        final String prepared = ExecuteActionsStep.prepareInstruction(raw);
        assertEquals("Locate promo code:\n- clear content\n- type 'FREEGIFT'\n- submit form", prepared);
    }

    @Test
    public void testMapPlaybookStepToPipelineStepReplay() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);

        final SessionData sessionData = new SessionData();
        sessionData.set("testVar", "World");
        final ExecutionEventBus eventBus = new ExecutionEventBus();

        final AiSession session = AiSession.mock(sessionData, registry, eventBus, executor);
        final ExecutionContext context = session.getExecutionContext();

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final ToolRegistry toolRegistry = new ToolRegistry();
        final AtomicBoolean toolExecuted = new AtomicBoolean(false);
        final AtomicReference<String> resolvedArg = new AtomicReference<>();
        toolRegistry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("test_tool", "Test Tool", JsonNodeFactory.instance.objectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext toolContext)
            {
                toolExecuted.set(true);
                resolvedArg.set(call.arguments().path("text").asText());
                return ToolResult.success(call.callId(), "Executed");
            }
        });
        context.getTransientData().put("KEY_TOOL_REGISTRY", toolRegistry);

        final PlaybookStep step = new PlaybookStep("Greet user");
        final ObjectNode args = JsonNodeFactory.instance.objectNode();
        args.put("text", "Hello ${testVar}!");
        step.setToolCalls(List.of(new ToolCall("call-1", "test_tool", args)));

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session, context);
        context.pushStep(pipelineStep);

        final StateMachineRunner runner = new StateMachineRunner(session);
        runner.run();

        assertTrue(toolExecuted.get(), "Recorded tool call should have executed via PlaybookToolReplayer");
        assertEquals("Hello World!", resolvedArg.get(), "Variables should have been resolved during replay");
        assertNull(mockProvider.getLastRequest(), "Zero LLM calls should occur during replay");
        assertEquals(PlaybookStepStatus.SUCCESS, step.getStatus(), "Step status should be SUCCESS");
    }

    private static String encodeToBase64(final BufferedImage image) throws IOException
    {
        try (final ByteArrayOutputStream baos = new ByteArrayOutputStream())
        {
            ImageIO.write(image, "png", baos);
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        }
    }

    /**
     * Verifies that composite playbook steps with sub-steps schedule their sub-steps sequentially
     * onto the runner pipeline and record individual durations, actions, and status in the preliminary report.
     */
    @Test
    public void testCompositeStepSequentiallySchedulesSubStepsWithDataFidelity() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);

        final SessionData sessionData = new SessionData();
        final ExecutionEventBus eventBus = new ExecutionEventBus();

        final AiSession session = AiSession.mock(sessionData, registry, eventBus, executor);
        final ExecutionContext context = session.getExecutionContext();

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final ToolRegistry toolRegistry = new ToolRegistry();
        final List<String> executedTools = new ArrayList<>();
        toolRegistry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("test_action", "Test Action", JsonNodeFactory.instance.objectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext toolContext)
            {
                executedTools.add(call.arguments().path("name").asText());
                return ToolResult.success(call.callId(), "OK");
            }
        });
        context.getTransientData().put("KEY_TOOL_REGISTRY", toolRegistry);

        final PlaybookStep parent = new PlaybookStep("Locate the first product card:");
        final PlaybookStep sub1 = new PlaybookStep("Hover over it");
        final ObjectNode args1 = JsonNodeFactory.instance.objectNode();
        args1.put("name", "hover");
        sub1.setToolCalls(List.of(new ToolCall("call-1", "test_action", args1)));
        sub1.getActions().add(new Action("hover", "#card", "Hover card"));

        final PlaybookStep sub2 = new PlaybookStep("Click add to cart");
        final ObjectNode args2 = JsonNodeFactory.instance.objectNode();
        args2.put("name", "click");
        sub2.setToolCalls(List.of(new ToolCall("call-2", "test_action", args2)));
        sub2.getActions().add(new Action("click", "#btn", "Click button"));

        parent.getSubSteps().add(sub1);
        parent.getSubSteps().add(sub2);
        sub1.setParent(parent);
        sub2.setParent(parent);

        final List<PlaybookStep> flatSteps = List.of(sub1, sub2);
        context.getTransientData().put("playbook.flatSteps", flatSteps);
        context.getTransientData().put("playbook.steps", List.of(parent));

        final Path tempDir = Files.createTempDirectory("substep-test-");
        final PreliminaryReportListener listener = new PreliminaryReportListener(tempDir, EnumSet.of(DiskReportFormat.JSON, DiskReportFormat.HTML), true);
        listener.getReport().setTestClass("CompositeStepTest");
        listener.getReport().setTestMethod("testDataFidelity");
        eventBus.registerListener(listener);

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(parent, session, context);
        context.pushStep(pipelineStep);

        final StateMachineRunner runner = new StateMachineRunner(session);
        runner.run();
        listener.flushReport();

        assertEquals(List.of("hover", "click"), executedTools, "Both sub-step tool actions must be executed in order");
        assertEquals(PlaybookStepStatus.SUCCESS, parent.getStatus());
        assertEquals(PlaybookStepStatus.SUCCESS, sub1.getStatus());
        assertEquals(PlaybookStepStatus.SUCCESS, sub2.getStatus());
        assertTrue(parent.getDurationMs() >= 0);
        assertTrue(sub1.getDurationMs() >= 0);
        assertTrue(sub2.getDurationMs() >= 0);

        final Path jsonPath = tempDir.resolve(listener.getLastBaseFileName() + ".json");
        assertTrue(Files.exists(jsonPath), "JSON report must exist");
        final JsonNode root = new ObjectMapper().readTree(Files.readString(jsonPath));
        final JsonNode parentNode = root.get("steps").get(0);
        assertEquals("SUCCESS", parentNode.get("status").asText());
        assertEquals(2, parentNode.get("subSteps").size());

        final JsonNode sub1Node = parentNode.get("subSteps").get(0);
        assertEquals("Hover over it", sub1Node.get("instruction").asText());
        assertEquals("SUCCESS", sub1Node.get("status").asText());
        assertEquals(1, sub1Node.get("actions").size());

        final JsonNode sub2Node = parentNode.get("subSteps").get(1);
        assertEquals("Click add to cart", sub2Node.get("instruction").asText());
        assertEquals("SUCCESS", sub2Node.get("status").asText());
        assertEquals(1, sub2Node.get("actions").size());

        final Path htmlPath = tempDir.resolve(listener.getLastBaseFileName() + ".html");
        assertTrue(Files.exists(htmlPath), "HTML report must exist");
        final String html = Files.readString(htmlPath);
        assertTrue(html.contains("substep-item-0-0"), "HTML report must contain sub-step 1 card");
        assertTrue(html.contains("substep-item-0-1"), "HTML report must contain sub-step 2 card");
        assertTrue(html.contains("2 sub-step(s)"), "Parent card must display sub-steps count");
    }

    @Test
    public void testLiveVisualStepRecordsScreenshotHashEvenWhenSemanticVerificationDisabled() throws Exception
    {
        final BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = img.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 200, 200);
        g.dispose();

        final String base64Png = encodeToBase64(img);
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SutAttachment screenshot = new SutAttachment("image/png", "shot.png", base64Png);
        final MockSutState visualState = new MockSutState("<html><body>Order summary</body></html>", List.of(screenshot), "hash-vis-live");
        executor.enqueueState(visualState);

        final MockLlmProvider mockProvider = new MockLlmProvider();
        final ObjectNode args = JsonNodeFactory.instance.objectNode();
        args.put("summary", "Visual check passed");
        final ToolCall completeCall = new ToolCall("call-1", "complete_step", args);
        mockProvider.addResponse(new LlmResponse("", new TokenUsage(100, 20, 120, 0), "mock-model", List.of(completeCall)));

        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);

        final SessionData sessionData = new SessionData();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final AiSession session = AiSession.mock(sessionData, registry, eventBus, executor);
        final ExecutionContext context = session.getExecutionContext();

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.FORCE_RECORDING);
        context.getTransientData().put("semanticVerification.enabled", false);

        final PlaybookStep visualStep = new PlaybookStep("Order summary box is on the right (visual)");

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(visualStep, session, context);
        pipelineStep.execute(context);
        while (context.hasSteps())
        {
            context.popStep().execute(context);
        }

        assertEquals(PlaybookStepStatus.SUCCESS, visualStep.getStatus());
        assertNotNull(visualStep.getScreenshotHash(), "Screenshot hash must be recorded during live execution even when semantic verification is disabled");
        assertFalse(visualStep.getActions().isEmpty(), "Visual baseline Action('NONE') must be recorded");
        assertEquals("NONE", visualStep.getActions().get(0).getType());
    }

    @Test
    public void testReplayVisualStepWithActionExecutesActionThenVerifiesPostActionVisualBaseline() throws Exception
    {
        final BufferedImage whiteImg = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g1 = whiteImg.createGraphics();
        g1.setColor(Color.WHITE);
        g1.fillRect(0, 0, 200, 200);
        g1.dispose();

        final BufferedImage blueImg = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g2 = blueImg.createGraphics();
        g2.setColor(Color.BLUE);
        g2.fillRect(0, 0, 200, 200);
        g2.dispose();

        final String whiteBase64 = encodeToBase64(whiteImg);
        final String blueBase64 = encodeToBase64(blueImg);

        // Recorded baseline hash is blue image (post-action)
        final String baselineHash = ScreenshotHasher.computeSsimMatrix(blueBase64);

        final MockTargetExecutor executor = new MockTargetExecutor();
        // Post-action state capture (blue)
        executor.enqueueState(new MockSutState("<html></html>", List.of(new SutAttachment("image/png", "post.png", blueBase64)), "hash-post"));

        final SessionData sessionData = new SessionData();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), eventBus, executor);
        final ExecutionContext context = session.getExecutionContext();

        final ToolRegistry toolRegistry = new ToolRegistry();
        final AtomicBoolean toolExecuted = new AtomicBoolean(false);
        toolRegistry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("scroll", "scrolls page", JsonNodeFactory.instance.objectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                toolExecuted.set(true);
                return ToolResult.success(call.callId(), "scrolled");
            }
        });

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put("KEY_TOOL_REGISTRY", toolRegistry);
        context.getTransientData().put("semanticVerification.enabled", false);

        final PlaybookStep visualStep = new PlaybookStep("Scroll down to view filter box (visual)");
        visualStep.setScreenshotHash(baselineHash);
        final ObjectNode scrollArgs = JsonNodeFactory.instance.objectNode();
        scrollArgs.put("direction", "down");
        visualStep.setToolCalls(List.of(new ToolCall("call-scroll-1", "scroll", scrollArgs)));

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(visualStep, session, context);
        pipelineStep.execute(context);
        while (context.hasSteps())
        {
            context.popStep().execute(context);
        }

        assertTrue(toolExecuted.get(), "Recorded scroll action must be executed during replay");
        assertEquals(PlaybookStepStatus.SUCCESS, visualStep.getStatus());
        assertNotNull(visualStep.getSsimScore());
        assertEquals(1.0, visualStep.getSsimScore(), 0.001);
    }

    @Test
    public void testReplayVisualStepWithActionThrowsDivergenceWhenPostActionVisualBaselineDiffers() throws Exception
    {
        final BufferedImage whiteImg = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g1 = whiteImg.createGraphics();
        g1.setColor(Color.WHITE);
        g1.fillRect(0, 0, 200, 200);
        g1.dispose();

        final BufferedImage blueImg = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g2 = blueImg.createGraphics();
        g2.setColor(Color.BLUE);
        g2.fillRect(0, 0, 200, 200);
        g2.dispose();

        final BufferedImage redImg = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g3 = redImg.createGraphics();
        g3.setColor(Color.RED);
        g3.fillRect(0, 0, 200, 200);
        g3.dispose();

        final String whiteBase64 = encodeToBase64(whiteImg);
        final String blueBase64 = encodeToBase64(blueImg);
        final String redBase64 = encodeToBase64(redImg);

        // Recorded baseline hash is blue image
        final String baselineHash = ScreenshotHasher.computeSsimMatrix(blueBase64);

        final MockTargetExecutor executor = new MockTargetExecutor();
        // Post-action state capture (red != blue)
        executor.enqueueState(new MockSutState("<html></html>", List.of(new SutAttachment("image/png", "post.png", redBase64)), "hash-post"));

        final SessionData sessionData = new SessionData();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), eventBus, executor);
        final ExecutionContext context = session.getExecutionContext();

        final ToolRegistry toolRegistry = new ToolRegistry();
        final AtomicBoolean toolExecuted = new AtomicBoolean(false);
        toolRegistry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("scroll", "scrolls page", JsonNodeFactory.instance.objectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                toolExecuted.set(true);
                return ToolResult.success(call.callId(), "scrolled");
            }
        });

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put("KEY_TOOL_REGISTRY", toolRegistry);
        context.getTransientData().put("semanticVerification.enabled", false);

        final PlaybookStep visualStep = new PlaybookStep("Scroll down to view filter box (visual)");
        visualStep.setScreenshotHash(baselineHash);
        final ObjectNode scrollArgs = JsonNodeFactory.instance.objectNode();
        scrollArgs.put("direction", "down");
        visualStep.setToolCalls(List.of(new ToolCall("call-scroll-1", "scroll", scrollArgs)));

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(visualStep, session, context);
        pipelineStep.execute(context);

        assertThrows(DivergenceException.class, () ->
        {
            while (context.hasSteps())
            {
                context.popStep().execute(context);
            }
        });

        assertTrue(toolExecuted.get(), "Recorded scroll action must have executed before post-action visual check");
        assertNotNull(visualStep.getSsimScore());
        assertTrue(visualStep.getSsimScore() < 0.99);
    }

    @Test
    public void testCompoundTurnGroupMapsToSingleStepWithMilestonesInLiveMode() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), eventBus, executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_RECORDING);

        final PlaybookStep parent = new PlaybookStep("Locate the promo code input field:");
        final PlaybookStep sub1 = new PlaybookStep("type '10p-off' into it");
        final PlaybookStep sub2 = new PlaybookStep("Submit the form");
        final PlaybookStep sub3 = new PlaybookStep("Verify that the order summary now shows a 'Discount' line item");
        parent.getSubSteps().addAll(List.of(sub1, sub2, sub3));

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(parent, session, context);
        pipelineStep.execute(context);

        @SuppressWarnings("unchecked")
        final List<String> milestones = (List<String>) context.getTransientData().get(ExecutionContext.KEY_INTERNAL_MILESTONES);
        assertNotNull(milestones, "Compound turn group must populate internal milestones");
        assertEquals(3, milestones.size());
        assertEquals("type '10p-off' into it", milestones.get(0));
        assertEquals("Submit the form", milestones.get(1));
        assertEquals("Verify that the order summary now shows a 'Discount' line item", milestones.get(2));

        final String activeInstruction = (String) context.getTransientData().get(ExecutionContext.KEY_CURRENT_INSTRUCTION);
        assertNotNull(activeInstruction);
        assertTrue(activeInstruction.contains("Locate the promo code input field:"));
        assertTrue(activeInstruction.contains("type '10p-off' into it"));
        assertTrue(activeInstruction.contains("Submit the form"));
    }

    @Test
    public void testFoldedBlockScalarStepMapsToSingleInstructionWithoutMilestones() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), eventBus, executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_RECORDING);

        final String foldedInstruction =
            "Verify the cart header is displayed. Verify the cart items section is displayed. Verify the product is displayed in the cart.";
        final PlaybookStep foldedStep = new PlaybookStep(foldedInstruction);

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(foldedStep, session, context);
        pipelineStep.execute(context);

        assertNull(
            context.getTransientData().get(ExecutionContext.KEY_INTERNAL_MILESTONES),
            "Folded scalar step must not set internal milestones");

        final String activeInstruction = (String) context.getTransientData().get(ExecutionContext.KEY_CURRENT_INSTRUCTION);
        assertNotNull(activeInstruction);
        assertEquals(foldedInstruction, activeInstruction);
    }

    @Test
    public void testIncludeStepUnrollsSubSteps() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), eventBus, executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_RECORDING);

        final PlaybookStep includeStep = new PlaybookStep("_include: login.yaml");
        final PlaybookStep child1 = new PlaybookStep("Enter username");
        final PlaybookStep child2 = new PlaybookStep("Enter password");
        includeStep.getSubSteps().addAll(List.of(child1, child2));

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(includeStep, session, context);
        pipelineStep.execute(context);

        // Include step schedules children + finishParent on the context stack (3 items)
        assertTrue(context.hasSteps());
        assertNull(context.getTransientData().get(ExecutionContext.KEY_INTERNAL_MILESTONES),
            "Include steps must unroll into sequential pipeline steps rather than compound milestones");
    }

    /**
     * Verifies that compound turn groups resolve currently available variables (e.g. testId from dataset)
     * while preserving uncaptured runtime variables (e.g. lineItemCount) without throwing UnresolvableVariableException.
     */
    @Test
    public void testCompoundTurnGroupWithRuntimeVariablesPreservesPlaceholdersWithoutFailing() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        sessionData.set("testId", "bad");
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), eventBus, executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_RECORDING);

        final PlaybookStep parent = new PlaybookStep("Locate the first product card:");
        final PlaybookStep sub1 = new PlaybookStep("Capture the cart line item count in 'lineItemCount'");
        final PlaybookStep sub2 = new PlaybookStep("When this string '${testId}' is not equal 'bad', click the size 'S'");
        final PlaybookStep sub3 = new PlaybookStep("Verify that the cart item count is higher than ${lineItemCount}.");
        parent.getSubSteps().addAll(List.of(sub1, sub2, sub3));

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(parent, session, context);
        pipelineStep.execute(context);

        @SuppressWarnings("unchecked")
        final List<String> milestones = (List<String>) context.getTransientData().get(ExecutionContext.KEY_INTERNAL_MILESTONES);
        assertNotNull(milestones, "Compound turn group must populate internal milestones");
        assertEquals(3, milestones.size());
        assertEquals("Capture the cart line item count in 'lineItemCount'", milestones.get(0));
        assertEquals("When this string 'bad' is not equal 'bad', click the size 'S'", milestones.get(1));
        assertEquals("Verify that the cart item count is higher than ${lineItemCount}.", milestones.get(2));

        final String activeInstruction = (String) context.getTransientData().get(ExecutionContext.KEY_CURRENT_INSTRUCTION);
        assertNotNull(activeInstruction);
        assertTrue(activeInstruction.contains("Locate the first product card:"));
        assertTrue(activeInstruction.contains("When this string 'bad' is not equal 'bad'"));
        assertTrue(activeInstruction.contains("${lineItemCount}"));
    }

    /**
     * Verifies that single leaf steps throw UnresolvableVariableException when a required variable is missing,
     * and resolve cleanly once the runtime variable has been populated into session data.
     */
    @Test
    public void testLeafStepWithMissingRuntimeVariableFailsStrictly() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        sessionData.set("scope", "cart");
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), eventBus, executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_RECORDING);

        final PlaybookStep leaf = new PlaybookStep("Verify that the ${scope} item count is higher than ${lineItemCount}.");

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(leaf, session, context);
        assertThrows(UnresolvableVariableException.class, () -> pipelineStep.execute(context));

        // Once the on-the-fly runtime variable is populated, execution succeeds
        sessionData.set("lineItemCount", "5");
        pipelineStep.execute(context);

        final String activeInstruction = (String) context.getTransientData().get(ExecutionContext.KEY_CURRENT_INSTRUCTION);
        assertNotNull(activeInstruction);
        assertEquals("Verify that the cart item count is higher than 5.", activeInstruction);
    }

    @Test
    public void testCompoundTurnGroupUnrollsSubStepsInReplayMode() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), eventBus, executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PlaybookStep parent = new PlaybookStep("Locate the first product card:");
        parent.setToolCalls(List.of(
            new ToolCall("c1", "hover", JsonNodeFactory.instance.objectNode()),
            new ToolCall("c2", "click", JsonNodeFactory.instance.objectNode())
        ));
        final PlaybookStep sub1 = new PlaybookStep("Hover over it");
        sub1.setToolCalls(List.of(new ToolCall("c1", "hover", JsonNodeFactory.instance.objectNode())));
        final PlaybookStep sub2 = new PlaybookStep("Click it");
        sub2.setToolCalls(List.of(new ToolCall("c2", "click", JsonNodeFactory.instance.objectNode())));
        parent.getSubSteps().addAll(List.of(sub1, sub2));

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(parent, session, context);
        pipelineStep.execute(context);

        assertTrue(context.hasSteps());
    }

    /**
     * Verifies that partitionToolCallsAndActions maps calls sequentially to matching sub-steps
     * without cloning the entire call list to each child when the tool count is asymmetric
     * (e.g. when conditional branches are skipped).
     */
    @Test
    public void testPartitionToolCallsAndActionsAsymmetricMatching()
    {
        final PlaybookStep sub1 = new PlaybookStep("Capture the cart line item count in 'lineItemCount'");
        final PlaybookStep sub2 = new PlaybookStep("Hover over the product card");
        final PlaybookStep sub3 = new PlaybookStep("Click the 'Add to Cart' button");
        final PlaybookStep sub4 = new PlaybookStep("When this string 'bad' is not equal 'bad', click the size 'S'");
        final PlaybookStep sub5 = new PlaybookStep("Verify that the cart item count is higher than ${lineItemCount}.");

        final List<PlaybookStep> subSteps = List.of(sub1, sub2, sub3, sub4, sub5);

        final ToolCall call1 = new ToolCall("1", "browser_store", JsonNodeFactory.instance.objectNode());
        final ToolCall call2 = new ToolCall("2", "browser_hover", JsonNodeFactory.instance.objectNode());
        final ToolCall call3 = new ToolCall("3", "browser_click", JsonNodeFactory.instance.objectNode());
        final ToolCall call4 = new ToolCall("4", "browser_assert_text", JsonNodeFactory.instance.objectNode());

        final Action act1 = new Action("STORE", "#badge", List.of("lineItemCount"), "Store count", "", false);
        final Action act2 = new Action("HOVER", "#card", List.of(), "Hover card", "", false);
        final Action act3 = new Action("CLICK", "#add-btn", List.of(), "Click Add", "", false);
        final Action act4 = new Action("ASSERT_TEXT", "#badge", List.of("1"), "Assert text", "", false);

        AgentToolLoopStep.partitionToolCallsAndActions(subSteps, List.of(call1, call2, call3, call4), List.of(act1, act2, act3, act4));

        assertEquals(1, sub1.getToolCalls().size());
        assertEquals("browser_store", sub1.getToolCalls().get(0).toolName());
        assertEquals(1, sub1.getActions().size());

        assertEquals(1, sub2.getToolCalls().size());
        assertEquals("browser_hover", sub2.getToolCalls().get(0).toolName());
        assertEquals(1, sub2.getActions().size());

        assertEquals(1, sub3.getToolCalls().size());
        assertEquals("browser_click", sub3.getToolCalls().get(0).toolName());
        assertEquals(1, sub3.getActions().size());

        // Substep 4 was skipped (conditional 'bad' != 'bad' is false)
        assertTrue(sub4.getToolCalls().isEmpty(), "Skipped conditional sub-step must not receive tool calls");
        assertTrue(sub4.getActions().isEmpty(), "Skipped conditional sub-step must not receive actions");

        assertEquals(1, sub5.getToolCalls().size());
        assertEquals("browser_assert_text", sub5.getToolCalls().get(0).toolName());
        assertEquals(1, sub5.getActions().size());

        // Verify action attribution to sub-steps
        assertEquals(0, act1.getSubStepIndex());
        assertEquals("Capture the cart line item count in 'lineItemCount'", act1.getSubStepInstruction());
        assertEquals(1, act2.getSubStepIndex());
        assertEquals("Hover over the product card", act2.getSubStepInstruction());
        assertEquals(2, act3.getSubStepIndex());
        assertEquals("Click the 'Add to Cart' button", act3.getSubStepInstruction());
        assertEquals(4, act4.getSubStepIndex());
        assertEquals("Verify that the cart item count is higher than ${lineItemCount}.", act4.getSubStepInstruction());
    }

    /**
     * Verifies that partitionToolCallsAndActions can partition actions sequentially when
     * tool calls list is empty (e.g. from replay or non-tool runs).
     */
    @Test
    public void testPartitionToolCallsAndActionsWithoutToolCalls()
    {
        final PlaybookStep sub1 = new PlaybookStep("Open search field");
        final PlaybookStep sub2 = new PlaybookStep("Type query into search field");
        final List<PlaybookStep> subSteps = List.of(sub1, sub2);

        final Action act1 = new Action("CLICK", "#search-btn", List.of(), "Click search", "", false);
        final Action act2 = new Action("TYPE", "#search-input", List.of("shoes"), "Type query", "", false);

        AgentToolLoopStep.partitionToolCallsAndActions(subSteps, Collections.emptyList(), List.of(act1, act2));

        assertEquals(1, sub1.getActions().size());
        assertEquals(act1, sub1.getActions().get(0));
        assertEquals(0, act1.getSubStepIndex());
        assertEquals("Open search field", act1.getSubStepInstruction());

        assertEquals(1, sub2.getActions().size());
        assertEquals(act2, sub2.getActions().get(0));
        assertEquals(1, act2.getSubStepIndex());
        assertEquals("Type query into search field", act2.getSubStepInstruction());
    }

    /**
     * Verifies that ExecuteActionsStep auto-heals corrupted legacy recordings during replay
     * where every sub-step received a cloned copy of all parent tool calls.
     */
    @Test
    public void testAutoHealsCorruptedClonedToolCallsInReplayMode() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), eventBus, executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PlaybookStep parent = new PlaybookStep("Locate the first product card:");
        final ToolCall callHover = new ToolCall("c1", "hover", JsonNodeFactory.instance.objectNode());
        final ToolCall callClick = new ToolCall("c2", "click", JsonNodeFactory.instance.objectNode());
        parent.setToolCalls(List.of(callHover, callClick));

        final PlaybookStep sub1 = new PlaybookStep("Hover over it");
        // Corrupted recording: sub1 has both parent tool calls cloned
        sub1.setToolCalls(new ArrayList<>(List.of(callHover, callClick)));

        final PlaybookStep sub2 = new PlaybookStep("Click it");
        // Corrupted recording: sub2 also has both parent tool calls cloned
        sub2.setToolCalls(new ArrayList<>(List.of(callHover, callClick)));

        parent.getSubSteps().addAll(List.of(sub1, sub2));

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(parent, session, context);
        pipelineStep.execute(context);

        // Auto-healing should have partitioned tool calls across sub-steps so each has only 1 call
        assertEquals(1, sub1.getToolCalls().size());
        assertEquals("hover", sub1.getToolCalls().get(0).toolName());
        assertEquals(1, sub2.getToolCalls().size());
        assertEquals("click", sub2.getToolCalls().get(0).toolName());
    }

    /**
     * Verifies that in REPLAY_STRICT mode, unrolled child sub-steps of a compound parent
     * that have 0 tool calls (due to action coalescing into sibling sub-steps) complete
     * cleanly as coalesced steps without throwing ConclusiveFailureException.
     */
    @Test
    public void testReplayStrictAllowsCoalescedSubStepsWithZeroToolCalls() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), eventBus, executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final ToolRegistry registry = new ToolRegistry();
        registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_action", "Mock action", JsonNodeFactory.instance.objectNode());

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
        context.getTransientData().put("KEY_TOOL_REGISTRY", registry);

        final PlaybookStep parent = new PlaybookStep("Locate promo input:");
        final ToolCall mockCall = new ToolCall("c1", "mock_action", JsonNodeFactory.instance.objectNode().put("param", "val"));
        parent.setToolCalls(List.of(mockCall));

        final PlaybookStep sub1 = new PlaybookStep("Clear and type code");
        sub1.setParent(parent);
        sub1.setToolCalls(List.of(mockCall));
        sub1.setStatus(PlaybookStepStatus.SUCCESS);

        final PlaybookStep sub2 = new PlaybookStep("Verify input filled");
        sub2.setParent(parent);
        // Coalesced sub-step: 0 tool calls recorded
        sub2.setToolCalls(Collections.emptyList());

        parent.getSubSteps().addAll(List.of(sub1, sub2));

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(parent, session, context);
        pipelineStep.execute(context);

        // Drain pushed child pipeline steps and finishParent
        while (context.hasSteps())
        {
            context.popStep().execute(context);
        }

        // Sub-step 2 had 0 tool calls, but since it is a child of a compound parent, it should not fail in REPLAY_STRICT!
        assertEquals(PlaybookStepStatus.SUCCESS, sub1.getStatus());
        assertEquals(PlaybookStepStatus.SUCCESS, sub2.getStatus());
        assertEquals(PlaybookStepStatus.SUCCESS, parent.getStatus());
    }

    /**
     * Verifies that ExecutionContext.KEY_TOTAL_REPLAYS is properly incremented upon successful step replay.
     */
    @Test
    public void testReplayedStepCountIncrementedOnReplay() throws Exception
    {
        final ExecutionContext context = new ExecutionContext(new SessionData());
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put(ExecutionContext.KEY_TOTAL_REPLAYS, 0);

        final ToolRegistry registry = new ToolRegistry();
        registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("mock_action", "Mock action", JsonNodeFactory.instance.objectNode());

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
        context.getTransientData().put("KEY_TOOL_REGISTRY", registry);

        final PlaybookStep step = new PlaybookStep("Click button");
        final ToolCall mockCall = new ToolCall("c1", "mock_action", JsonNodeFactory.instance.objectNode().put("param", "val"));
        step.setToolCalls(List.of(mockCall));

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, null, context);
        pipelineStep.execute(context);

        while (context.hasSteps())
        {
            context.popStep().execute(context);
        }

        assertEquals(PlaybookStepStatus.SUCCESS, step.getStatus());
        assertEquals(1, context.getTransientData().get(ExecutionContext.KEY_TOTAL_REPLAYS));
    }

    /**
     * Verifies that in REPLAY_STRICT mode, executing a routine non-visual step bypasses
     * both pre-action STANDARD DOM capture and post-action VISUAL screenshot capture.
     */
    @Test
    public void testReplayStrictNonVisualStepBypassesStateCapture() throws Exception
    {
        final ExecutionContext context = new ExecutionContext(new SessionData());
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final AtomicInteger captureCalls = new AtomicInteger(0);
        final MockTargetExecutor delegate = new MockTargetExecutor();
        final TargetExecutor executor = new TargetExecutor()
        {
            @Override
            public SutState captureState(final ContextLevel level) throws IOException
            {
                captureCalls.incrementAndGet();
                return delegate.captureState(level);
            }

            @Override
            public SutState captureState(final ContextLevel level, final boolean isFullPage) throws IOException
            {
                captureCalls.incrementAndGet();
                return delegate.captureState(level, isFullPage);
            }

            @Override
            public void execute(final Action action) throws IOException
            {
                delegate.execute(action);
            }

            @Override
            public Set<ActionDefinition> getSupportedActions()
            {
                return delegate.getSupportedActions();
            }
        };
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final ToolRegistry registry = new ToolRegistry();
        registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("click_button", "Click button", JsonNodeFactory.instance.objectNode());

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
        context.getTransientData().put("KEY_TOOL_REGISTRY", registry);

        final PlaybookStep step = new PlaybookStep("Click login button");
        step.setToolCalls(List.of(new ToolCall("c1", "click_button", JsonNodeFactory.instance.objectNode())));

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, null, context);
        pipelineStep.execute(context);

        while (context.hasSteps())
        {
            context.popStep().execute(context);
        }

        assertEquals(PlaybookStepStatus.SUCCESS, step.getStatus());
        assertEquals(0, captureCalls.get(), "Lean state capture must bypass captureState on non-visual steps in REPLAY_STRICT mode");
    }

    /**
     * Verifies that in REPLAY_STRICT mode, executing a visual verification step
     * still captures post-action visual state for baseline validation.
     */
    @Test
    public void testReplayStrictVisualStepCapturesVisualState() throws Exception
    {
        final ExecutionContext context = new ExecutionContext(new SessionData());
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final AtomicInteger captureCalls = new AtomicInteger(0);
        final MockTargetExecutor delegate = new MockTargetExecutor();
        final TargetExecutor executor = new TargetExecutor()
        {
            @Override
            public SutState captureState(final ContextLevel level) throws IOException
            {
                captureCalls.incrementAndGet();
                return delegate.captureState(level);
            }

            @Override
            public SutState captureState(final ContextLevel level, final boolean isFullPage) throws IOException
            {
                captureCalls.incrementAndGet();
                return delegate.captureState(level, isFullPage);
            }

            @Override
            public void execute(final Action action) throws IOException
            {
                delegate.execute(action);
            }

            @Override
            public Set<ActionDefinition> getSupportedActions()
            {
                return delegate.getSupportedActions();
            }
        };
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final ToolRegistry registry = new ToolRegistry();
        registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("assert_visual", "Assert visual", JsonNodeFactory.instance.objectNode());

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Visual OK");
            }
        });
        context.getTransientData().put("KEY_TOOL_REGISTRY", registry);

        final BufferedImage img = new BufferedImage(50, 50, BufferedImage.TYPE_INT_RGB);
        final String imgBase64 = encodeToBase64(img);
        final String hash = ScreenshotHasher.computeSsimMatrix(imgBase64);

        final PlaybookStep step = new PlaybookStep("Verify logo banner (visual)");
        step.setScreenshotHash(hash);
        step.setToolCalls(List.of(new ToolCall("c1", "assert_visual", JsonNodeFactory.instance.objectNode())));

        delegate.enqueueState(new MockSutState("<html></html>", List.of(new SutAttachment("image/png", "img.png", imgBase64)), "hash-img"));

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, null, context);
        pipelineStep.execute(context);

        while (context.hasSteps())
        {
            context.popStep().execute(context);
        }

        assertEquals(PlaybookStepStatus.SUCCESS, step.getStatus());
        assertTrue(captureCalls.get() > 0, "Visual steps must capture visual state in REPLAY_STRICT mode");
    }

    /**
     * Verifies that a leaf step with an unresolvable variable throws UnresolvableVariableException,
     * failing immediately before visual baseline gating or action replay, while preserving
     * the original template string on the PlaybookStep.
     */
    @Test
    public void testLeafStepWithUnresolvableVariableThrowsExceptionAndPreservesTemplate()
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PlaybookStep step = new PlaybookStep("Verify cart header is ${cartName}");

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session, context);

        final UnresolvableVariableException ex = assertThrows(UnresolvableVariableException.class, () ->
        {
            pipelineStep.execute(context);
        });

        assertEquals("cartName", ex.getVariableName());
        assertEquals("Verify cart header is ${cartName}", step.getInstruction(),
            "Original template on PlaybookStep must remain immutable");
    }

    /**
     * Verifies that an unresolvable variable on a visual step throws UnresolvableVariableException
     * rather than falsely bypassing execution due to a matching screenshot hash.
     */
    @Test
    public void testLeafStepWithUnresolvableVariableFailsBeforeVisualBaselineGating() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();

        final BufferedImage img = new BufferedImage(50, 50, BufferedImage.TYPE_INT_RGB);
        final String imgBase64 = encodeToBase64(img);
        final String hash = ScreenshotHasher.computeSsimMatrix(imgBase64);

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        executor.enqueueState(new MockSutState("<html></html>", List.of(new SutAttachment("image/png", "img.png", imgBase64)), "hash-img"));

        final PlaybookStep step = new PlaybookStep("The cart headline says ${cartName} (visual)");
        step.setScreenshotHash(hash);

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session, context);

        final UnresolvableVariableException ex = assertThrows(UnresolvableVariableException.class, () ->
        {
            pipelineStep.execute(context);
        });

        assertEquals("cartName", ex.getVariableName());
    }

    /**
     * Verifies that dynamically captured runtime variables resolve cleanly during step execution,
     * populating ExecutionContext.KEY_CURRENT_INSTRUCTION while keeping the step template pristine.
     */
    @Test
    public void testLeafStepResolvesDynamicallySetSessionVariableCleanly() throws PipelineException
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        sessionData.set("orderId", "V-12345-US");

        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PlaybookStep step = new PlaybookStep("Verify order ${orderId} is confirmed");
        step.setStatus(PlaybookStepStatus.SUCCESS);

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session, context);
        pipelineStep.execute(context);

        assertEquals("Verify order V-12345-US is confirmed", context.getTransientData().get(ExecutionContext.KEY_CURRENT_INSTRUCTION));
        assertEquals("Verify order ${orderId} is confirmed", step.getInstruction(),
            "Original template on PlaybookStep must remain immutable");
    }

    /**
     * Verifies that the exact same PlaybookStep instance executed across sequential dataset iterations
     * preserves template immutability and isolates resolved instructions without cross-contamination.
     */
    @Test
    public void testMultiDataSetSequentialExecutionPreservesTemplateIsolation() throws PipelineException
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final PlaybookStep step = new PlaybookStep("Add ${product} to cart");

        // Iteration 1: product = Shoes
        final SessionData sessionData1 = new SessionData();
        sessionData1.set("product", "Shoes");
        final AiSession session1 = AiSession.mock(sessionData1, new LlmRegistry(), new ExecutionEventBus(), executor);
        final ExecutionContext context1 = session1.getExecutionContext();
        context1.getTransientData().put(ExecutionContext.KEY_SESSION, session1);
        context1.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context1.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PipelineStep pipelineStep1 = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session1, context1);
        pipelineStep1.execute(context1);

        assertEquals("Add Shoes to cart", context1.getTransientData().get(ExecutionContext.KEY_CURRENT_INSTRUCTION));
        assertEquals("Add ${product} to cart", step.getInstruction(),
            "Template on PlaybookStep must remain unmodified after iteration 1");

        // Iteration 2: product = Hat
        final SessionData sessionData2 = new SessionData();
        sessionData2.set("product", "Hat");
        final AiSession session2 = AiSession.mock(sessionData2, new LlmRegistry(), new ExecutionEventBus(), executor);
        final ExecutionContext context2 = session2.getExecutionContext();
        context2.getTransientData().put(ExecutionContext.KEY_SESSION, session2);
        context2.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context2.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PipelineStep pipelineStep2 = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session2, context2);
        pipelineStep2.execute(context2);

        assertEquals("Add Hat to cart", context2.getTransientData().get(ExecutionContext.KEY_CURRENT_INSTRUCTION));
        assertEquals("Add ${product} to cart", step.getInstruction(),
            "Template on PlaybookStep must remain unmodified after iteration 2");
    }

    /**
     * Verifies that when a parent step with recorded sub-steps is unrolled in replay mode,
     * child 1 executes and child 2 containing an unresolvable variable fails strictly with UnresolvableVariableException.
     */
    @Test
    public void testUnrolledSubStepWithUnresolvableVariableFailsStrictlyOnChild()
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        sessionData.set("scope", "cart");

        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final ToolRegistry toolRegistry = new ToolRegistry();
        final AtomicBoolean toolExecuted = new AtomicBoolean(false);
        toolRegistry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("open", "opens", JsonNodeFactory.instance.objectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                toolExecuted.set(true);
                return ToolResult.success(call.callId(), "ok");
            }
        });
        context.getTransientData().put("KEY_TOOL_REGISTRY", toolRegistry);

        final PlaybookStep parent = new PlaybookStep("Perform checkout steps:");
        final PlaybookStep child1 = new PlaybookStep("Open ${scope} view");
        child1.setToolCalls(List.of(new ToolCall("call_1", "open", JsonNodeFactory.instance.objectNode())));
        final PlaybookStep child2 = new PlaybookStep("Verify headline ${unmappedHeadline}");
        child2.setToolCalls(List.of(new ToolCall("call_2", "open", JsonNodeFactory.instance.objectNode())));
        parent.getSubSteps().addAll(List.of(child1, child2));

        context.getTransientData().put("playbook.steps", List.of(parent));
        context.pushStep(ExecuteActionsStep.mapPlaybookStepToPipelineStep(parent, session, context));

        final StateMachineRunner runner = new StateMachineRunner(session);
        final UnresolvableVariableException ex = assertThrows(UnresolvableVariableException.class, () -> runner.run());

        assertEquals("unmappedHeadline", ex.getVariableName());
        assertTrue(toolExecuted.get(), "Child 1 tool call must execute before child 2 fails");
        assertEquals(PlaybookStepStatus.FAILED, child2.getStatus(), "Child 2 must be marked FAILED");
    }

    /**
     * Verifies that StateMachineRunner propagates UnresolvableVariableException directly
     * and marks the playbook step status as FAILED.
     */
    @Test
    public void testStateMachineRunnerFailsConclusivelyOnUnresolvableVariable()
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PlaybookStep step = new PlaybookStep("Verify headline ${missingHeadline}");
        context.getTransientData().put("playbook.steps", List.of(step));
        context.pushStep(ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session, context));

        final StateMachineRunner runner = new StateMachineRunner(session);
        final UnresolvableVariableException ex = assertThrows(UnresolvableVariableException.class, () -> runner.run());

        assertEquals("missingHeadline", ex.getVariableName());
        assertEquals(PlaybookStepStatus.FAILED, step.getStatus(),
            "Failing step status must be set to FAILED");
    }

    @Test
    public void testInteractiveModePausesBeforeActionExecutionInPipeline() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final InteractiveConsoleEngine consoleEngine = new InteractiveConsoleEngine("test-run-interactive-1");
        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), eventBus, executor);
        final InteractiveConsoleListener listener = new InteractiveConsoleListener(consoleEngine, session, true);
        eventBus.registerListener(listener);

        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PlaybookStep step = new PlaybookStep("Interactive step instruction");
        step.setStatus(PlaybookStepStatus.SUCCESS);
        context.getTransientData().put("playbook.steps", List.of(step));
        context.getTransientData().put("playbook.flatSteps", List.of(step));

        final Thread t = new Thread(() -> {
            try
            {
                int attempts = 0;
                while (consoleEngine.getCurrentPauseId() == null && attempts < 50)
                {
                    Thread.sleep(50);
                    attempts++;
                }
                final JsonObject runAction = new JsonObject();
                runAction.addProperty("runId", consoleEngine.getRunId());
                runAction.addProperty("pauseId", consoleEngine.getCurrentPauseId());
                runAction.addProperty("action", "RUN");
                consoleEngine.submitAction(runAction);
            }
            catch (final Exception ignored)
            {
            }
        });
        t.setDaemon(true);
        t.start();

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session, context);
        pipelineStep.execute(context);

        assertNotNull(consoleEngine.getCurrentStateJson());
        assertTrue(consoleEngine.getCurrentStateJson().contains("Interactive step instruction"));
    }

    @Test
    public void testInteractiveModePromptEditUpdatesInstructionAndReEvaluatesInPipeline() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final InteractiveConsoleEngine consoleEngine = new InteractiveConsoleEngine("test-run-interactive-2");
        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), eventBus, executor);
        final InteractiveConsoleListener listener = new InteractiveConsoleListener(consoleEngine, session, true);
        eventBus.registerListener(listener);

        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final PlaybookStep step = new PlaybookStep("Initial instruction before user edit");
        step.setStatus(PlaybookStepStatus.SUCCESS);
        context.getTransientData().put("playbook.steps", List.of(step));
        context.getTransientData().put("playbook.flatSteps", List.of(step));

        final Thread t = new Thread(() -> {
            try
            {
                int attempts = 0;
                while (consoleEngine.getCurrentPauseId() == null && attempts < 50)
                {
                    Thread.sleep(50);
                    attempts++;
                }
                final JsonObject editAction = new JsonObject();
                editAction.addProperty("runId", consoleEngine.getRunId());
                editAction.addProperty("pauseId", consoleEngine.getCurrentPauseId());
                editAction.addProperty("action", "EDIT");
                editAction.addProperty("instruction", "Edited prompt by user");
                consoleEngine.submitAction(editAction);
            }
            catch (final Exception ignored)
            {
            }
        });
        t.setDaemon(true);
        t.start();

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session, context);
        pipelineStep.execute(context);

        assertEquals("Edited prompt by user", step.getInstruction());
        assertEquals("Edited prompt by user", context.getTransientData().get(ExecutionContext.KEY_CURRENT_INSTRUCTION));
        assertTrue(step.isNoReplay());
        assertNull(step.getRecordedStatus());
        assertNull(step.getScreenshotHash());
        assertEquals(Boolean.TRUE, context.getTransientData().get("KEY_CURRENT_STEP_NO_REPLAY"));
        assertEquals(Boolean.TRUE, context.getTransientData().get(ExecutionContext.KEY_IS_HEALED_STEP));
    }

    @Test
    public void testInteractiveModeCurrentStepEditDispatchesAgentToolLoopAndInvalidatesReplay() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final InteractiveConsoleEngine consoleEngine = new InteractiveConsoleEngine("test-run-interactive-edit-replay");
        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), eventBus, executor);
        final InteractiveConsoleListener listener = new InteractiveConsoleListener(consoleEngine, session, true);
        eventBus.registerListener(listener);

        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_WITH_HEALING);

        final PlaybookStep step = new PlaybookStep("Initial instruction before user edit");
        step.setStatus(PlaybookStepStatus.SUCCESS);
        step.setRecordedStatus(PlaybookStepStatus.SUCCESS);
        step.setScreenshotHash("hash-initial-123");
        step.setToolCalls(List.of(new ToolCall("call-1", "browser_click", new ObjectMapper().createObjectNode())));
        context.getTransientData().put("playbook.steps", List.of(step));
        context.getTransientData().put("playbook.flatSteps", List.of(step));

        final Thread t = new Thread(() -> {
            try
            {
                int attempts = 0;
                while (consoleEngine.getCurrentPauseId() == null && attempts < 50)
                {
                    Thread.sleep(50);
                    attempts++;
                }
                final JsonObject editAction = new JsonObject();
                editAction.addProperty("runId", consoleEngine.getRunId());
                editAction.addProperty("pauseId", consoleEngine.getCurrentPauseId());
                editAction.addProperty("action", "EDIT");
                editAction.addProperty("instruction", "Newly edited instruction");
                editAction.addProperty("isCurrentStep", true);
                consoleEngine.submitAction(editAction);
            }
            catch (final Exception ignored)
            {
            }
        });
        t.setDaemon(true);
        t.start();

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session, context);
        pipelineStep.execute(context);

        assertEquals("Newly edited instruction", step.getInstruction());
        assertTrue(step.isNoReplay());
        assertNull(step.getRecordedStatus());
        assertNull(step.getScreenshotHash());
        assertEquals(Boolean.TRUE, context.getTransientData().get("KEY_CURRENT_STEP_NO_REPLAY"));
        assertEquals(Boolean.TRUE, context.getTransientData().get(ExecutionContext.KEY_IS_HEALED_STEP));
    }

    @Test
    public void testHealedStepFlagDoesNotLeakToSubsequentReplaySteps() throws Exception
    {
        final SessionData sessionData = new SessionData(Collections.emptyMap());
        final AiSession session = AiSession.mock(
                ExecutionMode.REPLAY_WITH_HEALING,
                sessionData,
                new LlmRegistry(),
                new ExecutionEventBus(),
                (TargetExecutor) null);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_WITH_HEALING);

        // Step 1: simulated healed step
        final PlaybookStep step1 = new PlaybookStep("Step 1 with healing");
        step1.setStatus(PlaybookStepStatus.RUNNING);
        final PipelineStep pipelineStep1 = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step1, session, context);
        pipelineStep1.execute(context);

        // Simulate online healing triggering and marking the transient flag
        context.getTransientData().put(ExecutionContext.KEY_IS_HEALED_STEP, true);

        // Drain pipeline steps for step 1 (executing TryCatch and step end hook)
        while (context.hasSteps())
        {
            context.popStep().execute(context);
        }

        assertEquals(PlaybookStepStatus.HEALED, step1.getStatus(), "Step 1 should be marked HEALED");
        assertFalse(context.getTransientData().containsKey(ExecutionContext.KEY_IS_HEALED_STEP),
                "KEY_IS_HEALED_STEP must be removed after step 1 end hook");

        // Step 2: normal recorded replay step
        final PlaybookStep step2 = new PlaybookStep("Step 2 normal replay");
        step2.setStatus(PlaybookStepStatus.SUCCESS);
        final PipelineStep pipelineStep2 = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step2, session, context);
        pipelineStep2.execute(context);

        assertFalse(context.getTransientData().containsKey(ExecutionContext.KEY_IS_HEALED_STEP),
                "KEY_IS_HEALED_STEP must not be present when step 2 starts");

        // Drain pipeline steps for step 2
        while (context.hasSteps())
        {
            context.popStep().execute(context);
        }

        assertEquals(PlaybookStepStatus.SUCCESS, step2.getStatus(), "Step 2 should remain SUCCESS, not falsely marked HEALED");
        assertFalse(context.getTransientData().containsKey(ExecutionContext.KEY_IS_HEALED_STEP),
                "KEY_IS_HEALED_STEP must remain absent from transient data");
    }

    @Test
    public void testOfflineReplayHealedStepPreservedThroughPipelineAndDispatchesHealedEvent() throws Exception
    {
        final SessionData sessionData = new SessionData(Collections.emptyMap());
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final List<StepFinishedEvent> finishedEvents = new ArrayList<>();
        eventBus.registerListener(event ->
        {
            if (event instanceof StepFinishedEvent sfe)
            {
                finishedEvents.add(sfe);
            }
        });

        final MockTargetExecutor executor = new MockTargetExecutor();
        final AiSession session = AiSession.mock(
                ExecutionMode.REPLAY_WITH_HEALING,
                sessionData,
                new LlmRegistry(),
                eventBus,
                executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_WITH_HEALING);

        final PlaybookStep step = new PlaybookStep("Healed step during offline replay");
        final ToolRegistry toolRegistry = new ToolRegistry();
        final ObjectNode schema = JsonNodeFactory.instance.objectNode().put("type", "object");
        toolRegistry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("test_tool", "Test tool", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                // Simulate PlaybookToolReplayer marking the step as HEALED during offline replay
                step.setStatus(PlaybookStepStatus.HEALED);
                return ToolResult.success(call.callId(), "ok");
            }
        });
        context.getTransientData().put("KEY_TOOL_REGISTRY", toolRegistry);

        final ObjectNode args = JsonNodeFactory.instance.objectNode();
        step.addToolCall(new ToolCall("call-1", "test_tool", args));

        // Step mapped to pipeline step
        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session, context);
        pipelineStep.execute(context);

        // Drain pipeline steps (TryCatch and step end hook)
        while (context.hasSteps())
        {
            context.popStep().execute(context);
        }

        assertEquals(PlaybookStepStatus.HEALED, step.getStatus(), "Offline healed step must retain HEALED status");
        assertEquals(PlaybookStep.CURRENT_SCHEMA_VERSION, step.getSchemaVersion(), "Schema version must be updated on healed step");
        assertEquals(1, finishedEvents.size(), "One StepFinishedEvent must be dispatched");
        assertEquals(PlaybookStepStatus.HEALED, finishedEvents.get(0).getStatus(), "StepFinishedEvent status must be HEALED");
    }

    @Test
    public void testReplayWithHealingFailsConclusivelyOnAssertionFailureWithoutEscalatingToAgentLoop() throws Exception
    {
        final SessionData sessionData = new SessionData(Collections.emptyMap());
        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry llmRegistry = new LlmRegistry();
        llmRegistry.setDefaultProvider(mockProvider);

        final AiSession session = AiSession.mock(
                ExecutionMode.REPLAY_WITH_HEALING,
                sessionData,
                llmRegistry,
                new ExecutionEventBus(),
                executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_WITH_HEALING);

        // Register custom mock assert_text tool in ToolRegistry
        final ToolRegistry toolRegistry = new ToolRegistry();
        final ObjectNode schema = JsonNodeFactory.instance.objectNode().put("type", "object");
        toolRegistry.register(new AiTool()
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
                throw new AssertionError("Price mismatch: expected $35.00 but found $40.00");
            }
        });
        context.getTransientData().put("KEY_TOOL_REGISTRY", toolRegistry);

        final PlaybookStep assertionStep = new PlaybookStep("Assert subtotal is 35.00");
        final ObjectNode args = JsonNodeFactory.instance.objectNode().put("target", "#subtotal").put("expectedText", "35.00");
        assertionStep.addToolCall(new ToolCall("call-assert", "assert_text", args));

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(assertionStep, session, context);

        // Executing the step pipeline must conclusively fail with ConclusiveFailureException
        // and NOT throw HealingRequiredException or launch AgentToolLoopStep.
        final ConclusiveFailureException ex = assertThrows(ConclusiveFailureException.class, () ->
        {
            pipelineStep.execute(context);
            while (context.hasSteps())
            {
                context.popStep().execute(context);
            }
        });

        assertTrue(ex.getMessage().contains("Assertion failed during replay") || ex.getMessage().contains("Price mismatch"));
        assertNull(mockProvider.getLastRequest(), "LLM must NEVER be invoked to heal or overwrite an assertion oracle");
        assertFalse(context.getTransientData().containsKey(ExecutionContext.KEY_IS_HEALED_STEP));
    }

    @Test
    public void testReplayWithHealingEscalatesActionFailureToAgentLoop() throws Exception
    {
        final SessionData sessionData = new SessionData(Collections.emptyMap());
        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry llmRegistry = new LlmRegistry();
        llmRegistry.setDefaultProvider(mockProvider);

        final AiSession session = AiSession.mock(
                ExecutionMode.REPLAY_WITH_HEALING,
                sessionData,
                llmRegistry,
                new ExecutionEventBus(),
                executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_WITH_HEALING);

        // Register custom mock click tool that fails because the button moved
        final ToolRegistry toolRegistry = new ToolRegistry();
        final ObjectNode schema = JsonNodeFactory.instance.objectNode().put("type", "object");
        toolRegistry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("click", "Clicks target", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                throw new RuntimeException("Element not found: #checkout");
            }
        });
        context.getTransientData().put("KEY_TOOL_REGISTRY", toolRegistry);

        final PlaybookStep actionStep = new PlaybookStep("Click the checkout button");
        final ObjectNode args = JsonNodeFactory.instance.objectNode().put("target", "#checkout");
        actionStep.addToolCall(new ToolCall("call-click", "click", args));

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(actionStep, session, context);

        // Executing standardFlow directly without runner throws HealingRequiredException,
        // which must be handled by the registered TryCatchStep handler.
        final HealingRequiredException ex = assertThrows(HealingRequiredException.class, () ->
        {
            pipelineStep.execute(context);
            while (context.hasSteps())
            {
                context.popStep().execute(context);
            }
        });

        assertTrue(ex.getMessage().contains("Element not found: #checkout"));
        assertNotNull(context.peekTryCatch(), "TryCatch scope must be active on context");
        final TryCatchStep tryCatch = (TryCatchStep) context.popTryCatch();
        final PipelineStep handler = tryCatch.getHandlerFor(ex);
        assertNotNull(handler, "TryCatchStep must have a handler for HealingRequiredException");
        handler.execute(context);

        assertTrue(Boolean.TRUE.equals(context.getTransientData().get(ExecutionContext.KEY_IS_HEALED_STEP)),
            "Handler must flag the step as healed");
        assertTrue(context.hasSteps(), "Handler must push step(s) onto context");
        final PipelineStep next = context.popStep();
        assertTrue(next instanceof AgentToolLoopStep, "Handler must push AgentToolLoopStep for online healing");
    }

    @Test
    public void testReplayWithHealingFailsConclusivelyOnNaturalLanguageVerificationPrefix() throws Exception
    {
        final SessionData sessionData = new SessionData(Collections.emptyMap());
        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry llmRegistry = new LlmRegistry();
        llmRegistry.setDefaultProvider(mockProvider);

        final AiSession session = AiSession.mock(
                ExecutionMode.REPLAY_WITH_HEALING,
                sessionData,
                llmRegistry,
                new ExecutionEventBus(),
                executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_WITH_HEALING);

        // Tool name does NOT start with "assert", but step instruction begins with "Verify that"
        final ToolRegistry toolRegistry = new ToolRegistry();
        final ObjectNode schema = JsonNodeFactory.instance.objectNode().put("type", "object");
        toolRegistry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("check_banner", "Checks banner", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                throw new RuntimeException("Banner condition failed");
            }
        });
        context.getTransientData().put("KEY_TOOL_REGISTRY", toolRegistry);

        final PlaybookStep verificationStep = new PlaybookStep("Verify that order confirmation banner is displayed");
        final ObjectNode args = JsonNodeFactory.instance.objectNode().put("target", "#banner");
        verificationStep.addToolCall(new ToolCall("call-verify", "check_banner", args));

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(verificationStep, session, context);

        final ConclusiveFailureException ex = assertThrows(ConclusiveFailureException.class, () ->
        {
            pipelineStep.execute(context);
            while (context.hasSteps())
            {
                context.popStep().execute(context);
            }
        });

        assertTrue(ex.getMessage().contains("Assertion failed during replay"));
        assertTrue(ex.getMessage().contains("Banner condition failed"));
        assertNull(mockProvider.getLastRequest(), "LLM must NOT be invoked when natural language verification step fails");
        assertFalse(context.getTransientData().containsKey(ExecutionContext.KEY_IS_HEALED_STEP));
    }

    /**
     * Goal: Verifies that when a visual baseline check fails against SUT during REPLAY_WITH_HEALING,
     * ExecuteActionsStep catches HealingRequiredException from VisualBaselineGateStep and pushes
     * AgentToolLoopStep for online visual healing instead of escaping uncaught.
     */
    @Test
    public void testReplayWithHealingTriggersAgentToolLoopStepOnVisualBaselineMismatch() throws Exception
    {
        final BufferedImage img1 = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g1 = img1.createGraphics();
        g1.setColor(Color.WHITE);
        g1.fillRect(0, 0, 200, 200);
        g1.dispose();

        final BufferedImage img2 = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g2 = img2.createGraphics();
        g2.setColor(Color.BLACK);
        g2.fillRect(0, 0, 200, 200);
        g2.dispose();

        final String base64Png1 = encodeToBase64(img1);
        final String base64Png2 = encodeToBase64(img2);

        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState state2 = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Png2)),
            "content_hash");
        for (int i = 0; i < 6; i++)
        {
            executor.enqueueState(state2);
        }

        final SessionData sessionData = new SessionData(Collections.emptyMap());
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry llmRegistry = new LlmRegistry();
        llmRegistry.setDefaultProvider(mockProvider);

        final AiSession session = AiSession.mock(
            ExecutionMode.REPLAY_WITH_HEALING,
            sessionData,
            llmRegistry,
            new ExecutionEventBus(),
            executor);

        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_WITH_HEALING);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final String baselineHash = ScreenshotHasher.computeSsimMatrix(base64Png1);
        final PlaybookStep visualStep = new PlaybookStep("Verify logo (visual: min-score=0.99)");
        visualStep.setScreenshotHash(baselineHash);

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(visualStep, session, context);

        // Executing the pipeline step must catch HealingRequiredException internally and route to AgentToolLoopStep
        pipelineStep.execute(context);

        assertTrue(Boolean.TRUE.equals(context.getTransientData().get(ExecutionContext.KEY_IS_HEALED_STEP)),
            "Visual baseline gate failure must flag the step as requiring healing");
        assertTrue(context.hasSteps(), "Context must have healing steps queued");
        final PipelineStep nextStep = context.popStep();
        assertTrue(nextStep instanceof AgentToolLoopStep, "Context top step must be AgentToolLoopStep for online visual healing");
    }

    @Test
    public void testReplayFailedStepWithIntermediateToolCallsThrowsConclusiveFailureAfterReplayingCalls() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();

        final ToolRegistry toolRegistry = new ToolRegistry();
        final AtomicBoolean scrollExecuted = new AtomicBoolean(false);
        toolRegistry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("scroll", "scrolls page", JsonNodeFactory.instance.objectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                scrollExecuted.set(true);
                return ToolResult.success(call.callId(), "scrolled");
            }
        });

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put("KEY_TOOL_REGISTRY", toolRegistry);

        final PlaybookStep failedBugStep = new PlaybookStep("Click missing checkout button (bug: BTN-404)");
        failedBugStep.setRecordedStatus(PlaybookStepStatus.FAILED);
        failedBugStep.setRecordedFailureReason("Step failed via fail_step: Checkout button missing after scroll");
        final ObjectNode scrollArgs = JsonNodeFactory.instance.objectNode();
        scrollArgs.put("direction", "down");
        failedBugStep.setToolCalls(List.of(new ToolCall("s-1", "scroll", scrollArgs)));

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(failedBugStep, session, context);
        pipelineStep.execute(context);

        final ConclusiveFailureException ex = assertThrows(ConclusiveFailureException.class, () ->
        {
            while (context.hasSteps())
            {
                context.popStep().execute(context);
            }
        });

        assertTrue(scrollExecuted.get(), "Intermediate recorded tool call before fail_step must execute during replay");
        assertTrue(ex.getMessage().contains("Checkout button missing after scroll"));
    }

    @Test
    public void testReplayPassingNonVisualStepDoesNotCaptureVisualStateByDefault() throws Exception
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, new LlmRegistry(), new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();

        final ToolRegistry toolRegistry = new ToolRegistry();
        final AtomicBoolean toolExecuted = new AtomicBoolean(false);
        toolRegistry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("click", "clicks element", JsonNodeFactory.instance.objectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                toolExecuted.set(true);
                return ToolResult.success(call.callId(), "clicked");
            }
        });

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_WITH_HEALING);
        context.getTransientData().put("KEY_TOOL_REGISTRY", toolRegistry);

        final PlaybookStep step = new PlaybookStep("Click navigation link");
        step.setToolCalls(List.of(new ToolCall("c-1", "click", JsonNodeFactory.instance.objectNode())));

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session, context);
        pipelineStep.execute(context);

        while (context.hasSteps())
        {
            context.popStep().execute(context);
        }

        assertTrue(toolExecuted.get(), "Recorded tool call should have executed");
        assertNull(context.getTransientData().get(ExecutionContext.KEY_POST_ACTION_STATE),
            "Passing routine non-visual step during REPLAY_WITH_HEALING must not capture visual state by default");
    }

    @Test
    public void testReplayPassingVisualStepCapturesVisualState() throws Exception
    {
        final BufferedImage img1 = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        final BufferedImage img2 = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        img2.setRGB(0, 0, Color.WHITE.getRGB());

        final ByteArrayOutputStream baos1 = new ByteArrayOutputStream();
        ImageIO.write(img1, "png", baos1);
        final String base64Png1 = Base64.getEncoder().encodeToString(baos1.toByteArray());

        final ByteArrayOutputStream baos2 = new ByteArrayOutputStream();
        ImageIO.write(img2, "png", baos2);
        final String base64Png2 = Base64.getEncoder().encodeToString(baos2.toByteArray());

        final String baselineHash = ScreenshotHasher.computeSsimMatrix(base64Png1);

        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState state = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Png2)),
            "content_hash");
        executor.enqueueState(state);

        final SessionData sessionData = new SessionData();
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry llmRegistry = new LlmRegistry();
        llmRegistry.setDefaultProvider(mockProvider);

        final AtomicReference<SutState> capturedStateRef = new AtomicReference<>();
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        eventBus.registerListener(event ->
        {
            if (event instanceof final org.neodymium.ai.event.structural.StateCapturedEvent sce)
            {
                capturedStateRef.set(sce.getState());
            }
        });

        final AiSession session = AiSession.mock(
            ExecutionMode.REPLAY_WITH_HEALING,
            sessionData,
            llmRegistry,
            eventBus,
            executor);
        final ExecutionContext context = session.getExecutionContext();

        final ToolRegistry toolRegistry = new ToolRegistry();
        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_WITH_HEALING);
        context.getTransientData().put("KEY_TOOL_REGISTRY", toolRegistry);

        final PlaybookStep actionStep = new PlaybookStep("Click and check logo (visual: min-score=0.99)");
        actionStep.setToolCalls(List.of(new ToolCall("t-1", "custom_action", JsonNodeFactory.instance.objectNode())));
        toolRegistry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("custom_action", "custom action", JsonNodeFactory.instance.objectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "done");
            }
        });

        final PipelineStep actionPipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(actionStep, session, context);
        actionPipelineStep.execute(context);

        while (context.hasSteps())
        {
            final PipelineStep top = context.popStep();
            if (!(top instanceof AgentToolLoopStep))
            {
                top.execute(context);
            }
        }

        assertNotNull(capturedStateRef.get(),
            "Visual step must capture post-action visual state and dispatch StateCapturedEvent even during replay");
    }

    /**
     * Verifies that when {@code REPLAY_WITH_HEALING} fails initial tool replay (which pre-mutates
     * the step to {@link PlaybookStepStatus#FAILED}) and escalates to online LLM healing,
     * the step recovers cleanly to {@link PlaybookStepStatus#HEALED}, clears {@code failed} and
     * {@code failureReason}, preserves the original selector as {@code expectedTarget}, removes the
     * failed replay attempt from the report actions, and captures post-step visual state.
     */
    @Test
    public void testOnlineLlmHealingResetsPreMutatedFailedStatusAndReportsHealedOutcome(@TempDir final Path tempDir) throws Exception
    {
        final BufferedImage postImg = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(postImg, "png", baos);
        final String base64Png = Base64.getEncoder().encodeToString(baos.toByteArray());

        final MockSutState initialState = new MockSutState(
            "<html><body><input id=\"searchInput\" name=\"search\"/></body></html>",
            List.of(new SutAttachment("image/png", "initial.png", base64Png)),
            "dom_initial");
        final MockSutState healedPostState = new MockSutState(
            "<html><body><input id=\"searchInput\" name=\"search\" value=\"Neodymium\"/></body></html>",
            List.of(new SutAttachment("image/png", "healed.png", base64Png)),
            "dom_healed");

        final MockTargetExecutor executor = new MockTargetExecutor();
        executor.enqueueState(initialState);
        executor.enqueueState(healedPostState);
        executor.enqueueState(healedPostState);
        executor.enqueueState(healedPostState);

        final ObjectNode healedTypeArgs = JsonNodeFactory.instance.objectNode();
        healedTypeArgs.put("selector", "#searchInput");
        healedTypeArgs.put("text", "${searchPhrase}");
        final ObjectNode completeArgs = JsonNodeFactory.instance.objectNode();
        completeArgs.put("summary", "Healed selector from #legacyQueryBox to #searchInput");

        final MockLlmProvider mockProvider = new MockLlmProvider();
        mockProvider.addResponse(new LlmResponse(
            "",
            new TokenUsage(100, 30, 130, 0),
            "mock-model",
            List.of(new ToolCall("heal-type-1", "type", healedTypeArgs))));
        mockProvider.addResponse(new LlmResponse(
            "",
            new TokenUsage(80, 20, 100, 0),
            "mock-model",
            List.of(new ToolCall("heal-complete-1", "complete_step", completeArgs))));

        final LlmRegistry llmRegistry = new LlmRegistry();
        llmRegistry.setDefaultProvider(mockProvider);

        final SessionData sessionData = new SessionData();
        sessionData.set("searchPhrase", "Neodymium");

        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final PreliminaryReportListener reportListener = new PreliminaryReportListener(
            tempDir,
            EnumSet.of(DiskReportFormat.JSON),
            true);
        reportListener.getReport().setTestClass("OnlineHealingStatusTest");
        reportListener.getReport().setTestMethod("testOnlineHealingRecovery");
        eventBus.registerListener(reportListener);

        final AiSession session = AiSession.mock(
            ExecutionMode.REPLAY_WITH_HEALING,
            sessionData,
            llmRegistry,
            eventBus,
            executor);
        final ExecutionContext context = session.getExecutionContext();

        final AtomicReference<String> executedHealedText = new AtomicReference<>();
        final ToolRegistry toolRegistry = new ToolRegistry();
        toolRegistry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("type", "Type text into input", JsonNodeFactory.instance.objectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                final String selector = call.arguments().path("selector").asText("");
                if ("#legacyQueryBox".equals(selector))
                {
                    throw new RuntimeException("Element not found {PlaywrightBy: #legacyQueryBox}");
                }
                executedHealedText.set(call.arguments().path("text").asText(null));
                return ToolResult.success(call.callId(), "{\"status\":\"ok\",\"target\":\"#searchInput\"}");
            }
        });

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_WITH_HEALING);
        context.getTransientData().put("KEY_TOOL_REGISTRY", toolRegistry);

        final PlaybookStep step = new PlaybookStep("type '${searchPhrase}' into search box");
        final ObjectNode recordedArgs = JsonNodeFactory.instance.objectNode();
        recordedArgs.put("selector", "#legacyQueryBox");
        recordedArgs.put("text", "${searchPhrase}");
        step.setToolCalls(List.of(new ToolCall("rec-type-1", "type", recordedArgs)));
        step.setActions(List.of(new Action("type", "#legacyQueryBox", List.of("${searchPhrase}"), "Type search query", "Recorded", false)));

        context.getTransientData().put("playbook.steps", List.of(step));
        context.getTransientData().put("playbook.flatSteps", List.of(step));

        final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session, context);
        context.pushStep(pipelineStep);

        ExecutionContext.setActiveContext(context);
        try
        {
            final StateMachineRunner runner = new StateMachineRunner(session);
            runner.run();
            assertNull(
                context.getTransientData().get(ExecutionContext.KEY_LAST_EXECUTION_ERROR),
                "Recovered HealingRequiredException must be cleared from KEY_LAST_EXECUTION_ERROR");

            eventBus.dispatch(new SessionFinishedEvent(100L, true));
            reportListener.flushReport();
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }

        assertEquals("Neodymium", executedHealedText.get(), "Healed online action must execute with resolved variable text");
        assertEquals(PlaybookStepStatus.HEALED, step.getStatus(), "PlaybookStep must finalize with HEALED status after online healing recovery");
        assertFalse(step.isFailed(), "PlaybookStep must clear failed=true set by initial replay failure");
        assertNull(step.getFailureReason(), "PlaybookStep must clear failureReason set by initial replay failure");
        assertEquals(1, step.getActions().size(), "PlaybookStep must retain the healed action");
        assertTrue(step.getActions().get(0).isHealed(), "Healed PlaybookStep action must be marked healed=true");
        assertEquals("#legacyQueryBox", step.getActions().get(0).getExpectedTarget(), "Healed action must preserve #legacyQueryBox as expectedTarget");
        assertNull(context.getTransientData().get(ExecutionContext.KEY_PRE_HEALING_TARGETS), "Temporary pre-healing targets must be cleaned up");

        final TestExecutionReport report = reportListener.getReport();
        assertTrue(report.isSuccess(), "Report must remain successful after online healing");
        assertNull(report.getFailureReason(), "Report top-level failureReason must remain null after online healing");
        assertNull(report.getFailureStackTrace(), "Report top-level failureStackTrace must remain null after online healing");
        assertEquals(1, report.getSteps().size());
        final ReportStepEntry repStep = report.getSteps().get(0);
        assertEquals("HEALED", repStep.getStatus(), "Report step status must be HEALED");
        assertNull(repStep.getFailureReason(), "Report step failureReason must be cleared when healed");
        assertFalse(repStep.getScreenshots().isEmpty(), "Post-step visual capture must attach screenshot after online healing");
        assertEquals(1, repStep.getActions().size(), "Aborted failed replay action must be removed once healed action succeeds");

        final ReportActionEntry repAction = repStep.getActions().get(0);
        assertTrue(repAction.isSuccess(), "Retained report action must be the successful healed action");
        assertTrue(repAction.isHealed(), "Report action must be flagged healed=true");
        assertEquals("#searchInput", repAction.getTarget(), "Report action target must reflect healed selector");
        assertEquals("#legacyQueryBox", repAction.getExpectedTarget(), "Report action expectedTarget must preserve #legacyQueryBox");
        assertEquals("${searchPhrase}", repAction.getValue(), "Report action canonical value must keep parameterized placeholder");
        assertEquals("Neodymium", repAction.getResolvedValue(), "Report action resolvedValue must capture runtime text");
    }

    @Test
    public void testMixedTargetlessAndTargetedOnlineHealingPreservesPositionalAlignmentAndRefreshesVector() throws Exception
    {
        final MockSutState sutState = new MockSutState("<html><body><button id=\"newBtn\">Go</button></body></html>", Collections.emptyList(), "dom_mixed");
        final MockTargetExecutor executor = new MockTargetExecutor();
        for (int i = 0; i < 6; i++)
        {
            executor.enqueueState(sutState);
        }

        final DomFeatureVector staleStepVector = new DomFeatureVector(
            "button", "Go", Set.of("old"), Map.of("id", "oldBtn"), "button", "Go", "body", 0);
        final DomFeatureVector healedFirstVector = new DomFeatureVector(
            "button", "Go", Set.of("new"), Map.of("id", "newBtn"), "button", "Go", "body", 0);

        final ObjectNode waitArgs = JsonNodeFactory.instance.objectNode().put("ms", 10);
        final ObjectNode healedClickArgs = JsonNodeFactory.instance.objectNode().put("selector", "#newBtn");
        healedClickArgs.set("domFeatureVector", new ObjectMapper().valueToTree(healedFirstVector));
        final ObjectNode extraClickArgs = JsonNodeFactory.instance.objectNode().put("selector", "#extraBtn");
        final ObjectNode completeArgs = JsonNodeFactory.instance.objectNode().put("summary", "Healed mixed actions");

        final MockLlmProvider mockProvider = new MockLlmProvider();
        mockProvider.addResponse(new LlmResponse(
            "",
            new TokenUsage(25, 10, 35, 0),
            "mock-model",
            List.of(new ToolCall("heal-wait-0", "wait", waitArgs))));
        mockProvider.addResponse(new LlmResponse(
            "",
            new TokenUsage(25, 10, 35, 0),
            "mock-model",
            List.of(new ToolCall("heal-click-1", "click", healedClickArgs))));
        mockProvider.addResponse(new LlmResponse(
            "",
            new TokenUsage(25, 10, 35, 0),
            "mock-model",
            List.of(new ToolCall("heal-click-2", "click", extraClickArgs))));
        mockProvider.addResponse(new LlmResponse(
            "",
            new TokenUsage(40, 10, 50, 0),
            "mock-model",
            List.of(new ToolCall("heal-done", "complete_step", completeArgs))));

        final LlmRegistry llmRegistry = new LlmRegistry();
        llmRegistry.setDefaultProvider(mockProvider);
        final AiSession session = AiSession.mock(
            ExecutionMode.REPLAY_WITH_HEALING,
            new SessionData(),
            llmRegistry,
            new ExecutionEventBus(),
            executor);
        final ExecutionContext context = session.getExecutionContext();

        final ToolRegistry toolRegistry = new ToolRegistry();
        toolRegistry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("wait", "Wait ms", JsonNodeFactory.instance.objectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Waited");
            }
        });
        toolRegistry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("click", "Click target", JsonNodeFactory.instance.objectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                final String sel = call.arguments().path("selector").asText("");
                if ("#oldBtn".equals(sel))
                {
                    throw new RuntimeException("Element not found {PlaywrightBy: #oldBtn}");
                }
                return ToolResult.success(call.callId(), "{\"status\":\"ok\",\"target\":\"" + sel + "\"}");
            }
        });

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_WITH_HEALING);
        context.getTransientData().put("KEY_TOOL_REGISTRY", toolRegistry);

        final PlaybookStep step = new PlaybookStep("Wait then click Go button");
        step.setDomFeatureVector(staleStepVector);
        step.setToolCalls(List.of(
            new ToolCall("rec-wait-0", "wait", JsonNodeFactory.instance.objectNode().put("ms", 10)),
            new ToolCall("rec-click-1", "click", JsonNodeFactory.instance.objectNode().put("selector", "#oldBtn"))));
        step.setActions(List.of(
            new Action("WAIT", "", List.of("10"), "Wait", "", false),
            new Action("CLICK", "#oldBtn", List.of(), "Click Go", "", false)));

        context.getTransientData().put("playbook.steps", List.of(step));
        context.getTransientData().put("playbook.flatSteps", List.of(step));
        context.pushStep(ExecuteActionsStep.mapPlaybookStepToPipelineStep(step, session, context));

        ExecutionContext.setActiveContext(context);
        try
        {
            new StateMachineRunner(session).run();
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }

        assertEquals(PlaybookStepStatus.HEALED, step.getStatus());
        assertEquals(3, step.getActions().size());
        assertNull(step.getActions().get(0).getExpectedTarget(),
            "Targetless action at index 0 must NOT receive #oldBtn from index 1");
        assertEquals("#oldBtn", step.getActions().get(1).getExpectedTarget(),
            "Targeted action at index 1 must preserve #oldBtn as expectedTarget");
        assertNull(step.getActions().get(2).getExpectedTarget(),
            "Extra healed action beyond recorded bounds must have null expectedTarget, not its own #extraBtn selector");
        assertNotNull(step.getDomFeatureVector());
        assertEquals("newBtn", step.getDomFeatureVector().getAttributes().get("id"),
            "Online healing must refresh stale pre-healing step-level DomFeatureVector");
    }

    @Test
    public void testContextToolRegistryOverrideIsAdvertisedInDefinitionsAndAcceptedByParser()
    {
        final AgentToolLoopStep agentStep = new AgentToolLoopStep();
        final ExecutionContext context = new ExecutionContext(new SessionData());
        final ToolRegistry ctxRegistry = new ToolRegistry();
        ctxRegistry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition(
                    "custom_verify_badge",
                    "Custom verification tool",
                    JsonNodeFactory.instance.objectNode().put("type", "object"));
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "verified");
            }
        });
        context.getTransientData().put("KEY_TOOL_REGISTRY", ctxRegistry);

        final List<ToolDefinition> defs = agentStep.filterTools(false, context);
        assertTrue(defs.stream().anyMatch(d -> "custom_verify_badge".equals(d.name())),
            "Custom tool in KEY_TOOL_REGISTRY must be advertised in filterTools definitions");
        assertTrue(defs.stream().anyMatch(d -> "complete_step".equals(d.name())),
            "Built-in tools from default registry must remain available alongside KEY_TOOL_REGISTRY");

        ExecutionContext.setActiveContext(context);
        try
        {
            final ToolCall parsed = agentStep.parseLlmToolCall(
                "{\"tool\": \"custom_verify_badge\", \"arguments\": {\"target\": \"#badge\"}}");
            assertNotNull(parsed, "Custom tool in KEY_TOOL_REGISTRY must be recognized by parseLlmToolCall");
            assertEquals("custom_verify_badge", parsed.toolName());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    public void testCompletedStepRecordsSanitizedLastCompletedStepInstructionAndFailedOptionalClearsIt() throws Exception
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("secretPass", "MY_SECRET_PASS", true);
        final ExecutionEventBus eventBus = new ExecutionEventBus();
        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockProvider);

        final AiSession session = AiSession.mock(sessionData, registry, eventBus, executor);
        final ExecutionContext context = session.getExecutionContext();

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);

        final ToolRegistry toolRegistry = new ToolRegistry();
        toolRegistry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("click", "Clicks target", JsonNodeFactory.instance.objectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext toolContext)
            {
                return ToolResult.success(call.callId(), "Clicked");
            }
        });
        context.getTransientData().put("KEY_TOOL_REGISTRY", toolRegistry);

        final PlaybookStep step1 = new PlaybookStep("Enter MY_SECRET_PASS and click Continue");
        step1.setToolCalls(List.of(new ToolCall("c-1", "click", JsonNodeFactory.instance.objectNode().put("selector", "#continue"))));
        final PlaybookStep step2 = new PlaybookStep("Click missing button (optional)");
        context.getTransientData().put("playbook.steps", List.of(step1, step2));
        context.getTransientData().put("playbook.flatSteps", List.of(step1, step2));

        final AtomicReference<Object> afterStep1 = new AtomicReference<>();
        final PipelineStep probeAfterStep1 = c -> afterStep1.set(
                c.getTransientData().get(ExecutionContext.KEY_LAST_COMPLETED_STEP_INSTRUCTION));

        context.pushStep(new SequenceStep(List.of(
                ExecuteActionsStep.mapPlaybookStepToPipelineStep(step1, session, context),
                probeAfterStep1,
                ExecuteActionsStep.mapPlaybookStepToPipelineStep(step2, session, context)
        )));

        ExecutionContext.setActiveContext(context);
        try
        {
            new StateMachineRunner(session).run();
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }

        final String recorded = (String) afterStep1.get();
        assertNotNull(recorded, "Completed step must record sanitized lastCompletedStepInstruction");
        assertTrue(recorded.contains("click Continue"), "Recorded instruction must preserve step text");
        assertFalse(recorded.contains("MY_SECRET_PASS"), "Sensitive secret value must be masked before storing in context");
        assertEquals(PlaybookStepStatus.FAILED, step2.getStatus(), "Optional failing step 2 should be marked FAILED");
        assertNull(context.getTransientData().get(ExecutionContext.KEY_LAST_COMPLETED_STEP_INSTRUCTION),
                "Failed optional step must clear lastCompletedStepInstruction so downstream steps are not misled");
    }
}


