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
package org.neodymium.ai.pipeline;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.steps.ExecuteActionsStep;
import org.neodymium.ai.pipeline.structural.EndTryStep;
import org.neodymium.ai.session.AiSession;

/**
 * Thread-isolated execution context tracking the LIFO step execution queue,
 * session context, transient runtime variables, and active recording metadata.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public final class ExecutionContext
{
    private static final ThreadLocal<ExecutionContext> activeContext = new ThreadLocal<>();

    /**
     * Retrieves the thread-active ExecutionContext.
     *
     * @return the active context, or null if none is bound to the current thread
     */
    public static ExecutionContext getActiveContext()
    {
        return activeContext.get();
    }

    /**
     * Binds or unbinds the ExecutionContext to the current thread.
     *
     * @param context the context to bind, or null to unbind
     */
    public static void setActiveContext(final ExecutionContext context)
    {
        if (context == null)
        {
            activeContext.remove();
        }
        else
        {
            activeContext.set(context);
        }
    }

    /**
     * Context transient data map keys.
     */
    public static final String KEY_SESSION = "session";
    public static final String KEY_TARGET_EXECUTOR = "targetExecutor";
    public static final String KEY_LAST_LLM_RESULT = "lastLlmResult";
    public static final String KEY_LAST_STATE = "lastState";
    public static final String KEY_PRE_ACTION_STATE = "preActionState";
    public static final String KEY_POST_ACTION_STATE = "postActionState";
    public static final String KEY_RECORDING = "recording";
    public static final String KEY_RESOURCE_MANAGER = "resourceManager";
    public static final String KEY_PLAYBOOK_PARSER = "playbookParser";
    public static final String KEY_RUNTIME_INCLUDE_STACK = "runtimeIncludeStack";
    public static final String KEY_CURRENT_PLAYBOOK_IDENTIFIER = "currentPlaybookIdentifier";
    public static final String KEY_CURRENT_PLAYBOOK_STEP = "currentPlaybookStep";
    public static final String KEY_CURRENT_INSTRUCTION = "currentInstruction";
    public static final String KEY_ACTIVE_PROMPT = "activePrompt";
    public static final String KEY_CURRENT_STEP_ACTIONS = "currentStepActions";
    public static final String KEY_VERIFICATION_TOKEN_USAGE = "verificationTokenUsage";
    public static final String KEY_STANDARD_TOKEN_USAGE = "standardTokenUsage";
    public static final String KEY_JUDGE_TOKEN_USAGE = "judgeTokenUsage";
    public static final String KEY_RCA_TOKEN_USAGE = "rcaTokenUsage";
    public static final String KEY_STANDARD_CALL_COUNT = "standardCallCount";
    public static final String KEY_VERIFICATION_CALL_COUNT = "verificationCallCount";
    public static final String KEY_JUDGE_CALL_COUNT = "judgeCallCount";
    public static final String KEY_RCA_CALL_COUNT = "rcaCallCount";
    public static final String KEY_TOTAL_LLM_CALLS = "totalLlmCalls";
    public static final String KEY_TOTAL_REPLAYS = "totalReplays";
    public static final String KEY_CURRENT_CONTEXT_LEVEL = "currentContextLevel";
    public static final String KEY_SEMANTIC_DIFF_SUMMARY = "semanticDiffSummary";
    public static final String KEY_VISUAL_RCA_EXPLANATION = "visualRcaExplanation";
    public static final String KEY_VISUAL_RCA_SUMMARY = "visualRcaSummary";
    public static final String KEY_VISUAL_RCA_RESULT = "visualRcaResult";
    public static final String KEY_EXECUTION_MODE = "executionMode";
    public static final String KEY_CONFIGURED_EXECUTION_MODE = "configuredExecutionMode";
    public static final String KEY_LAST_EXECUTION_ERROR = "lastExecutionError";
    public static final String KEY_MANAGED_LIFECYCLE = "playbook.managedLifecycle";
    public static final String KEY_MANAGED_START_TIME = "playbook.managedStartTime";
    public static final String KEY_SESSION_FINISHED_HANDLED = "sessionFinishedHandled";
    public static final String KEY_ACTIVE_DATASET_LABEL = "activeDatasetLabel";
    public static final String KEY_PLAYBOOK = "playbook";
    public static final String KEY_ACTIVE_MODEL = "activeModel";
    public static final String KEY_EXECUTION_WARNINGS = "executionWarnings";
    public static final String KEY_VERIFICATION_WARNINGS = "verificationWarnings";
    public static final String KEY_YAML_MISMATCH_WARNING = "yamlMismatchWarning";
    public static final String KEY_IS_HEALED_STEP = "isHealedStep";
    public static final String KEY_PRE_HEALING_TARGETS = "preHealingTargets";
    public static final String KEY_INTERNAL_CACHE_HITS = "internalCacheHits";
    public static final String KEY_TOKEN_BUDGET_INPUT = "tokenBudgetInput";
    public static final String KEY_TOKEN_BUDGET_OUTPUT = "tokenBudgetOutput";
    public static final String KEY_PLAYBOOK_LINTER_FINDINGS = "playbookLinterFindings";
    public static final String KEY_LINTER_TOKEN_USAGE = "linterTokenUsage";
    public static final String KEY_LINTER_CALL_COUNT = "linterCallCount";
    public static final String KEY_POST_FLIGHT_LINTER_FINDINGS = "postFlightLinterFindings";
    public static final String KEY_POST_FLIGHT_LINTER_TOKEN_USAGE = "postFlightLinterTokenUsage";
    public static final String KEY_POST_FLIGHT_LINTER_CALL_COUNT = "postFlightLinterCallCount";
    public static final String KEY_SCENARIO_DESCRIPTION = "scenarioDescription";
    public static final String KEY_INTERNAL_MILESTONES = "internalMilestones";
    public static final String KEY_PRE_CLICK_COORD_TILE_MATRIX = "preClickCoordTileMatrix";
    public static final String KEY_TOTAL_INTERACTIVE_PAUSE_MS = "totalInteractivePauseMs";
    public static final String KEY_STEP_INTERACTIVE_PAUSE_MS = "stepInteractivePauseMs";
    public static final String KEY_TOTAL_JUDGE_DURATION_MS = "totalJudgeDurationMs";
    public static final String KEY_STEP_JUDGE_DURATION_MS = "stepJudgeDurationMs";
    /**
     * Bounded list of recent completed steps' observed DOM selectors for cross-step reference.
     */
    public static final String KEY_RECENT_STEP_TARGETS = "recentStepTargets";

    /**
     * The LIFO execution stack containing steps yet to be processed.
     */
    private final Deque<PipelineStep> runStack = new ArrayDeque<>();

    /**
     * The active session data container.
     */
    private final SessionData sessionData;

    /**
     * The try-catch blocks hierarchy stack.
     */
    private final Deque<PipelineStep> tryCatchStack = new ArrayDeque<>();

    /**
     * Thread-safe map for transient runtime state/variables.
     */
    private final Map<String, Object> transientData = new ConcurrentHashMap<>();

    /**
     * Thread-safe map containing recording/auditing metadata.
     */
    private final Map<String, Object> recordingMetadata = new ConcurrentHashMap<>();

    /**
     * The system time in milliseconds when this execution context was initialized.
     */
    private final long startTimeMs = System.currentTimeMillis();

    /**
     * The name of the execution thread that initialized this execution context.
     */
    private final String threadName = Thread.currentThread().getName();

    /**
     * Constructs an ExecutionContext with the specified session variables.
     *
     * @param sessionData the active session data
     */
    public ExecutionContext(final SessionData sessionData)
    {
        this.sessionData = sessionData;
    }

    /**
     * Returns the execution start timestamp in milliseconds.
     *
     * @return start timestamp in milliseconds
     */
    public long getStartTimeMs()
    {
        return this.startTimeMs;
    }

    /**
     * Returns the name of the thread that initialized this execution context.
     *
     * @return execution thread name
     */
    public String getThreadName()
    {
        return this.threadName;
    }

    /**
     * Pushes a step onto the LIFO execution stack.
     *
     * @param step the step to push
     */
    public void pushStep(final PipelineStep step)
    {
        if (step != null)
        {
            this.runStack.push(step);
        }
    }

    /**
     * Pops the top step from the execution stack.
     *
     * @return the popped step, or null if the stack is empty
     */
    public PipelineStep popStep()
    {
        return this.runStack.isEmpty() ? null : this.runStack.pop();
    }

    /**
     * Peeks at the top step of the execution stack without removing it.
     *
     * @return the top step, or null if the stack is empty
     */
    public PipelineStep peekStep()
    {
        return this.runStack.peek();
    }

    /**
     * Checks if the execution stack contains any remaining steps.
     *
     * @return true if steps exist, false otherwise
     */
    public boolean hasSteps()
    {
        return !this.runStack.isEmpty();
    }

    /**
     * Retrieves the session data container.
     *
     * @return the session data
     */
    public SessionData getSessionData()
    {
        return this.sessionData;
    }

    /**
     * Retrieves the thread-safe transient data map.
     *
     * @return the transient data map
     */
    public Map<String, Object> getTransientData()
    {
        return this.transientData;
    }

    /**
     * Retrieves the thread-safe recording metadata map.
     *
     * @return the recording metadata map
     */
    public Map<String, Object> getRecordingMetadata()
    {
        return this.recordingMetadata;
    }

    /**
     * Pushes a try-catch step onto the active try-catch hierarchy stack.
     *
     * @param tryCatch the try-catch step
     */
    public void pushTryCatch(final PipelineStep tryCatch)
    {
        if (tryCatch != null)
        {
            this.tryCatchStack.push(tryCatch);
        }
    }

    /**
     * Pops the top try-catch step from the active hierarchy stack.
     *
     * @return the popped try-catch step, or null if empty
     */
    public PipelineStep popTryCatch()
    {
        return this.tryCatchStack.isEmpty() ? null : this.tryCatchStack.pop();
    }

    /**
     * Peeks at the active try-catch step at the top of the hierarchy stack.
     *
     * @return the active try-catch step, or null if none
     */
    public PipelineStep peekTryCatch()
    {
        return this.tryCatchStack.isEmpty() ? null : this.tryCatchStack.peek();
    }

    /**
     * Discards all pending steps on the execution stack up to and including the
     * boundary marker matching the specified try-catch block.
     *
     * @param tryCatch the try-catch block to discard steps for
     */
    public void discardStepsUpToTryCatch(final PipelineStep tryCatch)
    {
        while (!this.runStack.isEmpty())
        {
            final PipelineStep popped = this.runStack.pop();
            if (popped instanceof EndTryStep endTry)
            {
                if (endTry.getTryCatchStep() == tryCatch)
                {
                    break;
                }
            }
        }
    }

    /**
     * Clears all pending steps and any active try-catch scopes from the execution stacks.
     */
    public void clearSteps()
    {
        this.runStack.clear();
        this.tryCatchStack.clear();
    }

    /**
     * Records an interactive pause duration, updating the step and session pause accumulators,
     * and compensating timestamps on the current active playbook step and its sub-steps.
     *
     * @param durationMs the pause duration in milliseconds
     */
    public void recordInteractivePause(final long durationMs)
    {
        if (durationMs <= 0)
        {
            return;
        }
        final Long currentStepPause = (Long) this.transientData.getOrDefault(KEY_STEP_INTERACTIVE_PAUSE_MS, 0L);
        this.transientData.put(KEY_STEP_INTERACTIVE_PAUSE_MS, currentStepPause + durationMs);

        final Long currentTotalPause = (Long) this.transientData.getOrDefault(KEY_TOTAL_INTERACTIVE_PAUSE_MS, 0L);
        this.transientData.put(KEY_TOTAL_INTERACTIVE_PAUSE_MS, currentTotalPause + durationMs);

        final Object currentStepObj = this.transientData.get(KEY_CURRENT_PLAYBOOK_STEP);
        if (currentStepObj instanceof PlaybookStep step && step.getStartTimeMs() != null)
        {
            step.setStartTimeMs(step.getStartTimeMs() + durationMs);
            if (step.hasSubSteps())
            {
                for (final PlaybookStep sub : step.getSubSteps())
                {
                    if (sub.getStartTimeMs() != null)
                    {
                        sub.setStartTimeMs(sub.getStartTimeMs() + durationMs);
                    }
                }
            }
        }
    }

    /**
     * Resets the step-level interactive pause accumulator for the start of a new step.
     */
    public void resetStepInteractivePause()
    {
        this.transientData.put(KEY_STEP_INTERACTIVE_PAUSE_MS, 0L);
    }

    /**
     * Returns the cumulative interactive pause duration for the active step in milliseconds.
     *
     * @return step pause duration in milliseconds
     */
    public long getStepInteractivePauseMs()
    {
        return (Long) this.transientData.getOrDefault(KEY_STEP_INTERACTIVE_PAUSE_MS, 0L);
    }

    /**
     * Returns the cumulative interactive pause duration for the entire session in milliseconds.
     *
     * @return total session pause duration in milliseconds
     */
    public long getTotalInteractivePauseMs()
    {
        return (Long) this.transientData.getOrDefault(KEY_TOTAL_INTERACTIVE_PAUSE_MS, 0L);
    }

    /**
     * Records Quality Judge deliberation duration in milliseconds, updating the step and session
     * Judge duration accumulators without shifting {@code step.startTimeMs} so report timings
     * remain accurate.
     *
     * @param durationMs the Judge deliberation duration in milliseconds
     */
    public void recordJudgeDuration(final long durationMs)
    {
        if (durationMs <= 0L)
        {
            return;
        }
        this.transientData.merge(
                KEY_STEP_JUDGE_DURATION_MS,
                durationMs,
                (existing, added) -> (existing instanceof final Number num ? num.longValue() : 0L) + ((Number) added).longValue());
        this.transientData.merge(
                KEY_TOTAL_JUDGE_DURATION_MS,
                durationMs,
                (existing, added) -> (existing instanceof final Number num ? num.longValue() : 0L) + ((Number) added).longValue());
    }

    /**
     * Resets the step-level Quality Judge deliberation duration accumulator for the start of a new step.
     */
    public void resetStepJudgeDuration()
    {
        this.transientData.put(KEY_STEP_JUDGE_DURATION_MS, 0L);
    }

    /**
     * Returns the cumulative Quality Judge deliberation duration for the active step in milliseconds.
     *
     * @return step Judge deliberation duration in milliseconds
     */
    public long getStepJudgeDurationMs()
    {
        final Object val = this.transientData.get(KEY_STEP_JUDGE_DURATION_MS);
        return val instanceof final Number num ? num.longValue() : 0L;
    }

    /**
     * Returns the cumulative Quality Judge deliberation duration for the entire session in milliseconds.
     *
     * @return total session Judge deliberation duration in milliseconds
     */
    public long getTotalJudgeDurationMs()
    {
        final Object val = this.transientData.get(KEY_TOTAL_JUDGE_DURATION_MS);
        return val instanceof final Number num ? num.longValue() : 0L;
    }

    /**
     * Updates the remaining playbook steps on the execution stack.
     * Preserves intra-step boundary hooks (e.g. end-hook, verification, or try-catch markers)
     * and sub-steps of the active parent step currently at the top of the stack, removes any
     * obsolete pending top-level {@link PlaybookPipelineStep}s, and schedules the new sequence
     * of remaining steps in order.
     *
     * @param remainingSteps the updated list of remaining playbook steps to execute
     * @param session the active AI session
     */
    public void updateRemainingPlaybookSteps(final List<PlaybookStep> remainingSteps, final AiSession session)
    {
        final List<PipelineStep> preserved = new ArrayList<>();
        while (!this.runStack.isEmpty())
        {
            final PipelineStep top = this.runStack.peek();
            if (top instanceof PlaybookPipelineStep pps)
            {
                final PlaybookStep pbStep = pps.getPlaybookStep();
                if (pbStep == null || pbStep.getParent() == null)
                {
                    // Top-level playbook step found; stop preserving
                    break;
                }
            }
            preserved.add(this.runStack.pop());
        }
        this.runStack.clear();
        if (remainingSteps != null)
        {
            for (int i = remainingSteps.size() - 1; i >= 0; i--)
            {
                final PlaybookStep s = remainingSteps.get(i);
                if (s != null)
                {
                    this.runStack.push(ExecuteActionsStep.mapPlaybookStepToPipelineStep(s, session, this));
                }
            }
        }
        for (int i = preserved.size() - 1; i >= 0; i--)
        {
            this.runStack.push(preserved.get(i));
        }
    }
}
