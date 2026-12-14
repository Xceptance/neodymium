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

import com.codeborne.selenide.Configuration;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.event.ExecutionListener;
import org.neodymium.ai.event.InteractiveConsoleListener;
import org.neodymium.ai.event.structural.StateCapturedEvent;
import org.neodymium.ai.event.structural.StepFinishedEvent;
import org.neodymium.ai.event.structural.StepStartedEvent;
import org.neodymium.ai.executor.SutState;
import org.neodymium.ai.executor.TargetExecutor;
import org.neodymium.ai.executor.selenide.plugins.ClickAction;
import org.neodymium.ai.model.ContextLevel;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ConclusiveFailureException;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.pipeline.ExpectedBugNotReproducedException;
import org.neodymium.ai.pipeline.HealingRequiredException;
import org.neodymium.ai.pipeline.PipelineException;
import org.neodymium.ai.pipeline.PipelineStep;
import org.neodymium.ai.pipeline.PlaybookPipelineStep;
import org.neodymium.ai.pipeline.StepStats;
import org.neodymium.ai.pipeline.structural.SequenceStep;
import org.neodymium.ai.pipeline.structural.TryCatchStep;
import org.neodymium.ai.prompt.DefaultActionSanitizer;
import org.neodymium.ai.prompt.LlmSanitizerHelper;
import org.neodymium.ai.replay.IncompatiblePlaybookSchemaException;
import org.neodymium.ai.replay.PlaybookToolReplayer;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.tool.SimpleToolContext;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolRegistry;
import org.neodymium.ai.tool.browser.BrowserToolProvider;
import org.neodymium.ai.util.DomQuiescenceWatcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Factory utility providing playbook step mapping to unified tooling execution pipelines.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public final class ExecuteActionsStep
{
    private static final Logger LOGGER = LoggerFactory.getLogger(ExecuteActionsStep.class);

    /**
     * Private constructor to prevent instantiation of utility factory class.
     */
    private ExecuteActionsStep()
    {
    }

    /**
     * Maps a parsed {@link PlaybookStep} to an executable {@link PipelineStep} tree wired with
     * unified tooling execution, baseline gating, outcome verification,
     * and self-healing.
     *
     * @param step the parsed playbook step
     * @param session the active AI session
     * @param context the execution context
     * @return the mapped pipeline step
     */
    public static PipelineStep mapPlaybookStepToPipelineStep(
        final PlaybookStep step,
        final AiSession session,
        final ExecutionContext context
    )
    {
        if (step == null)
        {
            return new PlaybookPipelineStep()
            {
                @Override
                public void execute(final ExecutionContext c) throws PipelineException
                {
                }

                @Override
                public PlaybookStep getPlaybookStep()
                {
                    return null;
                }
            };
        }

        final boolean isInclude = step.getInstruction() != null
            && (step.getInstruction().trim().startsWith("_include:") || step.getInstruction().trim().startsWith("include:"));
        final boolean parentHasToolCalls = step.getToolCalls() != null && !step.getToolCalls().isEmpty();
        final boolean hasSubStepToolCalls = step.getSubSteps() != null && step.getSubSteps().stream()
            .anyMatch(sub -> sub.getToolCalls() != null && !sub.getToolCalls().isEmpty());
        final boolean isLegacySubStepReplay = !parentHasToolCalls && hasSubStepToolCalls;

        final ExecutionMode effectiveExecutionMode = context != null
            ? (ExecutionMode) context.getTransientData().computeIfAbsent(ExecutionContext.KEY_EXECUTION_MODE, k -> AiConfiguration.getInstance().getExecutionMode())
            : AiConfiguration.getInstance().getExecutionMode();
        final boolean isReplayStep = effectiveExecutionMode != null && effectiveExecutionMode.isReplay() && !step.isNoReplay();

        // If the step is an include file, a recorded sub-step replay, or a legacy replay, schedule the sub-steps in sequence
        if ((isInclude || isLegacySubStepReplay || (isReplayStep && hasSubStepToolCalls)) && step.getSubSteps() != null && !step.getSubSteps().isEmpty())
        {
            return new PlaybookPipelineStep()
            {
                @Override
                public void execute(final ExecutionContext contextState) throws PipelineException
                {
                contextState.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);
                step.setStatus(PlaybookStepStatus.RUNNING);
                final long parentStartTime = System.currentTimeMillis();
                step.setStartTimeMs(parentStartTime);
                final String rawInstruction = step.getRawInstruction();
                final String resolvedInstruction = (contextState.getSessionData() != null && rawInstruction != null)
                    ? contextState.getSessionData().resolveAvailableNonSensitiveVariables(rawInstruction)
                    : rawInstruction;
                contextState.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", resolvedInstruction);
                contextState.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, rawInstruction);

                final Object statsListObj = contextState.getTransientData().get("execution.stepStatsList");
                @SuppressWarnings("unchecked")
                final List<StepStats> allStats = statsListObj instanceof List<?> list
                    ? (List<StepStats>) list
                    : new ArrayList<>();
                if (statsListObj == null)
                {
                    contextState.getTransientData().put("execution.stepStatsList", allStats);
                }

                @SuppressWarnings("unchecked")
                final Map<PlaybookStep, StepStats> stepStatsMap =
                    (Map<PlaybookStep, StepStats>) contextState.getTransientData()
                        .computeIfAbsent("execution.stepStatsMap", k -> new HashMap<>());

                final ExecutionMode executionMode = (ExecutionMode) contextState.getTransientData().get(ExecutionContext.KEY_EXECUTION_MODE);
                final boolean isReplayStats = executionMode != null && executionMode.isReplay() && !step.isNoReplay();
                final StepStats parentStats = getOrCreateStatsForStep(step, parentStartTime, isReplayStats, stepStatsMap, allStats, contextState);

                if (session != null && session.getEventBus() != null)
                {
                    @SuppressWarnings("unchecked")
                    final List<PlaybookStep> flatSteps = (List<PlaybookStep>) contextState.getTransientData().get("playbook.flatSteps");
                    @SuppressWarnings("unchecked")
                    final List<PlaybookStep> playbookSteps = (List<PlaybookStep>) contextState.getTransientData().get("playbook.steps");
                    final int stepIndex = resolveStepIndex(step, step, flatSteps, playbookSteps);
                    session.getEventBus().dispatch(new StepStartedEvent(step, Math.max(0, stepIndex)));
                }

                final PipelineStep finishParent = c ->
                {
                    PlaybookStepStatus finalStatus = PlaybookStepStatus.SUCCESS;
                    for (final PlaybookStep sub : step.getSubSteps())
                    {
                        if (sub.getStatus() == PlaybookStepStatus.FAILED && !sub.isOptional())
                        {
                            finalStatus = PlaybookStepStatus.FAILED;
                            break;
                        }
                        else if (sub.getStatus() == PlaybookStepStatus.HEALED && finalStatus != PlaybookStepStatus.FAILED)
                        {
                            finalStatus = PlaybookStepStatus.HEALED;
                        }
                    }
                    step.setStatus(finalStatus);
                    final long parentDuration = System.currentTimeMillis() - parentStartTime;
                    step.setDurationMs(parentDuration);
                    if (parentStats != null)
                    {
                        parentStats.setDurationMs(parentDuration);
                    }
                    if (step.getActions().isEmpty())
                    {
                        final List<Action> aggregated = new ArrayList<>();
                        for (int i = 0; i < step.getSubSteps().size(); i++)
                        {
                            final PlaybookStep sub = step.getSubSteps().get(i);
                            if (sub.getActions() != null)
                            {
                                for (final Action act : sub.getActions())
                                {
                                    if (act.getSubStepIndex() == null)
                                    {
                                        act.setSubStepIndex(i);
                                        act.setSubStepInstruction(sub.getInstruction());
                                    }
                                    aggregated.add(act);
                                }
                            }
                        }
                        if (!aggregated.isEmpty())
                        {
                            step.setActions(aggregated);
                        }
                    }
                    if (session != null && session.getEventBus() != null)
                    {
                        session.getEventBus().dispatch(new StepFinishedEvent(step, finalStatus));
                    }
                };

                final boolean hasCorruptedClonedCalls = parentHasToolCalls
                    && step.getSubSteps().size() > 1
                    && step.getSubSteps().stream().filter(sub -> sub.getToolCalls() != null && sub.getToolCalls().size() == step.getToolCalls().size()).count() > 1;
                if (hasCorruptedClonedCalls)
                {
                    AgentToolLoopStep.partitionToolCallsAndActions(step.getSubSteps(), step.getToolCalls(), step.getActions());
                }

                contextState.pushStep(finishParent);
                for (int i = step.getSubSteps().size() - 1; i >= 0; i--)
                {
                    final PlaybookStep child = step.getSubSteps().get(i);
                    if (child.getParent() == null)
                    {
                        child.setParent(step);
                    }
                    contextState.pushStep(mapPlaybookStepToPipelineStep(child, session, contextState));
                }
            }

            @Override
            public PlaybookStep getPlaybookStep()
            {
                return step;
            }
        };
    }

        // For leaf steps (or compound turn groups), return a pipeline step wrapper setting the active instruction and pushing execution loop
        return new PlaybookPipelineStep()
        {
            @Override
            public void execute(final ExecutionContext contextState) throws PipelineException
            {
            final PlaybookStepStatus initialStepStatus = step.getStatus();
            contextState.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);
            contextState.resetStepInteractivePause();
            contextState.resetStepJudgeDuration();
            step.setStatus(PlaybookStepStatus.RUNNING);
            final String rawInstruction = step.hasSubSteps() ? step.getFullInstruction() : step.getRawInstruction();
            final String resolvedInstruction;
            if (contextState.getSessionData() != null && rawInstruction != null)
            {
                if (!step.hasSubSteps())
                {
                    resolvedInstruction = contextState.getSessionData().resolveNonSensitiveVariables(rawInstruction);
                }
                else
                {
                    resolvedInstruction = contextState.getSessionData().resolveAvailableNonSensitiveVariables(rawInstruction);
                }
            }
            else
            {
                resolvedInstruction = rawInstruction;
            }
            final String preparedInstruction = prepareInstruction(resolvedInstruction);
            contextState.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", resolvedInstruction);
            contextState.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, preparedInstruction);
            contextState.getTransientData().remove("KEY_IN_CONTINUATION_LOOP");
            contextState.getTransientData().remove(ExecutionContext.KEY_IS_HEALED_STEP);
            if (step.hasSubSteps())
            {
                final List<String> milestones = new ArrayList<>();
                for (final PlaybookStep sub : step.getSubSteps())
                {
                    final String subInst = sub.getInstruction();
                    if (subInst != null && !subInst.isBlank())
                    {
                        final String resolvedSub = contextState.getSessionData() != null
                            ? contextState.getSessionData().resolveAvailableNonSensitiveVariables(subInst)
                            : subInst;
                        milestones.add(resolvedSub.trim());
                    }
                }
                contextState.getTransientData().put(ExecutionContext.KEY_INTERNAL_MILESTONES, milestones);
            }
            else
            {
                contextState.getTransientData().remove(ExecutionContext.KEY_INTERNAL_MILESTONES);
            }

            final boolean stepNoReplay = step.isNoReplay();
            contextState.getTransientData().put("KEY_CURRENT_STEP_NO_REPLAY", stepNoReplay);

            final Long stepTimeoutMs = step.getTimeoutMs();
            if (stepTimeoutMs != null && stepTimeoutMs > 0)
            {
                contextState.getTransientData().put("KEY_ORIG_SELENIDE_TIMEOUT", Configuration.timeout);
                Configuration.timeout = stepTimeoutMs;
            }

            @SuppressWarnings("unchecked")
            List<StepStats> allStats = (List<StepStats>) contextState.getTransientData().get("execution.stepStatsList");
            if (allStats == null)
            {
                allStats = new ArrayList<>();
                contextState.getTransientData().put("execution.stepStatsList", allStats);
            }

            @SuppressWarnings("unchecked")
            final Map<PlaybookStep, StepStats> stepStatsMap =
                (Map<PlaybookStep, StepStats>) contextState.getTransientData()
                    .computeIfAbsent("execution.stepStatsMap", k -> new HashMap<>());

            final ExecutionMode executionMode = (ExecutionMode) contextState.getTransientData().get(ExecutionContext.KEY_EXECUTION_MODE);
            final boolean isReplayStats = executionMode != null && executionMode.isReplay() && !stepNoReplay;
            final long stepStartTime = System.currentTimeMillis();
            step.setStartTimeMs(stepStartTime);
            contextState.getTransientData().put("KEY_STEP_START_TIME", stepStartTime);

            if (executionMode != null && !executionMode.isReplay())
            {
                final Long lastStepEndTime = (Long) contextState.getTransientData().get("KEY_LAST_STEP_END_TIME");
                if (lastStepEndTime != null && step.getDelayMs() == null)
                {
                    step.setDelayMs(Math.max(0L, stepStartTime - lastStepEndTime));
                }
            }

            final StepStats stats = getOrCreateStatsForStep(step, stepStartTime, isReplayStats, stepStatsMap, allStats, contextState);
            contextState.getTransientData().put("KEY_CURRENT_STEP_STATS", stats);

            ContextLevel initialLevel = AiConfiguration.getInstance().getContextLevel();

            final boolean hasVisualFull = PlaybookStep.VISUAL_FULL_PATTERN.matcher(resolvedInstruction).find();
            final boolean hasLayout = PlaybookStep.LAYOUT_PATTERN.matcher(resolvedInstruction).find();
            final boolean hasVisual = PlaybookStep.VISUAL_PATTERN.matcher(resolvedInstruction).find();
            final boolean hasHint = PlaybookStep.HINT_PATTERN.matcher(resolvedInstruction).find();
            final boolean hasMarker = (step != null && step.isMarker())
                || PlaybookStep.MARKER_PATTERN.matcher(resolvedInstruction).find()
                || (step != null && step.getRawInstruction() != null && PlaybookStep.MARKER_PATTERN.matcher(step.getRawInstruction()).find());

            final boolean isFullPageTag = hasVisualFull || hasLayout;
            contextState.getTransientData().put("KEY_IS_FULL_PAGE_SCREENSHOT", isFullPageTag);

            if (hasMarker)
            {
                initialLevel = ContextLevel.VISUAL_LEAN;
            }
            else if (hasVisualFull || hasVisual)
            {
                initialLevel = ContextLevel.VISUAL;
            }
            else if (hasLayout)
            {
                initialLevel = ContextLevel.VISUAL_RICH;
            }
            else if (hasHint)
            {
                initialLevel = ContextLevel.HINT;
            }

            if (step.getContextLevel() != null && !step.getContextLevel().isBlank())
            {
                initialLevel = ContextLevel.fromString(step.getContextLevel(), initialLevel);
            }

            @SuppressWarnings("unchecked")
            final List<PlaybookStep> flatSteps = (List<PlaybookStep>) contextState.getTransientData().get("playbook.flatSteps");
            @SuppressWarnings("unchecked")
            final List<PlaybookStep> playbookSteps = (List<PlaybookStep>) contextState.getTransientData().get("playbook.steps");

            if (session != null && session.getEventBus() != null)
            {
                final PlaybookStep targetForIndex = step.getParent() != null ? step.getParent() : step;
                final int stepIndex = resolveStepIndex(step, targetForIndex, flatSteps, playbookSteps);
                session.getEventBus().dispatch(new StepStartedEvent(step, Math.max(0, stepIndex)));
            }

            InteractiveConsoleListener interactiveListener = null;
            if (session != null && session.getEventBus() != null)
            {
                for (final ExecutionListener listener : session.getEventBus().getListeners())
                {
                    if (listener instanceof InteractiveConsoleListener icl && icl.isInteractive())
                    {
                        interactiveListener = icl;
                        break;
                    }
                }
            }

            final boolean hasRecordedCalls = (step.getToolCalls() != null && !step.getToolCalls().isEmpty())
                || (step.getActions() != null && !step.getActions().isEmpty())
                || (initialStepStatus != null && initialStepStatus != PlaybookStepStatus.PENDING)
                || (step.getRecordedStatus() != null && step.getRecordedStatus() != PlaybookStepStatus.PENDING);
            if (hasRecordedCalls && interactiveListener != null && !interactiveListener.isAutoRun())
            {
                final String userAction = interactiveListener.pauseBeforeActionExecution(contextState, step);
                final boolean isRescheduled = "RESCHEDULE".equalsIgnoreCase(userAction)
                    || Boolean.TRUE.equals(contextState.getTransientData().remove("KEY_STEP_RESCHEDULED"));
                if ("REWIND".equalsIgnoreCase(userAction) || isRescheduled)
                {
                    return;
                }
                if ("SKIP".equalsIgnoreCase(userAction) || step.getStatus() == PlaybookStepStatus.SKIPPED)
                {
                    final String safeInstructionForLog = LlmSanitizerHelper.maskSensitiveForDisplay(resolvedInstruction, contextState.getSessionData());
                    if (step.getParent() != null)
                    {
                        final String safeParentForLog = LlmSanitizerHelper.maskSensitiveForDisplay(step.getParent().getInstruction(), contextState.getSessionData());
                        LOGGER.warn("   ⏭️ Skipping sub-step execution per user request: \"{}\" (Parent include: \"{}\", includeFile={})",
                            safeInstructionForLog, safeParentForLog, step.getSourceFile());
                    }
                    else
                    {
                        LOGGER.info("   ⏭️ Skipping step execution per user request: \"{}\"", safeInstructionForLog);
                    }
                    if (session != null && session.getEventBus() != null)
                    {
                        session.getEventBus().dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SKIPPED));
                    }
                    return;
                }
                final boolean stepEditedDuringPause = "EDIT".equalsIgnoreCase(userAction)
                    || "UPDATE_STEP".equalsIgnoreCase(userAction)
                    || "SAVE_STEP".equalsIgnoreCase(userAction)
                    || Boolean.TRUE.equals(contextState.getTransientData().remove("KEY_STEP_EDITED"));
                if (stepEditedDuringPause)
                {
                    step.setRecordedStatus(null);
                    step.setScreenshotHash(null);
                    step.setNoReplay(true);
                    contextState.getTransientData().put("KEY_CURRENT_STEP_NO_REPLAY", true);
                    contextState.getTransientData().put(ExecutionContext.KEY_IS_HEALED_STEP, true);
                }
                final String currentRaw = step.hasSubSteps() ? step.getFullInstruction() : step.getInstruction();
                final String currentResolved = (contextState.getSessionData() != null && currentRaw != null)
                    ? (step.hasSubSteps() ? contextState.getSessionData().resolveAvailableNonSensitiveVariables(currentRaw) : contextState.getSessionData().resolveNonSensitiveVariables(currentRaw))
                    : currentRaw;
                final String currentPrepared = prepareInstruction(currentResolved);
                contextState.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", currentResolved);
                contextState.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, currentPrepared);
            }

            if (step.getStatus() == PlaybookStepStatus.SKIPPED)
            {
                final String safeInstructionForLog = LlmSanitizerHelper.maskSensitiveForDisplay(resolvedInstruction, contextState.getSessionData());
                if (step.getParent() != null)
                {
                    final String safeParentForLog = LlmSanitizerHelper.maskSensitiveForDisplay(step.getParent().getInstruction(), contextState.getSessionData());
                    LOGGER.warn("   ⏭️ Skipping sub-step execution per user request: \"{}\" (Parent include: \"{}\", includeFile={})",
                        safeInstructionForLog, safeParentForLog, step.getSourceFile());
                }
                else
                {
                    LOGGER.info("   ⏭️ Skipping step execution per user request: \"{}\"", safeInstructionForLog);
                }
                if (session != null && session.getEventBus() != null)
                {
                    session.getEventBus().dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SKIPPED));
                }
                return;
            }

            final String safeInstructionForLog = LlmSanitizerHelper.maskSensitiveForDisplay(resolvedInstruction, contextState.getSessionData());
            LOGGER.debug("================================================================================");
            if (step.getParent() != null && flatSteps != null)
            {
                final int parentIdx = flatSteps.indexOf(step.getParent()) + 1;
                final int subIdx = step.getParent().getSubSteps().indexOf(step) + 1;
                LOGGER.debug("▶ [Step {}.{}] Instruction: \"{}\"", parentIdx, subIdx, safeInstructionForLog);
            }
            else if (flatSteps != null)
            {
                final int idx = flatSteps.indexOf(step) + 1;
                LOGGER.debug("▶ [Step {}] Instruction: \"{}\"", idx, safeInstructionForLog);
            }
            else
            {
                LOGGER.debug("▶ Instruction: \"{}\"", safeInstructionForLog);
            }
            LOGGER.debug("       Location:    {}:{}", step.getSourceFile(), step.getLineNumber());

            final List<String> flags = new ArrayList<>();
            if (step.isOptional()) flags.add("optional");
            if (step.isBug()) flags.add("bug");
            if (step.isNoHealing()) flags.add("noHealing");
            if (step.isNoReplay()) flags.add("noReplay");
            if (step.isContinueOnError()) flags.add("continueOnError");
            if (!flags.isEmpty())
            {
                LOGGER.debug("       Flags:       {}", flags);
            }
            contextState.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, initialLevel);
            step.setContextLevel(initialLevel.name());

            final ExecutionMode mode = (ExecutionMode) contextState.getTransientData()
                .computeIfAbsent(ExecutionContext.KEY_EXECUTION_MODE, k -> AiConfiguration.getInstance().getExecutionMode());

            final boolean currentStepNoReplay = stepNoReplay || step.isNoReplay()
                || Boolean.TRUE.equals(contextState.getTransientData().get("KEY_CURRENT_STEP_NO_REPLAY"));
            final boolean hasRecordedContent = !currentStepNoReplay && ((step.getToolCalls() != null && !step.getToolCalls().isEmpty())
                || (step.getScreenshotHash() != null && !step.getScreenshotHash().isEmpty())
                || (initialStepStatus != null && initialStepStatus != PlaybookStepStatus.PENDING)
                || (step.getRecordedStatus() != null && step.getRecordedStatus() != PlaybookStepStatus.PENDING));
            final boolean isReplay = mode.isReplay() && !currentStepNoReplay && (mode == ExecutionMode.REPLAY_STRICT || hasRecordedContent);


            final ContextLevel effectiveLevel = (ContextLevel) contextState.getTransientData().get(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL);
            stats.addContextLevel(effectiveLevel != null ? effectiveLevel.name() : initialLevel.name());

            final VerifyOutcomeStep verifyStep = new VerifyOutcomeStep();
            final PipelineStep endHookStep = c ->
            {
                if (Boolean.TRUE.equals(c.getTransientData().remove("KEY_STEP_RESCHEDULED")))
                {
                    step.setStatus(PlaybookStepStatus.PENDING);
                    return;
                }
                final Object isHealed = c.getTransientData().remove(ExecutionContext.KEY_IS_HEALED_STEP);
                if (!step.isFailed() && step.getStatus() != PlaybookStepStatus.SKIPPED)
                {
                    if (Boolean.TRUE.equals(isHealed) || step.getStatus() == PlaybookStepStatus.HEALED)
                    {
                        step.setStatus(PlaybookStepStatus.HEALED);
                        step.setSchemaVersion(PlaybookStep.CURRENT_SCHEMA_VERSION);
                    }
                    else
                    {
                        step.setStatus(PlaybookStepStatus.SUCCESS);
                    }
                    step.setFailed(false);
                    step.setFailureReason(null);
                    if (c.getTransientData().get(ExecutionContext.KEY_LAST_EXECUTION_ERROR) instanceof HealingRequiredException)
                    {
                        // Clear recovered healing error so later report/runner checks do not mistake it for an unhandled failure
                        c.getTransientData().remove(ExecutionContext.KEY_LAST_EXECUTION_ERROR);
                    }
                }

                if (step.getStartTimeMs() != null)
                {
                    step.setDurationMs(System.currentTimeMillis() - step.getStartTimeMs());
                }
                final Object statsObj = c.getTransientData().get("KEY_CURRENT_STEP_STATS");
                if (statsObj instanceof StepStats stepStats)
                {
                    stepStats.setDurationMs(System.currentTimeMillis() - stepStats.getStartTime());
                }

                if (step.hasSubSteps())
                {
                    AgentToolLoopStep.partitionToolCallsAndActions(step.getSubSteps(), step.getToolCalls(), step.getActions());
                    final long childDuration = step.getDurationMs() != null && !step.getSubSteps().isEmpty()
                        ? step.getDurationMs() / step.getSubSteps().size()
                        : 0L;
                    if (!step.isFailed())
                    {
                        for (final PlaybookStep sub : step.getSubSteps())
                        {
                            if (sub.getStatus() == null || sub.getStatus() == PlaybookStepStatus.PENDING || sub.getStatus() == PlaybookStepStatus.RUNNING)
                            {
                                sub.setStatus(step.getStatus());
                            }
                            sub.setFailed(false);
                            sub.setFailureReason(null);
                            if (sub.getDurationMs() == null || sub.getDurationMs() == 0L)
                            {
                                sub.setDurationMs(childDuration);
                            }
                        }
                    }
                    else
                    {
                        int failIdx = -1;
                        for (int i = 0; i < step.getSubSteps().size(); i++)
                        {
                            final PlaybookStep sub = step.getSubSteps().get(i);
                            if (sub.getActions() == null || sub.getActions().isEmpty())
                            {
                                failIdx = i;
                                break;
                            }
                        }
                        if (failIdx < 0)
                        {
                            failIdx = step.getSubSteps().size() - 1;
                        }
                        for (int i = 0; i < step.getSubSteps().size(); i++)
                        {
                            final PlaybookStep sub = step.getSubSteps().get(i);
                            if (sub.getDurationMs() == null || sub.getDurationMs() == 0L)
                            {
                                sub.setDurationMs(childDuration);
                            }
                            if (i < failIdx)
                            {
                                if (sub.getStatus() == null || sub.getStatus() == PlaybookStepStatus.PENDING)
                                {
                                    sub.setStatus(PlaybookStepStatus.SUCCESS);
                                }
                                sub.setFailed(false);
                            }
                            else if (i == failIdx)
                            {
                                sub.setStatus(PlaybookStepStatus.FAILED);
                                sub.setFailed(true);
                                sub.setFailureReason(step.getFailureReason());
                            }
                            else
                            {
                                sub.setStatus(PlaybookStepStatus.NOT_RUN);
                                sub.setFailed(false);
                                sub.setNotRunReason("Not executed because sub-step #" + (failIdx + 1) + " failed.");
                            }
                        }
                    }
                    if (statsObj instanceof StepStats stepStats && stepStats.getSubStats().isEmpty())
                    {
                        final boolean replayed = stepStats.isReplayed();
                        final List<PlaybookStep> leafSubSteps = getEffectiveLeafSubSteps(step.getSubSteps());
                        final long leafDuration = step.getDurationMs() != null && !leafSubSteps.isEmpty()
                            ? step.getDurationMs() / leafSubSteps.size()
                            : childDuration;
                        for (final PlaybookStep sub : leafSubSteps)
                        {
                            final String rawSub = sub.getInstruction();
                            final String resSub = LlmSanitizerHelper.maskSensitiveForDisplay(
                                c.getSessionData() != null
                                    ? c.getSessionData().resolveAvailableNonSensitiveVariables(rawSub)
                                    : rawSub,
                                c.getSessionData());
                            final StepStats subStats = new StepStats(resSub, stepStats.getStartTime());
                            subStats.setDurationMs(leafDuration);
                            subStats.setReplayed(replayed);
                            stepStats.getSubStats().add(subStats);
                        }
                    }
                }

                if (step.isBug() && !step.isFailed())
                {
                    final String bugComment = step.getBugDetails();
                    final String bugStr = bugComment != null ? " (" + bugComment + ")" : "";
                    final String resolvedBugInstruction = LlmSanitizerHelper.maskSensitiveForDisplay(
                        c.getSessionData() != null
                            ? c.getSessionData().resolveAvailableNonSensitiveVariables(step.getInstruction())
                            : step.getInstruction(),
                        c.getSessionData());
                    final String msg = String.format("Expected bug%s but step succeeded: %s:%d (%s)",
                        bugStr, step.getSourceFile(), step.getLineNumber(), resolvedBugInstruction);
                    LOGGER.error("   ❌ {}", msg);

                    if (!step.isContinueOnError())
                    {
                        throw new ExpectedBugNotReproducedException(msg);
                    }
                    else
                    {
                        @SuppressWarnings("unchecked")
                        final List<String> warnings = (List<String>) c.getTransientData()
                            .computeIfAbsent(ExecutionContext.KEY_VERIFICATION_WARNINGS, k -> new ArrayList<String>());
                        warnings.add(msg);
                    }
                }

                final Long origTimeout = (Long) c.getTransientData().remove("KEY_ORIG_SELENIDE_TIMEOUT");
                if (origTimeout != null)
                {
                    Configuration.timeout = origTimeout;
                }

                c.getTransientData().remove(ExecutionContext.KEY_POST_ACTION_STATE);
                c.getTransientData().remove(ExecutionContext.KEY_PRE_ACTION_STATE);
                c.getTransientData().remove(ExecutionContext.KEY_PRE_HEALING_TARGETS);
                c.getTransientData().remove("KEY_IS_FULL_PAGE_SCREENSHOT");
                updateLastCompletedStepInstruction(c, step);

                if (session != null && session.getEventBus() != null)
                {
                    session.getEventBus().dispatch(new StepFinishedEvent(step, step.getStatus()));
                }
            };

            final PipelineStep postStepVisualCaptureStep = c ->
            {
                final TargetExecutor executor = (TargetExecutor) c.getTransientData().get(ExecutionContext.KEY_TARGET_EXECUTOR);
                if (executor != null && session != null && session.getEventBus() != null)
                {
                    try
                    {
                        final boolean hasMutatingAction = step != null && (
                            (step.getActions() != null && step.getActions().stream()
                                .anyMatch(a -> a != null && a.getType() != null
                                    && !a.getType().toUpperCase().startsWith("ASSERT")
                                    && !"NONE".equalsIgnoreCase(a.getType())
                                    && !"VERIFY".equalsIgnoreCase(a.getType())))
                            || (step.getToolCalls() != null && step.getToolCalls().stream()
                                .anyMatch(tc -> tc != null && tc.toolName() != null
                                    && !tc.toolName().toLowerCase().startsWith("assert")
                                    && !"none".equalsIgnoreCase(tc.toolName())
                                    && !"verify".equalsIgnoreCase(tc.toolName())))
                        );

                        final long settleMs = AiConfiguration.getInstance().getVisualPostActionSettleMs();
                        if (settleMs > 0 && hasMutatingAction)
                        {
                            final boolean isVisualRequired = step != null && step.isVisualOrLayoutStep();
                            if (isVisualRequired)
                            {
                                try
                                {
                                    Thread.sleep(settleMs);
                                }
                                catch (final InterruptedException e)
                                {
                                    Thread.currentThread().interrupt();
                                }
                            }
                            else
                            {
                                DomQuiescenceWatcher.waitForDomQuiet(Duration.ofMillis(Math.min(settleMs, 200L)), Duration.ofMillis(50L));
                            }
                        }

                        final boolean isVisualRequired = (step != null && step.isVisualOrLayoutStep())
                                || AiConfiguration.getInstance().isSemanticVerificationEnabled()
                                || !isReplay
                                || Boolean.TRUE.equals(c.getTransientData().get(ExecutionContext.KEY_IS_HEALED_STEP))
                                || AiConfiguration.getInstance().isReplayScreenshotCaptureEnabled(mode);

                        if (isVisualRequired)
                        {
                            final boolean isFullPageReq = !hasCoordinateAction(step)
                                    && (Boolean.TRUE.equals(c.getTransientData().get("KEY_IS_FULL_PAGE_SCREENSHOT"))
                                            || (step != null && step.isFullPageVisualStep()));
                            final ContextLevel cl = isFullPageReq ? ContextLevel.VISUAL_LEAN : ContextLevel.VISUAL;
                            final SutState postStepState = executor.captureState(cl, isFullPageReq);
                            if (postStepState != null)
                            {
                                c.getTransientData().put(ExecutionContext.KEY_POST_ACTION_STATE, postStepState);
                                session.getEventBus().dispatch(new StateCapturedEvent(postStepState));
                            }
                        }
                    }
                    catch (final Exception e)
                    {
                        LOGGER.debug("Failed to capture post-step visual state: {}", e.getMessage());
                    }
                }
            };

            final VisualBaselineGateStep visualBaselineGateStep = new VisualBaselineGateStep(step, session);
            boolean isBypassed = false;
            try
            {
                isBypassed = visualBaselineGateStep.executeGate(contextState);
            }
            catch (final HealingRequiredException hre)
            {
                if (mode.supportsHealing() && !step.isNoHealing())
                {
                    prepareStepForOnlineHealing(step, contextState);
                    LOGGER.warn("⚠️ Visual gate requires online healing — launching AgentToolLoopStep for: \"{}\"",
                        LlmSanitizerHelper.maskSensitiveForDisplay(step.getInstruction(), contextState.getSessionData()));
                    final TargetExecutor executor = (TargetExecutor) contextState.getTransientData().get(ExecutionContext.KEY_TARGET_EXECUTOR);
                    if (executor != null && contextState.getTransientData().get(ExecutionContext.KEY_LAST_STATE) == null)
                    {
                        try
                        {
                            final SutState freshState = executor.captureState(ContextLevel.STANDARD);
                            contextState.getTransientData().put(ExecutionContext.KEY_LAST_STATE, freshState);
                        }
                        catch (final Exception ignored)
                        {
                        }
                    }
                    contextState.pushStep(endHookStep);
                    if (AiConfiguration.getInstance().isSemanticVerificationEnabled() || step.isVisualOrLayoutStep())
                    {
                        contextState.pushStep(verifyStep);
                    }
                    contextState.pushStep(postStepVisualCaptureStep);
                    contextState.pushStep(new AgentToolLoopStep());
                    return;
                }
                throw hre;
            }

            if (isBypassed)
            {
                step.setDurationMs(System.currentTimeMillis() - stepStartTime);
                contextState.getTransientData().put("KEY_LAST_STEP_END_TIME", System.currentTimeMillis());

                if (isReplay)
                {
                    final Integer replays = (Integer) contextState.getTransientData().getOrDefault(ExecutionContext.KEY_TOTAL_REPLAYS, 0);
                    contextState.getTransientData().put(ExecutionContext.KEY_TOTAL_REPLAYS, replays + 1);
                }

                step.setStatus(PlaybookStepStatus.SUCCESS);
                updateLastCompletedStepInstruction(contextState, step);
                if (session != null && session.getEventBus() != null)
                {
                    session.getEventBus().dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SUCCESS));
                }
                return;
            }

            final List<PipelineStep> standardFlow = new ArrayList<>();

            // Pre-step visual state capture for outcome verification
            standardFlow.add(c ->
            {
                final SutState incomingState = (SutState) c.getTransientData().get(ExecutionContext.KEY_LAST_STATE);
                if (incomingState != null && incomingState.getAttachments() != null && !incomingState.getAttachments().isEmpty())
                {
                    c.getTransientData().put(ExecutionContext.KEY_PRE_ACTION_STATE, incomingState);
                }
                else if (AiConfiguration.getInstance().isSemanticVerificationEnabled())
                {
                    final TargetExecutor executor = (TargetExecutor) c.getTransientData().get(ExecutionContext.KEY_TARGET_EXECUTOR);
                    if (executor != null)
                    {
                        try
                        {
                            final boolean isFullPageReq = !hasCoordinateAction(step)
                                    && (Boolean.TRUE.equals(c.getTransientData().get("KEY_IS_FULL_PAGE_SCREENSHOT"))
                                            || (step != null && step.isFullPageVisualStep()));
                            final ContextLevel cl = isFullPageReq ? ContextLevel.VISUAL_LEAN : ContextLevel.VISUAL;

                            final Object prevPostState = c.getTransientData().get(ExecutionContext.KEY_POST_ACTION_STATE);
                            if (prevPostState instanceof final SutState prevSutState && !isFullPageReq)
                            {
                                c.getTransientData().put(ExecutionContext.KEY_PRE_ACTION_STATE, prevSutState);
                            }
                            else
                            {
                                final SutState initialVisual = executor.captureState(cl, isFullPageReq);
                                if (initialVisual != null && initialVisual.getAttachments() != null && !initialVisual.getAttachments().isEmpty())
                                {
                                    c.getTransientData().put(ExecutionContext.KEY_PRE_ACTION_STATE, initialVisual);
                                }
                            }
                        }
                        catch (final Exception e)
                        {
                            LOGGER.debug("Failed to capture pre-step visual state: {}", e.getMessage());
                        }
                    }
                }
            });

            if (isReplay)
            {
                standardFlow.add(c ->
                {
                    final boolean isRecorded = step.getToolCalls() != null && !step.getToolCalls().isEmpty();
                    final boolean isVisualOnly = step.getScreenshotHash() != null && !step.getScreenshotHash().isEmpty();
                    final boolean isComposite = step.getSubSteps() != null && !step.getSubSteps().isEmpty();
                    final boolean isRecordedCompletedStep = (initialStepStatus != null && initialStepStatus != PlaybookStepStatus.PENDING)
                        || (step.getRecordedStatus() != null && step.getRecordedStatus() != PlaybookStepStatus.PENDING);
                    final boolean isCoalescedSubStep = step.getParent() != null;
                    if (mode == ExecutionMode.REPLAY_STRICT && !isRecorded && !isVisualOnly && !isComposite && !isRecordedCompletedStep && !isCoalescedSubStep)
                    {
                        final String resolvedStrictStep = LlmSanitizerHelper.maskSensitiveForDisplay(
                            c.getSessionData() != null
                                ? c.getSessionData().resolveAvailableNonSensitiveVariables(step.getInstruction())
                                : step.getInstruction(),
                            c.getSessionData());
                        throw new ConclusiveFailureException(
                            "No recorded tool calls found for step '" + resolvedStrictStep + "' in REPLAY_STRICT mode. Companion JSON recording file is missing or step was not recorded.");
                    }

                    final PlaybookStepStatus effectiveStatus = (step.getRecordedStatus() != null && step.getRecordedStatus() != PlaybookStepStatus.PENDING)
                        ? step.getRecordedStatus()
                        : step.getStatus();
                    if ((effectiveStatus == PlaybookStepStatus.FAILED || step.isFailed())
                            && (step.getToolCalls() == null || step.getToolCalls().isEmpty()))
                    {
                        final String reason = step.getFailureReason() != null && !step.getFailureReason().trim().isEmpty()
                            ? step.getFailureReason()
                            : (step.getRecordedFailureReason() != null ? step.getRecordedFailureReason() : "Recorded step execution failed.");
                        throw new ConclusiveFailureException(reason);
                    }

                    final TargetExecutor executor = (TargetExecutor) c.getTransientData().get(ExecutionContext.KEY_TARGET_EXECUTOR);
                    final boolean skipPreCapture = !mode.supportsHealing()
                            || AiConfiguration.getInstance().isReplayLeanStateCapture();
                    if (!skipPreCapture && executor != null)
                    {
                        try
                        {
                            final SutState state = executor.captureState(ContextLevel.STANDARD);
                            c.getTransientData().put(ExecutionContext.KEY_LAST_STATE, state);
                        }
                        catch (final Exception ignored)
                        {
                        }
                    }

                    ToolRegistry reg = (ToolRegistry) c.getTransientData().get("KEY_TOOL_REGISTRY");
                    if (reg == null)
                    {
                        reg = new ToolRegistry();
                        BrowserToolProvider.registerBrowserTools(reg);
                        c.getTransientData().put("KEY_TOOL_REGISTRY", reg);
                    }

                    try
                    {
                        final SimpleToolContext toolContext = new SimpleToolContext(reg);
                        toolContext.setVariable("neodymium.executionMode", mode);
                        if (executor != null)
                        {
                            toolContext.setVariable("neodymium.targetExecutor", executor);
                        }
                        if (session != null)
                        {
                            toolContext.setVariable("neodymium.session", session);
                        }
                        PlaybookToolReplayer.replayStep(step, reg, toolContext, c.getSessionData(), executor);

                        final Integer replays = (Integer) c.getTransientData().getOrDefault(ExecutionContext.KEY_TOTAL_REPLAYS, 0);
                        c.getTransientData().put(ExecutionContext.KEY_TOTAL_REPLAYS, replays + 1);

                        if (effectiveStatus == PlaybookStepStatus.FAILED || step.isFailed())
                        {
                            final String reason = step.getFailureReason() != null && !step.getFailureReason().trim().isEmpty()
                                    ? step.getFailureReason()
                                    : (step.getRecordedFailureReason() != null && !step.getRecordedFailureReason().trim().isEmpty()
                                            ? step.getRecordedFailureReason()
                                            : "Recorded step execution failed.");
                            throw new ConclusiveFailureException(reason);
                        }
                    }
                    catch (final Throwable t)
                    {
                        if (t instanceof final IncompatiblePlaybookSchemaException schemaErr)
                        {
                            throw schemaErr;
                        }
                        if (t.getCause() instanceof final IncompatiblePlaybookSchemaException schemaErr)
                        {
                            throw schemaErr;
                        }
                        if (t instanceof final ConclusiveFailureException conclusive)
                        {
                            throw conclusive;
                        }
                        if (t.getCause() instanceof final ConclusiveFailureException conclusive)
                        {
                            throw conclusive;
                        }
                        if (step != null && step.isAssertionStep())
                        {
                            throw new ConclusiveFailureException("Assertion step failed during replay: " + t.getMessage(), t);
                        }
                        if (mode.supportsHealing() && !step.isNoHealing())
                        {
                            throw new HealingRequiredException("Replay step execution failed against SUT: " + t.getMessage(), t);
                        }
                        if (t instanceof RuntimeException re)
                        {
                            throw re;
                        }
                        if (t instanceof Error err)
                        {
                            throw err;
                        }
                        throw new RuntimeException(t);
                    }
                });
            }
            else
            {
                // Live mode: AgentToolLoopStep performs Think -> ToolCall -> Observe -> Finish
                standardFlow.add(new AgentToolLoopStep());
            }

            // Post-step visual state capture for outcome verification & report
            standardFlow.add(postStepVisualCaptureStep);

            if (isReplay && step != null && step.isVisualOrLayoutStep() && !visualBaselineGateStep.isPureVerification())
            {
                standardFlow.add(visualBaselineGateStep::executePostActionCheck);
            }

            standardFlow.add(c ->
            {
                if (AiConfiguration.getInstance().isSemanticVerificationEnabled()
                    || (step != null && (step.isVisualOrLayoutStep() || step.isMarker() || hasCoordinateAction(step)))
                    || c.getTransientData().containsKey(ExecutionContext.KEY_PRE_CLICK_COORD_TILE_MATRIX))
                {
                    verifyStep.execute(c);
                }
            });

            // Register exception handlers based on execution mode
            final Map<Class<? extends PipelineException>, PipelineStep> handlers = new HashMap<>();

            if (!step.isNoHealing() && (mode.isLive() || mode.supportsHealing()))
            {
                handlers.put(HealingRequiredException.class, c ->
                {
                    prepareStepForOnlineHealing(step, c);
                    LOGGER.warn("⚠️ Replay step requires online healing — launching AgentToolLoopStep for: \"{}\"",
                        LlmSanitizerHelper.maskSensitiveForDisplay(step.getInstruction(), c.getSessionData()));
                    final TargetExecutor executor = (TargetExecutor) c.getTransientData().get(ExecutionContext.KEY_TARGET_EXECUTOR);
                    if (executor != null && c.getTransientData().get(ExecutionContext.KEY_LAST_STATE) == null)
                    {
                        try
                        {
                            final SutState freshState = executor.captureState(ContextLevel.STANDARD);
                            c.getTransientData().put(ExecutionContext.KEY_LAST_STATE, freshState);
                        }
                        catch (final Exception ignored)
                        {
                        }
                    }
                    c.pushStep(ctx ->
                    {
                        if (AiConfiguration.getInstance().isSemanticVerificationEnabled()
                            || (step != null && (step.isVisualOrLayoutStep() || step.isMarker() || hasCoordinateAction(step)))
                            || ctx.getTransientData().containsKey(ExecutionContext.KEY_PRE_CLICK_COORD_TILE_MATRIX))
                        {
                            verifyStep.execute(ctx);
                        }
                    });
                    c.pushStep(postStepVisualCaptureStep);
                    c.pushStep(new AgentToolLoopStep());
                });
            }

            final TryCatchStep tryCatch = new TryCatchStep(new SequenceStep(standardFlow), handlers);

            // Push end-hook step first, so it runs AFTER tryCatch executes
            contextState.pushStep(endHookStep);
            contextState.pushStep(tryCatch);
        }

        @Override
        public PlaybookStep getPlaybookStep()
        {
            return step;
        }
    };
    }

    /**
     * Captures pre-healing action targets and resets any failed replay status on the step
     * (and its sub-steps) before escalating to online LLM healing via {@link AgentToolLoopStep}.
     *
     * @param step the playbook step entering online healing
     * @param contextState the current pipeline execution context
     */
    private static void prepareStepForOnlineHealing(final PlaybookStep step, final ExecutionContext contextState)
    {
        contextState.getTransientData().remove(ExecutionContext.KEY_POST_ACTION_STATE);
        contextState.getTransientData().put(ExecutionContext.KEY_IS_HEALED_STEP, true);
        if (step == null)
        {
            return;
        }

        final List<String> preHealingTargets = collectPreHealingTargets(step);
        if (!preHealingTargets.isEmpty())
        {
            contextState.getTransientData().put(ExecutionContext.KEY_PRE_HEALING_TARGETS, preHealingTargets);
        }

        step.setFailed(false);
        step.setFailureReason(null);
        step.setStatus(PlaybookStepStatus.RUNNING);
        if (step.hasSubSteps())
        {
            for (final PlaybookStep sub : step.getSubSteps())
            {
                if (sub != null)
                {
                    sub.setFailed(false);
                    sub.setFailureReason(null);
                    if (sub.getStatus() == PlaybookStepStatus.FAILED)
                    {
                        sub.setStatus(PlaybookStepStatus.PENDING);
                    }
                }
            }
        }
    }

    /**
     * Extracts target selectors or coordinates from a step's recorded actions or tool calls
     * prior to online healing while preserving 1:1 positional alignment across targetless entries
     * so healed actions match their exact original indices.
     *
     * @param step the playbook step being healed
     * @return positionally aligned list of pre-healing target strings or {@code null} for targetless entries
     */
    private static List<String> collectPreHealingTargets(final PlaybookStep step)
    {
        final List<String> targets = new ArrayList<>();
        if (step.getActions() != null && !step.getActions().isEmpty())
        {
            for (final Action action : step.getActions())
            {
                if (action == null)
                {
                    targets.add(null);
                    continue;
                }
                if (action.getTarget() != null && !action.getTarget().isBlank())
                {
                    targets.add(action.getTarget());
                }
                else if (action.getExpectedTarget() != null && !action.getExpectedTarget().isBlank())
                {
                    targets.add(action.getExpectedTarget());
                }
                else
                {
                    targets.add(null);
                }
            }
        }
        else if (step.getToolCalls() != null)
        {
            for (final ToolCall tc : step.getToolCalls())
            {
                if (tc == null || tc.arguments() == null)
                {
                    targets.add(null);
                    continue;
                }
                final String sel = tc.arguments().hasNonNull("selector")
                    ? tc.arguments().get("selector").asText(null)
                    : (tc.arguments().hasNonNull("target") ? tc.arguments().get("target").asText(null) : null);
                targets.add((sel != null && !sel.isBlank()) ? sel : null);
            }
        }
        return targets;
    }

    private static StepStats getOrCreateStatsForStep(
        final PlaybookStep step,
        final long startTime,
        final boolean replayed,
        final Map<PlaybookStep, StepStats> stepStatsMap,
        final List<StepStats> allStats,
        final ExecutionContext contextState
    )
    {
        StepStats stats = stepStatsMap.get(step);
        if (stats == null)
        {
            final String raw = step.getInstruction();
            final SessionData sessionData = contextState != null ? contextState.getSessionData() : null;
            final String resolved = LlmSanitizerHelper.maskSensitiveForDisplay(
                sessionData != null
                    ? sessionData.resolveAvailableNonSensitiveVariables(raw)
                    : raw,
                sessionData);
            stats = new StepStats(resolved, startTime);
            stats.setReplayed(replayed);
            stepStatsMap.put(step, stats);

            final PlaybookStep parentStep = step.getParent();
            if (parentStep != null)
            {
                final StepStats parentStats = getOrCreateStatsForStep(parentStep, startTime, replayed, stepStatsMap, allStats, contextState);
                parentStats.getSubStats().add(stats);
            }
            else
            {
                allStats.add(stats);
            }
        }
        return stats;
    }

    /**
     * Prepares the instruction by stripping all explicit control tags case-insensitively.
     *
     * @param instruction the raw instruction prompt
     * @return the cleaned instruction string
     */
    public static String prepareInstruction(final String instruction)
    {
        if (instruction == null)
        {
            return null;
        }
        String prepared = instruction;
        prepared = prepared.replaceAll("(?i)[ \\t]*\\(\\s*no-replay\\s*\\)[ \\t]*", " ");
        prepared = prepared.replaceAll("(?i)[ \\t]*\\(\\s*bug(?:\\s*:[^)]+)?\\s*\\)[ \\t]*", " ");
        prepared = prepared.replaceAll("(?i)[ \\t]*\\(\\s*continue-on-error\\s*\\)[ \\t]*", " ");
        prepared = prepared.replaceAll("(?i)[ \\t]*\\(\\s*no-healing\\s*\\)[ \\t]*", " ");
        prepared = prepared.replaceAll("(?i)[ \\t]*\\(\\s*(optional|soft)\\s*\\)[ \\t]*", " ");
        prepared = prepared.replaceAll("(?i)[ \\t]*\\(\\s*timeout\\s*:\\s*\\d+(?:ms|s)?\\)[ \\t]*", " ");
        prepared = prepared.replaceAll("(?i)[ \\t]*\\(\\s*visual(?:\\s*:\\s*full)?\\s*\\)[ \\t]*", " ");
        prepared = prepared.replaceAll("(?i)[ \\t]*\\(\\s*layout\\s*\\)[ \\t]*", " ");
        prepared = prepared.replaceAll("(?i)[ \\t]*\\(\\s*hint(?:\\s*:\\s*[^)]+)?\\s*\\)[ \\t]*", " ");
        if (!prepared.contains("\n"))
        {
            return prepared.replaceAll("[ \\t]+", " ").replaceAll("[ \\t]+([:,;])", "$1").trim();
        }
        final String[] lines = prepared.split("\\r?\\n");
        final StringBuilder sb = new StringBuilder(prepared.length());
        for (final String line : lines)
        {
            final String cleanedLine = line.replaceAll("[ \\t]+", " ").replaceAll("[ \\t]+([:,;])", "$1").trim();
            if (!cleanedLine.isEmpty())
            {
                if (sb.length() > 0)
                {
                    sb.append("\n");
                }
                sb.append(cleanedLine);
            }
        }
        return sb.toString();
    }

    /**
     * Resolves the 0-based sequential index of a step within the execution context's flattened steps.
     * Prioritizes exact instance identity matches over textual heuristics to prevent step collisions
     * when YAML anchors or repeated steps are used.
     *
     * @param step the leaf step being executed
     * @param targetForIndex the step or its parent to resolve an index for
     * @param flatSteps the flattened list of all execution steps
     * @return the resolved 0-based index, or -1 if not found
     */
    private static int resolveStepIndex(
        final PlaybookStep step,
        final PlaybookStep targetForIndex,
        final List<PlaybookStep> flatSteps,
        final List<PlaybookStep> playbookSteps
    )
    {
        // 1. Exact identity match for targetForIndex in flatSteps (global canonical index)
        if (flatSteps != null && !flatSteps.isEmpty())
        {
            for (int i = 0; i < flatSteps.size(); i++)
            {
                if (flatSteps.get(i) == targetForIndex)
                {
                    return i;
                }
            }
        }

        // 2. If targetForIndex was step's parent and not in flatSteps, try step itself in flatSteps
        if (flatSteps != null && !flatSteps.isEmpty() && targetForIndex != step)
        {
            for (int i = 0; i < flatSteps.size(); i++)
            {
                if (flatSteps.get(i) == step)
                {
                    return i;
                }
            }
        }

        // 3. Fallback to playbook.steps if flatSteps is not yet populated
        if (playbookSteps != null && !playbookSteps.isEmpty())
        {
            for (int i = 0; i < playbookSteps.size(); i++)
            {
                if (playbookSteps.get(i) == targetForIndex || playbookSteps.get(i) == step)
                {
                    return i;
                }
            }
        }

        if (flatSteps == null || flatSteps.isEmpty())
        {
            return -1;
        }

        // 4. Fallback heuristic by matching instruction and line number
        for (int i = 0; i < flatSteps.size(); i++)
        {
            final PlaybookStep fs = flatSteps.get(i);
            if (fs.getInstruction() != null && fs.getInstruction().equals(targetForIndex.getInstruction()))
            {
                if (fs.getLineNumber() == targetForIndex.getLineNumber() || fs.getLineNumber() == -1 || targetForIndex.getLineNumber() == -1)
                {
                    return i;
                }
            }
        }

        return -1;
    }

    private static List<PlaybookStep> getEffectiveLeafSubSteps(final List<PlaybookStep> subSteps)
    {
        final List<PlaybookStep> result = new ArrayList<>();
        if (subSteps == null)
        {
            return result;
        }
        for (final PlaybookStep sub : subSteps)
        {
            if (sub.hasSubSteps())
            {
                result.addAll(getEffectiveLeafSubSteps(sub.getSubSteps()));
            }
            else if (sub.getInstruction() == null || !sub.getInstruction().contains("_include:"))
            {
                result.add(sub);
            }
        }
        return result;
    }

    private static boolean hasCoordinateAction(final PlaybookStep step)
    {
        return step != null && step.getActions() != null && step.getActions().stream()
            .anyMatch(a -> a != null && ClickAction.parseCoordinateTarget(a.getTarget()) != null);
    }

    /**
     * Records a sanitized summary of the most recently completed step instruction into the
     * execution context so the next step avoids redundantly repeating it, or clears the entry
     * when a step failed or was skipped.
     *
     * @param contextState the active execution context
     * @param step         the completed, skipped, or failed playbook step
     */
    private static void updateLastCompletedStepInstruction(final ExecutionContext contextState, final PlaybookStep step)
    {
        if (contextState == null)
        {
            return;
        }
        if (step != null && !step.isFailed() && step.getStatus() != PlaybookStepStatus.SKIPPED
                && step.getInstruction() != null && !step.getInstruction().isBlank())
        {
            final String raw = step.getInstruction().trim();
            final SessionData sessionData = contextState.getSessionData();
            final String sanitized = sessionData != null
                    ? new DefaultActionSanitizer().sanitizeText(raw, sessionData)
                    : raw;
            contextState.getTransientData().put(ExecutionContext.KEY_LAST_COMPLETED_STEP_INSTRUCTION, sanitized);
        }
        else
        {
            contextState.getTransientData().remove(ExecutionContext.KEY_LAST_COMPLETED_STEP_INSTRUCTION);
        }
    }
}
