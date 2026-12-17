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
package org.neodymium.ai.recorder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.event.structural.SessionFinishedEvent;
import org.neodymium.ai.model.DomFeatureVector;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.resources.InMemoryResourceManager;
import org.neodymium.ai.tool.ToolCall;

/**
 * Unit tests for {@link PlaybookRecorder}.
 * Validates step recording and serialization on SessionFinishedEvent.
 *
 * @author AI-generated: Gemini 3.6 Flash
 * @author Xceptance GmbH 2026
 */
public class PlaybookRecorderTest
{
    @Test
    public void testOnSessionFinishedWritesJsonRecordingOnSuccess() throws IOException
    {
        final InMemoryResourceManager manager = new InMemoryResourceManager();
        final List<PlaybookStep> steps = new ArrayList<>();
        steps.add(new PlaybookStep("Open homepage"));

        final PlaybookRecorder recorder = new PlaybookRecorder(manager, "recordings/test.json", steps);
        recorder.onEvent(new SessionFinishedEvent(100L, true));

        try (final InputStream inputStream = manager.read("recordings/test.json"))
        {
            final String writtenJson = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
            assertNotNull(writtenJson, "Recorded output should not be null.");
            assertTrue(writtenJson.contains("Open homepage"), "JSON output should contain step instruction.");
        }
    }

    @Test
    public void testOnSessionFinishedDoesNotWriteRecordingOnFailure()
    {
        final InMemoryResourceManager manager = new InMemoryResourceManager();
        final List<PlaybookStep> steps = new ArrayList<>();
        steps.add(new PlaybookStep("Open homepage"));

        final PlaybookRecorder recorder = new PlaybookRecorder(manager, "recordings/test.json", steps);
        recorder.onEvent(new SessionFinishedEvent(100L, false));

        assertThrows(FileNotFoundException.class, () -> manager.read("recordings/test.json"),
            "Recording file should not be created on session failure.");
    }

    @Test
    public void testOnSessionFinishedFailurePreservesExistingRecording() throws IOException
    {
        final InMemoryResourceManager manager = new InMemoryResourceManager();
        final String existingContent = "{\"existing\":\"data\"}";
        manager.write("recordings/test.json", existingContent);

        final List<PlaybookStep> steps = new ArrayList<>();
        steps.add(new PlaybookStep("Failed new step"));

        final PlaybookRecorder recorder = new PlaybookRecorder(manager, "recordings/test.json", steps);
        recorder.onEvent(new SessionFinishedEvent(100L, false));

        try (final InputStream inputStream = manager.read("recordings/test.json"))
        {
            final String content = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
            assertEquals(existingContent, content, "Pre-existing recording file must remain untouched on failure.");
        }
    }

    @Test
    public void testPlaybookStepYamlHashSerialization() throws IOException
    {
        final InMemoryResourceManager manager = new InMemoryResourceManager();
        final List<PlaybookStep> steps = new ArrayList<>();
        final PlaybookStep step = new PlaybookStep("Open homepage");
        step.setSourceYamlHash("abc123def456");
        steps.add(step);

        final PlaybookRecorder recorder = new PlaybookRecorder(manager, "recordings/hash_test.json", steps);
        recorder.onEvent(new SessionFinishedEvent(100L, true));

        try (final InputStream inputStream = manager.read("recordings/hash_test.json"))
        {
            final String json = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(json.contains("\"sourceYamlHash\" : \"abc123def456\""), "JSON output should serialize sourceYamlHash.");
            assertTrue(json.contains("\"schemaVersion\" : \"" + PlaybookStep.CURRENT_SCHEMA_VERSION + "\""), "JSON output should serialize schemaVersion.");
        }
    }

    /**
     * Modes that must never touch a recording: {@code LLM_ONLY} documents that it does not record,
     * {@code LINTER_ONLY} never executes steps, and {@code REPLAY_STRICT} is strictly read-only.
     */
    private static final EnumSet<ExecutionMode> NON_PERSISTING_MODES = EnumSet.of(
            ExecutionMode.LLM_ONLY,
            ExecutionMode.LINTER_ONLY,
            ExecutionMode.REPLAY_STRICT);

