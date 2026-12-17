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
package org.neodymium.ai.replay;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.NoSuchElementException;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.event.structural.ActionExecutedEvent;
import org.neodymium.ai.model.DomFeatureVector;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.tool.AiTool;
import org.neodymium.ai.tool.SimpleToolContext;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolContext;
import org.neodymium.ai.tool.ToolDefinition;
import org.neodymium.ai.tool.ToolRegistry;
import org.neodymium.ai.tool.ToolResult;

/**
 * Standard test class for {@link PlaybookToolReplayer}.
 *
 * @author AI-generated: Gemini 3.8 Flash
 * @author Xceptance GmbH 2026
 */
public class PlaybookToolReplayerTest extends PlaybookToolReplayTest
{
    @Test
    public void testReactiveHealingPreservesStepVariablesAndRedactsSecretsInActionsAndToolCalls() throws Exception
    {
        final ObjectMapper mapper = new ObjectMapper();
        final ToolRegistry localRegistry = new ToolRegistry();
        final ObjectNode schema = mapper.createObjectNode().put("type", "object");
        final List<ToolCall> callsExecuted = new ArrayList<>();
        localRegistry.register(new AiTool()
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
                callsExecuted.add(call);
                final String sel = call.arguments().path("selector").asText();
                if (sel.contains("missing-btn"))
                {
                    ctx.setVariable("liveCandidates", List.of(new DomFeatureVector(
                        "table", "Running Shoes", Set.of("healed-btn"), Map.of("role", "table", "data-pin", "btn-9017"),
                        "table", "Running Shoes", "table", 1, 10, 10, 80, 30)));
                    throw new NoSuchElementException("Element " + sel + " not found");
                }
                return ToolResult.success(call.callId(), "Clicked " + sel);
            }
        });

        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("productName", "Running Shoes", false);
        sessionData.putDynamic("searchTerm", "table", false);
        sessionData.putDynamic("secret.pin", "9017", true);

        final ExecutionContext execContext = new ExecutionContext(sessionData);
        final SimpleToolContext toolCtx = new SimpleToolContext(localRegistry);
        toolCtx.setVariable("neodymium.executionContext", execContext);
        toolCtx.setVariable("neodymium.executionMode", ExecutionMode.REPLAY_WITH_HEALING);

        final PlaybookStep step = new PlaybookStep("Click \"${productName}\" item in ${searchTerm}");
        step.setRawInstruction("Click \"${productName}\" item in ${searchTerm}");
        final ObjectNode rawArgs = mapper.createObjectNode()
            .put("selector", ".missing-btn:has-text('${productName}')");
        step.addToolCall(new ToolCall("c-heal", "click", rawArgs));

        final DomFeatureVector recordedVec = new DomFeatureVector(
            "table", "Running Shoes", Set.of("missing-btn"), Map.of("role", "table"), "table", "Running Shoes", "table", 1, 10, 10, 80, 30);
        step.setDomFeatureVector(recordedVec);
        final Action recordedAction = new Action("CLICK", ".missing-btn:has-text('${productName}')", List.of(), "Click item", "");
        recordedAction.setDomFeatureVector(recordedVec);
        recordedAction.setSubStepIndex(1);
        recordedAction.setSubStepInstruction("Sub");
        step.setActions(new ArrayList<>(List.of(recordedAction)));

        final ToolResult result = PlaybookToolReplayer.replayStep(step, localRegistry, toolCtx);
        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
        Assertions.assertEquals(PlaybookStepStatus.HEALED, step.getStatus());
        Assertions.assertEquals(2, callsExecuted.size(),
            "Genuine reactive healing should attempt the original selector once, then retry with the healed locator");
        Assertions.assertEquals("table.healed-btn:has-text(\"Running Shoes\")",
            callsExecuted.get(1).arguments().path("selector").asText());

        // Persisted toolCall and action must keep ${productName} parameterized, redact DOM vector secrets, and keep structural table tags
        final ToolCall persistedCall = step.getToolCalls().get(0);
        final String persistedSelector = persistedCall.arguments().path("selector").asText();
        final Action persistedAction = step.getActions().get(0);
        Assertions.assertTrue(persistedSelector.contains("${productName}"),
            "Healed selector should parameterize exact quoted text span into ${productName}: " + persistedSelector);
        Assertions.assertTrue(persistedSelector.startsWith("table."),
            "Structural tag 'table' in healed selector must stay literal: " + persistedSelector);
        Assertions.assertFalse(persistedSelector.contains("Running Shoes"),
            "Healed selector must not hardcode row-1 productName: " + persistedSelector);
        Assertions.assertTrue(persistedAction.getTarget().contains("${productName}"));
        Assertions.assertEquals(".missing-btn:has-text('${productName}')", persistedAction.getExpectedTarget());
        Assertions.assertEquals(1, persistedAction.getSubStepIndex());
        Assertions.assertEquals("Sub", persistedAction.getSubStepInstruction());

        // H6: DOM metadata secrets must be redacted while structural tag/parentTag/role keep "table"
        Assertions.assertEquals("table", persistedCall.arguments().path("domFeatureVector").path("tag").asText());
        Assertions.assertEquals("table", persistedCall.arguments().path("domFeatureVector").path("parentTag").asText());
        Assertions.assertEquals("table", persistedCall.arguments().path("domFeatureVector").path("role").asText());
        Assertions.assertFalse(persistedCall.arguments().path("domFeatureVector").toString().contains("9017"));
        Assertions.assertEquals("btn-[REDACTED]", persistedAction.getDomFeatureVector().getAttributes().get("data-pin"));
        Assertions.assertEquals("btn-[REDACTED]", step.getDomFeatureVector().getAttributes().get("data-pin"));
        Assertions.assertEquals("table", step.getDomFeatureVector().getTag());
    }

    @Test
    public void testActionExecutedEventTelemetryUsesStepScopedSecretsOnlyRedaction() throws Exception
    {
        final ObjectMapper mapper = new ObjectMapper();
        final ToolRegistry localRegistry = new ToolRegistry();
        localRegistry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("fill", "Fills input", mapper.createObjectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                return ToolResult.success(call.callId(), "Filled");
            }
        });

        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("cvv", "421", true);
        sessionData.putDynamic("secret.pin", "9017", true);

        final List<ActionExecutedEvent> events = new ArrayList<>();
        final AiSession session = AiSession.mock(ExecutionMode.REPLAY_WITH_HEALING, sessionData);
        session.getEventBus().registerListener(ev ->
        {
            if (ev instanceof final ActionExecutedEvent aee)
            {
                events.add(aee);
            }
        });

        final SimpleToolContext toolCtx = new SimpleToolContext(localRegistry);
        toolCtx.setVariable("neodymium.session", session);
        toolCtx.setVariable("neodymium.sessionData", sessionData);
        toolCtx.setVariable("neodymium.executionMode", ExecutionMode.REPLAY_WITH_HEALING);

        final PlaybookStep step = new PlaybookStep("Enter ${cvv}");
        step.setRawInstruction("Enter ${cvv}");
        final ObjectNode args = mapper.createObjectNode()
            .put("selector", "#cvv")
            .put("text", "421 9017");
        step.addToolCall(new ToolCall("f1", "fill", args));

        final ToolResult result = PlaybookToolReplayer.replayStep(step, localRegistry, toolCtx);
        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
        Assertions.assertEquals(1, events.size());
        final String resolvedVal = events.get(0).getResolvedAction().getValue();
        Assertions.assertEquals("${cvv} [REDACTED]", resolvedVal);
        Assertions.assertFalse(resolvedVal.contains("421"));
        Assertions.assertFalse(resolvedVal.contains("secret.pin"));
    }

    @Test
    public void testHealingPreservesUnchangedCarriedOverFieldsAcrossRow2Dataset() throws Exception
    {
        final ObjectMapper mapper = new ObjectMapper();
        final ToolRegistry localRegistry = new ToolRegistry();
        localRegistry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("fill", "Fills input", mapper.createObjectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                return ToolResult.success(call.callId(), "Filled " + call.arguments().path("selector").asText());
            }
        });

        final SessionData row2Data = new SessionData();
        row2Data.putDynamic("productName", "chair", false);
        row2Data.putDynamic("category", "Products", false);
        row2Data.putDynamic("secret.pin", "9017", true);

        final ExecutionContext execContext = new ExecutionContext(row2Data);
        final SimpleToolContext toolCtx = new SimpleToolContext(localRegistry);
        toolCtx.setVariable("neodymium.executionContext", execContext);
        toolCtx.setVariable("neodymium.executionMode", ExecutionMode.REPLAY_WITH_HEALING);

        final PlaybookStep step = new PlaybookStep("Fill ${productName} filter");
        step.setRawInstruction("Fill ${productName} filter");
        // Carried-over literal "chair 9017" in 'text' and Action.parameters/explanation must ONLY scrub secrets, NOT become ${productName}
        final ObjectNode rawArgs = mapper.createObjectNode()
            .put("selector", ".missing-input[aria-label='${productName}']")
            .put("text", "chair 9017");
        step.addToolCall(new ToolCall("f-heal", "fill", rawArgs));

        final DomFeatureVector recordedVec = new DomFeatureVector(
            "input", "chair", Set.of("missing-input"), Map.of("aria-label", "chair"), "Products", "chair", "textbox", 1, 10, 10, 80, 30);
        step.setDomFeatureVector(recordedVec);
        final Action recordedAction = new Action("FILL", ".missing-input[aria-label='${productName}']",
            List.of("chair 9017"), "Products chair 9017", "");
        recordedAction.setDomFeatureVector(recordedVec);
        step.setActions(new ArrayList<>(List.of(recordedAction)));

        final DomFeatureVector liveCandidate = new DomFeatureVector(
            "input", "chair", Set.of("healed-input"), Map.of("aria-label", "chair", "data-pin", "9017"),
            "Products", "chair", "textbox", 1, 10, 10, 80, 30);
        toolCtx.setVariable("liveCandidates", List.of(liveCandidate));

        final ToolResult result = PlaybookToolReplayer.replayStep(step, localRegistry, toolCtx);
        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
        Assertions.assertEquals(PlaybookStepStatus.HEALED, step.getStatus());

        final ToolCall persistedCall = step.getToolCalls().get(0);
        final Action persistedAction = step.getActions().get(0);
        Assertions.assertTrue(persistedCall.arguments().path("selector").asText().contains("${productName}"),
            "Healed locator must re-parameterize productName: " + persistedCall.arguments().path("selector").asText());
        Assertions.assertEquals("chair [REDACTED]", persistedCall.arguments().path("text").asText(),
            "Unchanged carried-over 'text' must scrub secrets without re-parameterizing 'chair'");
        Assertions.assertTrue(persistedAction.getTarget().contains("${productName}"));
        Assertions.assertEquals(List.of("chair [REDACTED]"), persistedAction.getValues());
        Assertions.assertEquals("Products chair [REDACTED]", persistedAction.getDescription());
        Assertions.assertEquals("[REDACTED]", persistedAction.getDomFeatureVector().getAttributes().get("data-pin"));
    }

    @Test
    public void testHealedStorePreservesStoreIdentityAndScrubsSubStepInstruction() throws Exception
    {
        final ObjectMapper mapper = new ObjectMapper();
        final ToolRegistry localRegistry = new ToolRegistry();
        localRegistry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("store", "Captures element text", mapper.createObjectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                final String varName = call.arguments().path("variableName").asText();
                final ExecutionContext execCtx = ctx.getVariable("neodymium.executionContext", ExecutionContext.class).orElseThrow();
                final boolean sensitive = SessionData.isSensitiveKey(varName);
                final String captured = sensitive ? "MySecret99" : "ORD-998877";
                execCtx.getSessionData().putStored(varName, captured, sensitive);
                return ToolResult.success(call.callId(), "Stored " + varName);
            }
        });

        // 1. Non-sensitive store healing must NOT rewrite its own healed :has-text() selector into circular ${orderId}
        final SessionData nonSensData = new SessionData();
        final ExecutionContext nonSensExec = new ExecutionContext(nonSensData);
        final SimpleToolContext nonSensToolCtx = new SimpleToolContext(localRegistry);
        nonSensToolCtx.setVariable("neodymium.executionContext", nonSensExec);
        nonSensToolCtx.setVariable("neodymium.executionMode", ExecutionMode.REPLAY_WITH_HEALING);

        final PlaybookStep orderStep = new PlaybookStep("Store order code as orderId");
        orderStep.setRawInstruction("Store order code as orderId");
        orderStep.addToolCall(new ToolCall("st-order", "store", mapper.createObjectNode()
            .put("variableName", "orderId")
            .put("selector", ".old-order")));
        final DomFeatureVector orderRecordedVec = new DomFeatureVector(
            "div", "ORD-998877", Set.of("old-order"), Map.of("data-kind", "order-code"), "section", "ORD-998877", "", 1, 10, 10, 80, 30);
        orderStep.setDomFeatureVector(orderRecordedVec);
        final Action orderAct = new Action("STORE", ".old-order", List.of("orderId"), "Store order", "");
        orderAct.setDomFeatureVector(orderRecordedVec);
        orderStep.setActions(new ArrayList<>(List.of(orderAct)));
        nonSensToolCtx.setVariable("liveCandidates", List.of(new DomFeatureVector(
            "div", "ORD-998877", Set.of("new-order"), Map.of("data-kind", "order-code"), "section", "ORD-998877", "", 1, 10, 10, 80, 30)));

        Assertions.assertEquals(ToolResult.Status.SUCCESS, PlaybookToolReplayer.replayStep(orderStep, localRegistry, nonSensToolCtx).status());
        Assertions.assertEquals("div.new-order:has-text(\"ORD-998877\")",
            orderStep.getToolCalls().get(0).arguments().path("selector").asText());
        Assertions.assertEquals("div.new-order:has-text(\"ORD-998877\")", orderStep.getActions().get(0).getTarget());

        // 2. Sensitive store healing must redact captured secret in selector/target, never emit circular ${secretToken},
        //    and scrub unreferenced secrets in subStepInstruction (L1).
        final SessionData sensData = new SessionData();
        final ExecutionContext sensExec = new ExecutionContext(sensData);
        final SimpleToolContext sensToolCtx = new SimpleToolContext(localRegistry);
        sensToolCtx.setVariable("neodymium.executionContext", sensExec);
        sensToolCtx.setVariable("neodymium.executionMode", ExecutionMode.REPLAY_WITH_HEALING);

        final PlaybookStep secretStep = new PlaybookStep("Store token as secretToken");
        secretStep.setRawInstruction("Store token as secretToken");
        secretStep.addToolCall(new ToolCall("st-sec", "store", mapper.createObjectNode()
            .put("variableName", "secretToken")
            .put("selector", ".old-tok")));
        final DomFeatureVector sensRecordedVec = new DomFeatureVector(
            "div", "MySecret99", Set.of("old-tok"), Map.of("data-kind", "secret-token"), "section", "MySecret99", "", 1, 10, 10, 80, 30);
        secretStep.setDomFeatureVector(sensRecordedVec);
        final Action sensAct = new Action("STORE", ".old-tok", List.of("secretToken"), "Store token", "");
        sensAct.setExpectedTarget("div:has-text('MySecret99')");
        sensAct.setDomFeatureVector(sensRecordedVec);
        sensAct.setSubStepIndex(1);
        sensAct.setSubStepInstruction("Store MySecret99");
        secretStep.setActions(new ArrayList<>(List.of(sensAct)));
        sensToolCtx.setVariable("liveCandidates", List.of(new DomFeatureVector(
            "div", "MySecret99", Set.of("new-tok"), Map.of("data-kind", "secret-token"), "section", "MySecret99", "", 1, 10, 10, 80, 30)));

        Assertions.assertEquals(ToolResult.Status.SUCCESS, PlaybookToolReplayer.replayStep(secretStep, localRegistry, sensToolCtx).status());
        final String healedToolSel = secretStep.getToolCalls().get(0).arguments().path("selector").asText();
        final Action healedAction = secretStep.getActions().get(0);
        Assertions.assertEquals("div.new-tok:has-text(\"[REDACTED]\")", healedToolSel);
        Assertions.assertEquals("div.new-tok:has-text(\"[REDACTED]\")", healedAction.getTarget());
        Assertions.assertFalse(healedToolSel.contains("secretToken"));
        Assertions.assertFalse(healedAction.getTarget().contains("secretToken"));
        Assertions.assertEquals("Store [REDACTED]", healedAction.getSubStepInstruction());
        Assertions.assertEquals("[REDACTED]", healedAction.getDomFeatureVector().getText());
        Assertions.assertEquals("[REDACTED]", healedAction.getDomFeatureVector().getAccessibleName());
        Assertions.assertEquals("div:has-text('[REDACTED]')", healedAction.getExpectedTarget());
        Assertions.assertEquals("[REDACTED]", secretStep.getToolCalls().get(0).arguments().path("domFeatureVector").path("text").asText());
    }
}