    @Test
    public void testNonPersistingModesNeverOverwriteExistingRecording() throws IOException
    {
        for (final ExecutionMode mode : NON_PERSISTING_MODES)
        {
            final InMemoryResourceManager manager = new InMemoryResourceManager();
            final String existingContent = "{\"existing\":\"data\"}";
            manager.write("recordings/test.json", existingContent);

            final List<PlaybookStep> steps = new ArrayList<>();
            steps.add(new PlaybookStep("Freshly parsed pending step"));

            final PlaybookRecorder recorder = new PlaybookRecorder(manager, "recordings/test.json", steps, mode);
            recorder.onEvent(new SessionFinishedEvent(100L, true));

            try (final InputStream inputStream = manager.read("recordings/test.json"))
            {
                final String content = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
                assertEquals(existingContent, content, "Existing recording must stay untouched in mode " + mode);
            }
        }
    }

    @Test
    public void testNonPersistingModesNeverCreateRecording()
    {
        for (final ExecutionMode mode : NON_PERSISTING_MODES)
        {
            final InMemoryResourceManager manager = new InMemoryResourceManager();
            final List<PlaybookStep> steps = new ArrayList<>();
            steps.add(new PlaybookStep("Freshly parsed pending step"));

            final PlaybookRecorder recorder = new PlaybookRecorder(manager, "recordings/test.json", steps, mode);
            recorder.onEvent(new SessionFinishedEvent(100L, true));

            assertThrows(FileNotFoundException.class, () -> manager.read("recordings/test.json"),
                "No recording file may be created in mode " + mode);
        }
    }

    @Test
    public void testPersistingModesStillWriteRecording() throws IOException
    {
        final EnumSet<ExecutionMode> persistingModes = EnumSet.complementOf(NON_PERSISTING_MODES);
        for (final ExecutionMode mode : persistingModes)
        {
            final InMemoryResourceManager manager = new InMemoryResourceManager();
            final List<PlaybookStep> steps = new ArrayList<>();
            steps.add(new PlaybookStep("Recorded step"));

            final PlaybookRecorder recorder = new PlaybookRecorder(manager, "recordings/test.json", steps, mode);
            recorder.onEvent(new SessionFinishedEvent(100L, true));

            try (final InputStream inputStream = manager.read("recordings/test.json"))
            {
                final String content = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
                assertTrue(content.contains("Recorded step"), "Recording must be written in mode " + mode);
            }
        }
    }

    /**
     * Goal: Verifies that a recording written at session end contains the steps of every lifecycle phase
     * (setup, test method, teardown) in execution order, each top-level step exactly once, and that
     * sub-steps are not promoted to top-level entries.
     */
    @Test
    public void testRecordingContainsAllLifecyclePhaseStepsOnceInExecutionOrder() throws IOException
    {
        final PlaybookStep setup = new PlaybookStep("Setup step");
        final PlaybookStep main = new PlaybookStep("Main step");
        final PlaybookStep child = new PlaybookStep("Child of main step");
        child.setParent(main);
        final PlaybookStep teardown = new PlaybookStep("Teardown step");

        final ExecutionContext context = new ExecutionContext(new SessionData(new HashMap<>()));
        context.getTransientData().put("playbook.flatSteps", new ArrayList<>(List.of(setup, main, child, teardown)));

        final ExecutionContext previous = ExecutionContext.getActiveContext();
        final InMemoryResourceManager manager = new InMemoryResourceManager();
        final PlaybookRecorder recorder = new PlaybookRecorder(manager, "recordings/lifecycle.json", new ArrayList<>(), ExecutionMode.FORCE_RECORDING);
        try
        {
            ExecutionContext.setActiveContext(context);
            recorder.onEvent(new SessionFinishedEvent(100L, true));
        }
        finally
        {
            ExecutionContext.setActiveContext(previous);
        }

        try (final InputStream inputStream = manager.read("recordings/lifecycle.json"))
        {
            final String json = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
            final int setupAt = json.indexOf("\"Setup step\"");
            final int mainAt = json.indexOf("\"Main step\"");
            final int teardownAt = json.indexOf("\"Teardown step\"");
            assertTrue(setupAt >= 0 && setupAt < mainAt && mainAt < teardownAt, "Phases must be recorded in execution order: " + json);
            assertEquals(1, json.split("\"instruction\" : \"Setup step\"", -1).length - 1, "Setup step must be recorded exactly once");
            assertEquals(1, json.split("\"instruction\" : \"Main step\"", -1).length - 1, "Main step must be recorded exactly once");
            assertEquals(1, json.split("\"instruction\" : \"Teardown step\"", -1).length - 1, "Teardown step must be recorded exactly once");
        }
    }

    /**
     * Goal: Verifies that a composite step is recorded once, together with its sub-steps. The executed-step
     * list ({@code playbook.flatSteps}) only holds the leaf sub-steps of a composite, never the composite itself,
     * so the recorder must walk up to the root step instead of dropping steps that have a parent.
     */
    @Test
    public void testRecordingKeepsCompositeStepWithSubStepsOnce() throws IOException
    {
        final PlaybookStep plain = new PlaybookStep("Plain step");
        final PlaybookStep composite = new PlaybookStep("Composite step");
        final PlaybookStep childOne = new PlaybookStep("Child one");
        final PlaybookStep childTwo = new PlaybookStep("Child two");
        for (final PlaybookStep child : List.of(childOne, childTwo))
        {
            child.setParent(composite);
            composite.getSubSteps().add(child);
        }

        final ExecutionContext context = new ExecutionContext(new SessionData(new HashMap<>()));
        // Mirrors NeodymiumAiRunner.flattenSteps: the composite itself is absent, only its leaves are listed.
        context.getTransientData().put("playbook.flatSteps", new ArrayList<>(List.of(plain, childOne, childTwo)));

        final ExecutionContext previous = ExecutionContext.getActiveContext();
        final InMemoryResourceManager manager = new InMemoryResourceManager();
        final PlaybookRecorder recorder = new PlaybookRecorder(manager, "recordings/composite.json", new ArrayList<>(), ExecutionMode.FORCE_RECORDING);
        try
        {
            ExecutionContext.setActiveContext(context);
            recorder.onEvent(new SessionFinishedEvent(100L, true));
        }
        finally
        {
            ExecutionContext.setActiveContext(previous);
        }

        try (final InputStream inputStream = manager.read("recordings/composite.json"))
        {
            final String json = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
            assertEquals(1, json.split("\"instruction\" : \"Plain step\"", -1).length - 1, "Plain step must be recorded once: " + json);
            assertEquals(1, json.split("\"instruction\" : \"Composite step\"", -1).length - 1, "Composite step must be recorded once: " + json);
            assertEquals(1, json.split("\"instruction\" : \"Child one\"", -1).length - 1, "First sub-step must be recorded once, nested in its composite: " + json);
            assertEquals(1, json.split("\"instruction\" : \"Child two\"", -1).length - 1, "Second sub-step must be recorded once, nested in its composite: " + json);
        }
    }

    @Test
    public void testReplayWithHealingSkipsOverwriteWhenOnlySourcePathBackfilled() throws IOException
    {
        final InMemoryResourceManager manager = new InMemoryResourceManager();
        final PlaybookStep baselineStep = new PlaybookStep("Open homepage");
        baselineStep.setSourceFile("home.steps");
        baselineStep.addToolCall(new ToolCall("call-1", "click", JsonNodeFactory.instance.objectNode().put("selector", "#home")));

        final PlaybookRecorder initialRecorder = new PlaybookRecorder(manager, "recordings/legacy.json", List.of(baselineStep), ExecutionMode.LLM_RECORDING);
        initialRecorder.onEvent(new SessionFinishedEvent(100L, true));

        final String originalJson;
        try (final InputStream in = manager.read("recordings/legacy.json"))
        {
            originalJson = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertFalse(originalJson.contains("\"sourcePath\""), "Legacy baseline must omit null sourcePath");

        final PlaybookStep backfilledStep = new PlaybookStep("Open homepage");
        backfilledStep.setSourceFile("home.steps");
        backfilledStep.setSourcePath("suite/fragments/home.steps");
        backfilledStep.addToolCall(new ToolCall("call-1", "click", JsonNodeFactory.instance.objectNode().put("selector", "#home")));

        final PlaybookRecorder replayRecorder = new PlaybookRecorder(manager, "recordings/legacy.json", List.of(backfilledStep), ExecutionMode.REPLAY_WITH_HEALING);
        replayRecorder.onEvent(new SessionFinishedEvent(100L, true));

        try (final InputStream in = manager.read("recordings/legacy.json"))
        {
            final String afterReplayJson = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertEquals(originalJson, afterReplayJson,
                "Clean replay with only backfilled sourcePath must not dirty-write legacy recordings");
        }
    }

    @Test
    public void testReplayWithHealingAndLlmRecordingPersistSourcePathWhenChangedOrRecording() throws IOException
    {
        final InMemoryResourceManager manager = new InMemoryResourceManager();
        final PlaybookStep baselineStep = new PlaybookStep("Open homepage");
        baselineStep.setSourceFile("home.steps");
        baselineStep.getActions().add(new Action("CLICK", "#old-btn", "Click home"));

        final PlaybookRecorder initialRecorder = new PlaybookRecorder(manager, "recordings/healed.json", List.of(baselineStep), ExecutionMode.LLM_RECORDING);
        initialRecorder.onEvent(new SessionFinishedEvent(100L, true));

        final PlaybookStep healedStep = new PlaybookStep("Open homepage");
        healedStep.setSourceFile("home.steps");
        healedStep.setSourcePath("suite/fragments/home.steps");
        healedStep.getActions().add(new Action("CLICK", "#new-btn", "Click home"));

        final PlaybookRecorder healedRecorder = new PlaybookRecorder(manager, "recordings/healed.json", List.of(healedStep), ExecutionMode.REPLAY_WITH_HEALING);
        healedRecorder.onEvent(new SessionFinishedEvent(100L, true));

        try (final InputStream in = manager.read("recordings/healed.json"))
        {
            final String updatedJson = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(updatedJson.contains("\"target\" : \"#new-btn\""), "Healed action change must overwrite recording");
            assertTrue(updatedJson.contains("\"sourcePath\" : \"suite/fragments/home.steps\""), "Updated recording must persist sourcePath");
        }

        // In LLM_RECORDING mode, adding sourcePath without action edits still persists it
        final InMemoryResourceManager llmManager = new InMemoryResourceManager();
        final PlaybookStep legacyStep = new PlaybookStep("Open homepage");
        legacyStep.setSourceFile("home.steps");
        new PlaybookRecorder(llmManager, "recordings/rec.json", List.of(legacyStep), ExecutionMode.LLM_RECORDING)
            .onEvent(new SessionFinishedEvent(100L, true));

        final PlaybookStep recordedWithPath = new PlaybookStep("Open homepage");
        recordedWithPath.setSourceFile("home.steps");
        recordedWithPath.setSourcePath("suite/fragments/home.steps");
        new PlaybookRecorder(llmManager, "recordings/rec.json", List.of(recordedWithPath), ExecutionMode.LLM_RECORDING)
            .onEvent(new SessionFinishedEvent(100L, true));

        try (final InputStream in = llmManager.read("recordings/rec.json"))
        {
            final String recordedJson = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(recordedJson.contains("\"sourcePath\" : \"suite/fragments/home.steps\""));
        }
    }

    @Test
    public void testStepScopedReasoningSanitizationPreservesLiteralsAndRedactsUnreferencedSecrets() throws IOException
    {
        final InMemoryResourceManager manager = new InMemoryResourceManager();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("searchTerm", "table", false);
        sessionData.putDynamic("secret.pin", "9017", true);

        final ExecutionContext execContext = new ExecutionContext(sessionData);
        final PlaybookStep step = new PlaybookStep("Verify .products table shows \"Editable\"");
        step.setReasoning("Verified .products table shows Editable, order 82901749, leaked pin 9017");

        final PlaybookRecorder recorder = new PlaybookRecorder(manager, "recordings/scoped.json", List.of(step), ExecutionMode.LLM_RECORDING);
        recorder.writeRecording(execContext);

        try (final InputStream in = manager.read("recordings/scoped.json"))
        {
            final String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(json.contains(".products table shows Editable"));
            assertTrue(json.contains("82901749"));
            assertFalse(json.contains("leaked pin 9017"));
            assertTrue(json.contains("leaked pin [REDACTED]"));
        }
    }

    @Test
    public void testDefensiveSanitizationOfToolCallsActionsAndFailureReason() throws IOException
    {
        final InMemoryResourceManager manager = new InMemoryResourceManager();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("productName", "Running Shoes", false);
        sessionData.putDynamic("secret.pin", "9017", true);

        final ExecutionContext execContext = new ExecutionContext(sessionData);
        final PlaybookStep step = new PlaybookStep("Verify \"${productName}\" is in cart");
        step.setRawInstruction("Verify \"${productName}\" is in cart");
        step.setFailureReason("Failed near pin 9017");

        final var tcArgs = JsonNodeFactory.instance.objectNode()
            .put("selector", ".row:has-text('Running Shoes')")
            .put("expectedText", "Running Shoes");
        step.addToolCall(new ToolCall("tc1", "assert_text", tcArgs));
        step.setActions(new ArrayList<>(List.of(
            new Action("ASSERT_TEXT", ".row:has-text('Running Shoes')", List.of("Running Shoes"), "Verify 9017", ""))));

        final PlaybookRecorder recorder = new PlaybookRecorder(manager, "recordings/defensive.json", List.of(step), ExecutionMode.LLM_RECORDING);
        recorder.writeRecording(execContext);

        try (final InputStream in = manager.read("recordings/defensive.json"))
        {
            final String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(json.contains(".row:has-text('${productName}')"));
            assertTrue(json.contains("Failed near pin [REDACTED]"));
            assertFalse(json.contains("9017"));
        }
    }

    @Test
    public void testDoesNotTimeTravelFutureStoreVarsOrMutateCleanReplayWithHealingRecording() throws IOException
    {
        // 1. Recording mode: Step 2 putStored("itemCount", "ORD-12345") must NOT retroactively rewrite Step 1 literal "ORD-12345"
        final InMemoryResourceManager recManager = new InMemoryResourceManager();
        final SessionData recData = new SessionData();
        recData.putStored("itemCount", "ORD-12345", false);
        final ExecutionContext recCtx = new ExecutionContext(recData);

        final PlaybookStep step1 = new PlaybookStep("Verify order is \"ORD-12345\"");
        step1.setRawInstruction("Verify order is \"ORD-12345\"");
        step1.addToolCall(new ToolCall("tc1", "assert_text", JsonNodeFactory.instance.objectNode()
            .put("selector", "#qty").put("expectedText", "ORD-12345")));
        step1.setActions(new ArrayList<>(List.of(new Action("ASSERT_TEXT", "#qty", List.of("ORD-12345"), "Check qty", ""))));

        final PlaybookStep step2 = new PlaybookStep("Store order code as itemCount");
        step2.setRawInstruction("Store order code as itemCount");

        new PlaybookRecorder(recManager, "recordings/no_time_travel.json", List.of(step1, step2), ExecutionMode.LLM_RECORDING)
            .writeRecording(recCtx);

        try (final InputStream in = recManager.read("recordings/no_time_travel.json"))
        {
            final String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertFalse(json.contains("${itemCount}"), "Future STORE var must never retroactively rewrite earlier steps");
            assertTrue(json.contains("\"expectedText\" : \"ORD-12345\""));
        }

        // 2. REPLAY_WITH_HEALING with row-2 dataset ("chair") keeps literal "chair" untouched on unhealed steps
        final InMemoryResourceManager replayManager = new InMemoryResourceManager();
        final SessionData replayData = new SessionData();
        replayData.putDynamic("searchTerm", "chair", false);
        replayData.putDynamic("secret.pin", "9017", true);
        final ExecutionContext replayCtx = new ExecutionContext(replayData);

        final PlaybookStep existingStep = new PlaybookStep("Verify \"${searchTerm}\" and also \"chair\"");
        existingStep.setRawInstruction("Verify \"${searchTerm}\" and also \"chair\"");
        existingStep.addToolCall(new ToolCall("tc-a", "assert_text", JsonNodeFactory.instance.objectNode()
            .put("selector", "#echo").put("expectedText", "${searchTerm}")));
        existingStep.addToolCall(new ToolCall("tc-b", "assert_text", JsonNodeFactory.instance.objectNode()
            .put("selector", "#alt").put("expectedText", "chair")));
        existingStep.setActions(new ArrayList<>(List.of(
            new Action("ASSERT_TEXT", "#echo", List.of("${searchTerm}"), "Echo", ""),
            new Action("ASSERT_TEXT", "#alt", List.of("chair"), "Alt", ""))));
        existingStep.setDomFeatureVector(new DomFeatureVector(
            "span", "chair 9017", Set.of("alt"), Map.of("data-pin", "p-9017"), "span", "chair", "div", 0, 0, 0, 10, 10));

        final PlaybookRecorder healerRecorder = new PlaybookRecorder(
            replayManager, "recordings/healing_preserve.json", List.of(existingStep), ExecutionMode.REPLAY_WITH_HEALING);
        healerRecorder.writeRecording(replayCtx);

        try (final InputStream in = replayManager.read("recordings/healing_preserve.json"))
        {
            final String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(json.contains("\"expectedText\" : \"chair\""), "REPLAY_WITH_HEALING must not corrupt existing literal 'chair'");
            assertFalse(json.contains("9017"), "REPLAY_WITH_HEALING must still redact leaked secrets in DOM vector");
            assertTrue(json.contains("[REDACTED]"));
        }
    }

    @Test
    public void testRecorderNeverUnwindsStoredSensitiveVariableToPlaintext() throws IOException
    {
        for (final ExecutionMode mode : List.of(ExecutionMode.LLM_RECORDING, ExecutionMode.REPLAY_WITH_HEALING))
        {
            final InMemoryResourceManager manager = new InMemoryResourceManager();
            final SessionData sessionData = new SessionData();
            sessionData.putStored("secretToken", "TopSecret99", true);
            sessionData.putStored("storedPin", "9017", true);
            final ExecutionContext execCtx = new ExecutionContext(sessionData);

            final PlaybookStep storeStep = new PlaybookStep("Store runtime secret");
            storeStep.setRawInstruction("Store runtime secret");

            final PlaybookStep useStep = new PlaybookStep("Submit order");
            useStep.setRawInstruction("Submit order");
            useStep.addToolCall(new ToolCall("tc1", "fill", JsonNodeFactory.instance.objectNode()
                .put("selector", "#tok").put("text", "tok${secretToken}")));
            useStep.addToolCall(new ToolCall("tc2", "fill", JsonNodeFactory.instance.objectNode()
                .put("selector", "#pin").put("text", "82${storedPin}49")));
            useStep.setActions(new ArrayList<>(List.of(
                new Action("TYPE", "#tok", List.of("tok${secretToken}"), "Enter tok${secretToken}", ""),
                new Action("TYPE", "#pin", List.of("82${storedPin}49"), "Enter 82${storedPin}49", ""))));

            final PlaybookRecorder recorder = new PlaybookRecorder(
                manager, "recordings/stored_no_unwind_" + mode.name() + ".json", List.of(storeStep, useStep), mode);
            recorder.writeRecording(execCtx);

            try (final InputStream in = manager.read("recordings/stored_no_unwind_" + mode.name() + ".json"))
            {
                final String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                assertTrue(json.contains("tok${secretToken}"),
                    "Recorder must preserve ${secretToken} placeholder in mode " + mode);
                assertTrue(json.contains("82${storedPin}49"),
                    "Recorder must preserve ${storedPin} placeholder in mode " + mode);
                assertFalse(json.contains("TopSecret99"),
                    "Recorder must NEVER unwind stored secretToken to plaintext in mode " + mode);
                assertFalse(json.contains("82901749"),
                    "Recorder must NEVER unwind storedPin to plaintext in mode " + mode);
            }
        }
    }
}

