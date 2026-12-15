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
package org.neodymium.ai.session;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.neodymium.ai.client.LlmCapability;
import org.neodymium.ai.client.LlmProvider;
import org.neodymium.ai.client.LlmRegistry;
import org.neodymium.ai.client.LlmRequest;
import org.neodymium.ai.client.LlmResponse;
import org.neodymium.ai.client.TokenUsage;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.event.ExecutionEventBus;
import org.neodymium.ai.event.structural.SessionFinishedEvent;
import org.neodymium.ai.executor.MockTargetExecutor;
import org.neodymium.ai.executor.TargetExecutor;
import org.neodymium.ai.model.ExecutionMetrics;
import org.neodymium.ai.model.Playbook;
import org.neodymium.ai.model.PlaybookRecording;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.model.SessionData.DataEntry;
import org.neodymium.ai.pipeline.ConclusiveFailureException;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.pipeline.PipelineException;
import org.neodymium.ai.pipeline.StepStats;
import org.neodymium.ai.pipeline.steps.ExecuteActionsStep;
import org.neodymium.ai.playbook.YamlPlaybookParser;
import org.neodymium.ai.report.PreliminaryReportListener;
import org.neodymium.ai.runner.StateMachineRunner;
import org.neodymium.ai.telemetry.TokenBudgetGuard;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.util.Neodymium;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Abstract class representing an execution session context that manages the active
 * execution context, LLM capabilities registry, event bus, SUT target executor,
 * and lifecycle hooks.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public abstract class AiSession implements AutoCloseable
{
    private static final Logger LOGGER = LoggerFactory.getLogger(AiSession.class);
    /**
     * The thread-isolated execution context.
     */
    private final ExecutionContext executionContext;

    /**
     * The LLM providers registry.
     */
    private final LlmRegistry llmRegistry;

    /**
     * The execution event bus.
     */
    private final ExecutionEventBus eventBus;

    /**
     * The target executor interacting with the SUT.
     */
    private final TargetExecutor targetExecutor;

    /**
     * The execution mode governing this session.
     */
    private ExecutionMode executionMode;

    /**
     * Sequential pre-execution boundary hooks.
     */
    private final List<PreExecutionHook> preHooks = new CopyOnWriteArrayList<>();

    /**
     * Sequential post-execution boundary hooks.
     */
    private final List<PostExecutionHook> postHooks = new CopyOnWriteArrayList<>();

    /**
     * Constructs an AiSession with default LLM_ONLY execution mode.
     *
     * @param sessionData the session variables mapping
     * @param llmRegistry the provider registry
     * @param eventBus the event bus
     * @param targetExecutor the SUT target driver
     */
    protected AiSession(
        final SessionData sessionData,
        final LlmRegistry llmRegistry,
        final ExecutionEventBus eventBus,
        final TargetExecutor targetExecutor
    )
    {
        this(sessionData, llmRegistry, eventBus, targetExecutor, ExecutionMode.LLM_ONLY);
    }

    /**
     * Constructs an AiSession with explicit execution mode.
     *
     * @param sessionData the session variables mapping
     * @param llmRegistry the provider registry
     * @param eventBus the event bus
     * @param targetExecutor the SUT target driver
     * @param executionMode the execution mode
     */
    protected AiSession(
        final SessionData sessionData,
        final LlmRegistry llmRegistry,
        final ExecutionEventBus eventBus,
        final TargetExecutor targetExecutor,
        final ExecutionMode executionMode
    )
    {
        this.executionContext = new ExecutionContext(sessionData);
        this.llmRegistry = llmRegistry;
        this.eventBus = eventBus != null ? eventBus : new ExecutionEventBus();
        this.targetExecutor = targetExecutor;
        this.executionMode = executionMode != null ? executionMode : ExecutionMode.LLM_ONLY;
        if (AiConfiguration.getInstance().isDiskReportEnabled())
        {
            this.eventBus.registerListener(new PreliminaryReportListener());
        }
        this.eventBus.registerListener(new TokenBudgetGuard());
    }

    /**
     * Retrieves the execution mode governing this session.
     *
     * @return the execution mode
     */
    public final ExecutionMode getExecutionMode()
    {
        return this.executionMode;
    }

    /**
     * Updates the execution mode governing this session.
     *
     * @param executionMode the execution mode to set
     */
    public void setExecutionMode(final ExecutionMode executionMode)
    {
        this.executionMode = executionMode != null ? executionMode : ExecutionMode.LLM_ONLY;
    }

    /**
     * Checks if this session executes in live LLM action generation mode.
     *
     * @return true if live execution mode, false otherwise
     */
    public final boolean isLive()
    {
        return this.executionMode.isLive();
    }

    /**
     * Checks if this session executes pre-recorded actions from replay cache.
     *
     * @return true if replay mode, false otherwise
     */
    public final boolean isReplay()
    {
        return this.executionMode.isReplay();
    }

    /**
     * Checks if this session automatically records executed actions.
     *
     * @return true if recording mode, false otherwise
     */
    public final boolean isRecording()
    {
        return this.executionMode.isRecording();
    }

    /**
     * Checks if this session supports self-healing on step replay failure.
     *
     * @return true if healing supported, false otherwise
     */
    public final boolean supportsHealing()
    {
        return this.executionMode.supportsHealing();
    }

    /**
     * Checks if this session executes under strict replay mode without LLM fallbacks.
     *
     * @return true if strict replay mode, false otherwise
     */
    public final boolean isStrictReplay()
    {
        return this.executionMode == ExecutionMode.REPLAY_STRICT;
    }

    /**
     * Retrieves the thread-isolated execution context.
     *
     * @return the execution context
     */
    public final ExecutionContext getExecutionContext()
    {
        return this.executionContext;
    }

    /**
     * Retrieves the session dataset container.
     *
     * @return the session data container
     */
    public final SessionData data()
    {
        return this.executionContext.getSessionData();
    }

    /**
     * Alias for {@link #data()} returning the session dataset container.
     *
     * @return the session data container
     */
    public final SessionData getData()
    {
        return data();
    }

    /**
     * Alias for {@link #data()} returning the session dataset container.
     *
     * @return the session data container
     */
    public final SessionData getSessionData()
    {
        return data();
    }

    /**
     * Retrieves a variable value from the session dataset container, leniently resolving variable placeholders.
     *
     * @param key the variable key name
     * @return the resolved variable object value, or null
     */
    public final Object getData(final String key)
    {
        return this.executionContext.getSessionData().get(key, false);
    }

    /**
     * Retrieves a variable value from the session dataset container, resolving variable placeholders.
     *
     * @param key the variable key name
     * @param strict if true, throws an exception when a placeholder cannot be resolved; if false, leaves unresolvable placeholders intact
     * @return the resolved variable object value, or null
     */
    public final Object getData(final String key, final boolean strict)
    {
        return this.executionContext.getSessionData().get(key, strict);
    }

    /**
     * Retrieves the raw un-resolved variable value from the session dataset container without placeholder substitution.
     *
     * @param key the variable key name
     * @return the raw variable object value, or null
     */
    public final Object getRawData(final String key)
    {
        return this.executionContext.getSessionData().getRaw(key);
    }

    /**
     * Sets a non-sensitive variable in the dynamic dataset container.
     *
     * @param key the variable key name
     * @param value the variable object value
     */
    public final void setData(final String key, final Object value)
    {
        this.executionContext.getSessionData().set(key, value);
    }

    /**
     * Retrieves total LLM API calls made during this session.
     *
     * @return total LLM call count
     */
    public final int getTotalLlmCalls()
    {
        final Integer calls = (Integer) this.executionContext.getTransientData().get(ExecutionContext.KEY_TOTAL_LLM_CALLS);
        return calls != null ? calls : 0;
    }

    /**
     * Retrieves total replay steps executed from cache during this session.
     *
     * @return total replayed step count
     */
    public final int getTotalReplays()
    {
        final Integer replays = (Integer) this.executionContext.getTransientData().get(ExecutionContext.KEY_TOTAL_REPLAYS);
        return replays != null ? replays : 0;
    }

    /**
     * Retrieves total internal LLM prompt cache hits during this session.
     *
     * @return total internal cache hits
     */
    public final int getInternalCacheHits()
    {
        final Integer hits = (Integer) this.executionContext.getTransientData().get(ExecutionContext.KEY_INTERNAL_CACHE_HITS);
        return hits != null ? hits : 0;
    }

    /**
     * Computes an ExecutionMetrics snapshot instance for this session's active execution context state.
     *
     * @return execution metrics snapshot
     */
    public final ExecutionMetrics getMetrics()
    {
        @SuppressWarnings("unchecked")
        final List<PlaybookStep> sessionSteps = (List<PlaybookStep>) this.executionContext.getTransientData().get("playbook.steps");
        final int stepCount = sessionSteps != null ? sessionSteps.size() : 0;
        final int healedCount = sessionSteps != null ? (int) sessionSteps.stream().filter(s -> s.getStatus() == PlaybookStepStatus.HEALED).count() : 0;
        final int softFailedCount = sessionSteps != null ? (int) sessionSteps.stream().filter(s -> s.isFailed() || s.getStatus() == PlaybookStepStatus.FAILED).count() : 0;

        final Integer stdCalls = (Integer) this.executionContext.getTransientData().get(ExecutionContext.KEY_STANDARD_CALL_COUNT);
        final Integer verifCalls = (Integer) this.executionContext.getTransientData().get(ExecutionContext.KEY_VERIFICATION_CALL_COUNT);
        final Integer judgeCalls = (Integer) this.executionContext.getTransientData().get(ExecutionContext.KEY_JUDGE_CALL_COUNT);
        final Integer rcaCalls = (Integer) this.executionContext.getTransientData().get(ExecutionContext.KEY_RCA_CALL_COUNT);

        @SuppressWarnings("unchecked")
        final List<StepStats> stepStatsList = (List<StepStats>) this.executionContext.getTransientData().get("execution.stepStatsList");
        final Map<String, Integer> contextLevelCounts = new HashMap<>();
        int totalEscalations = 0;
        if (stepStatsList != null)
        {
            for (final StepStats stats : stepStatsList)
            {
                totalEscalations += aggregateStepStats(stats, contextLevelCounts);
            }
        }

        return new ExecutionMetrics(
            this.executionMode,
            getTotalLlmCalls(),
            stdCalls != null ? stdCalls : 0,
            verifCalls != null ? verifCalls : 0,
            judgeCalls != null ? judgeCalls : 0,
            rcaCalls != null ? rcaCalls : 0,
            stepCount,
            healedCount,
            softFailedCount,
            getTotalReplays(),
            getInternalCacheHits(),
            totalEscalations,
            contextLevelCounts,
            null
        );
    }

    /**
     * Retrieves the LLM provider registry.
     *
     * @return the LLM registry
     */
    public final LlmRegistry getLlmRegistry()
    {
        return this.llmRegistry;
    }

    /**
     * Retrieves the execution event bus.
     *
     * @return the event bus
     */
    public final ExecutionEventBus getEventBus()
    {
        return this.eventBus;
    }

    /**
     * Retrieves the target SUT executor.
     *
     * @return the target executor
     */
    public final TargetExecutor getTargetExecutor()
    {
        return this.targetExecutor;
    }

    /**
     * Registers a pre-execution hook.
     *
     * @param hook the pre-execution hook
     */
    public final void registerPreHook(final PreExecutionHook hook)
    {
        if (hook != null && !this.preHooks.contains(hook))
        {
            this.preHooks.add(hook);
        }
    }

    /**
     * Registers a post-execution hook.
     *
     * @param hook the post-execution hook
     */
    public final void registerPostHook(final PostExecutionHook hook)
    {
        if (hook != null && !this.postHooks.contains(hook))
        {
            this.postHooks.add(hook);
        }
    }

    /**
     * Executes all registered pre-execution hooks in registration order.
     */
    public final void runPreHooks()
    {
        for (final PreExecutionHook hook : this.preHooks)
        {
            hook.beforeSession(this);
        }
    }

    /**
     * Executes all registered post-execution hooks in registration order.
     *
     * @param success the final status outcome of the execution session
     */
    public final void runPostHooks(final boolean success)
    {
        for (final PostExecutionHook hook : this.postHooks)
        {
            hook.afterSession(this, success);
        }
    }

    /**
     * Programmatically executes a playbook in this session using the active target executor.
     *
     * @param playbook the playbook containing steps to run
     * @return the resulting playbook recording
     * @throws PipelineException if execution fails
     */
    public final PlaybookRecording execute(final Playbook playbook) throws PipelineException
    {
        return execute(playbook, null);
    }

    /**
     * Programmatically executes a playbook in this session with seeded dataset variables.
     *
     * @param playbook the playbook containing steps to run
     * @param sessionData parameter dataset values to seed into the execution context
     * @return the resulting playbook recording
     * @throws PipelineException if execution fails
     */
    public final PlaybookRecording execute(final Playbook playbook, final SessionData sessionData) throws PipelineException
    {
        if (playbook == null)
        {
            throw new IllegalArgumentException("Playbook must not be null.");
        }

        if (sessionData != null && !sessionData.getAllRawDataMap().isEmpty())
        {
            copySessionDataEntries(sessionData, this.executionContext.getSessionData());
        }
        else if (playbook.getDataSets() != null && !playbook.getDataSets().isEmpty())
        {
            final Map<String, DataEntry> firstDataSet = playbook.getDataSets().get(0);
            if (firstDataSet != null)
            {
                firstDataSet.forEach((k, v) -> {
                    if (v != null)
                    {
                        this.executionContext.getSessionData().putDatasetVariable(k, v.value(), v.sensitive());
                    }
                });
                final String dsId = firstDataSet.containsKey("testId") ? String.valueOf(firstDataSet.get("testId").value())
                    : firstDataSet.containsKey("id") ? String.valueOf(firstDataSet.get("id").value())
                    : "default";
                this.executionContext.getTransientData().put(ExecutionContext.KEY_ACTIVE_DATASET_LABEL, dsId);
            }
        }

        this.executionContext.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, this.executionMode);
        this.executionContext.getTransientData().put(ExecutionContext.KEY_PLAYBOOK, playbook);
        this.executionContext.getTransientData().put(ExecutionContext.KEY_ACTIVE_MODEL, Neodymium.aiConfiguration().aiModel());

        final List<PlaybookStep> beforeSteps = playbook.getBeforeSteps();
        final List<PlaybookStep> playbookSteps = playbook.getSteps();
        final List<PlaybookStep> afterSteps = playbook.getAfterSteps();
        final List<PlaybookStep> allSteps = playbook.getAllSteps();

        @SuppressWarnings("unchecked")
        List<PlaybookStep> sessionSteps = (List<PlaybookStep>) this.executionContext.getTransientData().get("playbook.steps");
        if (sessionSteps != null && !(sessionSteps instanceof ArrayList))
        {
            sessionSteps = new ArrayList<>(sessionSteps);
            this.executionContext.getTransientData().put("playbook.steps", sessionSteps);
        }

        if (this.executionMode != null && this.executionMode.isReplay())
        {
            @SuppressWarnings("unchecked")
            List<PlaybookStep> recordedSteps = (List<PlaybookStep>) this.executionContext.getTransientData().get("playbook.recordedSteps");
            if (recordedSteps == null && sessionSteps != null && !sessionSteps.isEmpty())
            {
                recordedSteps = new ArrayList<>(sessionSteps);
                this.executionContext.getTransientData().put("playbook.recordedSteps", recordedSteps);
                this.executionContext.getTransientData().put("playbook.replayCursor", 0);
            }

            if (recordedSteps != null)
            {
                int cursor = (Integer) this.executionContext.getTransientData().getOrDefault("playbook.replayCursor", 0);

                for (final PlaybookStep parsed : allSteps)
                {
                    if (cursor < recordedSteps.size())
                    {
                        final PlaybookStep recorded = recordedSteps.get(cursor);
                        final String parsedNorm = normalizeInstruction(parsed.getInstruction());
                        final String recordedNorm = normalizeInstruction(recorded.getInstruction());
                        boolean matches = parsedNorm.equals(recordedNorm);
                        if (!matches && this.executionContext.getSessionData() != null)
                        {
                            final String parsedResolved = normalizeInstruction(this.executionContext.getSessionData().resolveAvailableVariables(parsed.getInstruction()));
                            final String recordedResolved = normalizeInstruction(this.executionContext.getSessionData().resolveAvailableVariables(recorded.getInstruction()));
                            matches = parsedResolved.equals(recordedResolved) || parsedNorm.equals(recordedResolved) || parsedResolved.equals(recordedNorm);
                        }

                        if (!matches)
                        {
                            throw new ConclusiveFailureException(String.format(
                                "Replay step mismatch at index %d: expected recorded step '%s', but current execution provided '%s'.",
                                cursor,
                                recorded.getInstruction(),
                                parsed.getInstruction()
                            ));
                        }

                        if (recorded.getActions() != null)
                        {
                            parsed.setActions(recorded.getActions());
                        }
                        if (recorded.getToolCalls() != null && !recorded.getToolCalls().isEmpty())
                        {
                            parsed.setToolCalls(recorded.getToolCalls());
                        }
                        if (recorded.getSchemaVersion() != null)
                        {
                            parsed.setSchemaVersion(recorded.getSchemaVersion());
                        }
                        if (recorded.getBaselineState() != null)
                        {
                            parsed.setBaselineState(recorded.getBaselineState());
                        }
                        if (recorded.getScreenshotHash() != null)
                        {
                            parsed.setScreenshotHash(recorded.getScreenshotHash());
                        }
                        if (recorded.getScreenshotHashDim() != null)
                        {
                            parsed.setScreenshotHashDim(recorded.getScreenshotHashDim());
                        }
                        if (recorded.getStatus() != null)
                        {
                            parsed.setStatus(recorded.getStatus());
                        }
                        // Prefer the recorded terminal status preserved by YamlPlaybookParser.resetExecutionState(),
                        // falling back to recorded.getStatus() for synthetic in-memory steps not passed through resetExecutionState.
                        // Never write PENDING into recordedStatus so unrecorded steps stay clean and cannot poison future parses.
                        final PlaybookStepStatus effectiveRecordedStatus =
                            (recorded.getRecordedStatus() != null && recorded.getRecordedStatus() != PlaybookStepStatus.PENDING)
                                ? recorded.getRecordedStatus()
                                : (recorded.getStatus() != null && recorded.getStatus() != PlaybookStepStatus.PENDING
                                    ? recorded.getStatus()
                                    : null);
                        if (effectiveRecordedStatus != null)
                        {
                            parsed.setRecordedStatus(effectiveRecordedStatus);
                        }
                        parsed.setFailed(recorded.isFailed());
                        if (recorded.getFailureReason() != null)
                        {
                            parsed.setFailureReason(recorded.getFailureReason());
                        }
                        final String effectiveRecordedFailureReason =
                            (recorded.getRecordedFailureReason() != null && !recorded.getRecordedFailureReason().isBlank())
                                ? recorded.getRecordedFailureReason()
                                : (recorded.getFailureReason() != null && !recorded.getFailureReason().isBlank()
                                    ? recorded.getFailureReason()
                                    : null);
                        if (effectiveRecordedFailureReason != null)
                        {
                            parsed.setRecordedFailureReason(effectiveRecordedFailureReason);
                        }
                        if (recorded.getSubSteps() != null && !recorded.getSubSteps().isEmpty() && (parsed.getSubSteps() == null || parsed.getSubSteps().isEmpty()))
                        {
                            parsed.setSubSteps(recorded.getSubSteps());
                        }

                        if (sessionSteps != null && cursor < sessionSteps.size())
                        {
                            sessionSteps.set(cursor, parsed);
                        }
                        else if (sessionSteps != null)
                        {
                            sessionSteps.add(parsed);
                        }
                        cursor++;
                    }
                    else
                    {
                        if (isStrictReplay())
                        {
                            throw new ConclusiveFailureException(String.format(
                                "Replay step count mismatch: unexpected step '%s' at index %d, but recording only has %d steps.",
                                parsed.getInstruction(),
                                cursor,
                                recordedSteps.size()
                            ));
                        }
                        if (sessionSteps != null)
                        {
                            sessionSteps.add(parsed);
                        }
                        cursor++;
                    }
                }

                this.executionContext.getTransientData().put("playbook.replayCursor", cursor);
            }
            else
            {
                if (sessionSteps == null)
                {
                    sessionSteps = new ArrayList<>(playbookSteps);
                    this.executionContext.getTransientData().put("playbook.steps", sessionSteps);
                }
                else if (sessionSteps != playbookSteps)
                {
                    try
                    {
                        sessionSteps.addAll(playbookSteps);
                    }
                    catch (final UnsupportedOperationException uoe)
                    {
                        final List<PlaybookStep> mutableSteps = new ArrayList<>(sessionSteps);
                        mutableSteps.addAll(playbookSteps);
                        sessionSteps = mutableSteps;
                        this.executionContext.getTransientData().put("playbook.steps", sessionSteps);
                    }
                }
            }
        }
        else
        {
            if (sessionSteps == null)
            {
                sessionSteps = new ArrayList<>(playbookSteps);
                this.executionContext.getTransientData().put("playbook.steps", sessionSteps);
            }
            else if (sessionSteps != playbookSteps)
            {
                try
                {
                    sessionSteps.addAll(playbookSteps);
                }
                catch (final UnsupportedOperationException uoe)
                {
                    final List<PlaybookStep> mutableSteps = new ArrayList<>(sessionSteps);
                    mutableSteps.addAll(playbookSteps);
                    sessionSteps = mutableSteps;
                    this.executionContext.getTransientData().put("playbook.steps", sessionSteps);
                }
            }
        }

        if (beforeSteps != null && !beforeSteps.isEmpty())
        {
            @SuppressWarnings("unchecked")
            final List<PlaybookStep> existingBefore = (List<PlaybookStep>) this.executionContext.getTransientData().get("playbook.beforeSteps");
            if (existingBefore == null)
            {
                this.executionContext.getTransientData().put("playbook.beforeSteps", new ArrayList<>(beforeSteps));
            }
            else
            {
                try
                {
                    existingBefore.addAll(beforeSteps);
                }
                catch (final UnsupportedOperationException uoe)
                {
                    final List<PlaybookStep> mutableBefore = new ArrayList<>(existingBefore);
                    mutableBefore.addAll(beforeSteps);
                    this.executionContext.getTransientData().put("playbook.beforeSteps", mutableBefore);
                }
            }
        }
        else if (!this.executionContext.getTransientData().containsKey("playbook.beforeSteps"))
        {
            this.executionContext.getTransientData().put("playbook.beforeSteps", new ArrayList<PlaybookStep>());
        }

        if (afterSteps != null && !afterSteps.isEmpty())
        {
            @SuppressWarnings("unchecked")
            final List<PlaybookStep> existingAfter = (List<PlaybookStep>) this.executionContext.getTransientData().get("playbook.afterSteps");
            if (existingAfter == null)
            {
                this.executionContext.getTransientData().put("playbook.afterSteps", new ArrayList<>(afterSteps));
            }
            else
            {
                try
                {
                    existingAfter.addAll(afterSteps);
                }
                catch (final UnsupportedOperationException uoe)
                {
                    final List<PlaybookStep> mutableAfter = new ArrayList<>(existingAfter);
                    mutableAfter.addAll(afterSteps);
                    this.executionContext.getTransientData().put("playbook.afterSteps", mutableAfter);
                }
            }
        }
        else if (!this.executionContext.getTransientData().containsKey("playbook.afterSteps"))
        {
            this.executionContext.getTransientData().put("playbook.afterSteps", new ArrayList<PlaybookStep>());
        }

        @SuppressWarnings("unchecked")
        List<PlaybookStep> flatSteps = (List<PlaybookStep>) this.executionContext.getTransientData().get("playbook.flatSteps");
        if (flatSteps == null)
        {
            flatSteps = new ArrayList<>();
            this.executionContext.getTransientData().put("playbook.flatSteps", flatSteps);
        }
        else if (!(flatSteps instanceof ArrayList))
        {
            flatSteps = new ArrayList<>(flatSteps);
            this.executionContext.getTransientData().put("playbook.flatSteps", flatSteps);
        }
        flattenSteps(allSteps, flatSteps);

        final long sessionStartTime = System.currentTimeMillis();
        final Object prevDefer = this.executionContext.getTransientData().get("playbook.deferSessionFinished");
        this.executionContext.getTransientData().put("playbook.deferSessionFinished", Boolean.TRUE);

        Throwable primaryFailure = null;
        try
        {
            if (beforeSteps != null && !beforeSteps.isEmpty())
            {
                for (int i = beforeSteps.size() - 1; i >= 0; i--)
                {
                    this.executionContext.pushStep(
                        ExecuteActionsStep.mapPlaybookStepToPipelineStep(beforeSteps.get(i), this, this.executionContext)
                    );
                }
                final StateMachineRunner runner = new StateMachineRunner(this);
                runner.run();
            }

            if (playbookSteps != null && !playbookSteps.isEmpty())
            {
                for (int i = playbookSteps.size() - 1; i >= 0; i--)
                {
                    this.executionContext.pushStep(
                        ExecuteActionsStep.mapPlaybookStepToPipelineStep(playbookSteps.get(i), this, this.executionContext)
                    );
                }
                final StateMachineRunner runner = new StateMachineRunner(this);
                runner.run();
            }
        }
        catch (final Throwable t)
        {
            primaryFailure = t;
            this.executionContext.getTransientData().put(ExecutionContext.KEY_LAST_EXECUTION_ERROR, t);
        }
        finally
        {
            try
            {
                if (afterSteps != null && !afterSteps.isEmpty())
                {
                    for (int i = afterSteps.size() - 1; i >= 0; i--)
                    {
                        this.executionContext.pushStep(
                            ExecuteActionsStep.mapPlaybookStepToPipelineStep(afterSteps.get(i), this, this.executionContext)
                        );
                    }
                    final StateMachineRunner runner = new StateMachineRunner(this);
                    runner.run();
                }
            }
            catch (final Throwable afterEx)
            {
                this.executionContext.getTransientData().put(ExecutionContext.KEY_LAST_EXECUTION_ERROR, afterEx);
                if (primaryFailure != null)
                {
                    primaryFailure.addSuppressed(afterEx);
                }
                else
                {
                    primaryFailure = afterEx;
                }
            }
            finally
            {
                if (prevDefer != null)
                {
                    this.executionContext.getTransientData().put("playbook.deferSessionFinished", prevDefer);
                }
                else
                {
                    this.executionContext.getTransientData().remove("playbook.deferSessionFinished");
                }
                final boolean isManagedLifecycle = Boolean.TRUE.equals(this.executionContext.getTransientData().get(ExecutionContext.KEY_MANAGED_LIFECYCLE));
                if (!isManagedLifecycle)
                {
                    if (!Boolean.TRUE.equals(this.executionContext.getTransientData().get(ExecutionContext.KEY_SESSION_FINISHED_HANDLED)))
                    {
                        this.executionContext.getTransientData().put(ExecutionContext.KEY_SESSION_FINISHED_HANDLED, true);
                        final boolean overallSuccess = (primaryFailure == null);
                        final long totalDurationMs = Math.max(1, System.currentTimeMillis() - sessionStartTime);
                        final List<String> warningsList = StateMachineRunner.collectSessionWarnings(this.executionContext);
                        final ExecutionContext prev = ExecutionContext.getActiveContext();
                        try
                        {
                            ExecutionContext.setActiveContext(this.executionContext);
                            this.eventBus.dispatch(new SessionFinishedEvent(totalDurationMs, overallSuccess, warningsList));
                            StateMachineRunner.logFinalStatsSummary(this.executionContext, totalDurationMs, overallSuccess, primaryFailure);
                            this.runPostHooks(overallSuccess);
                        }
                        finally
                        {
                            ExecutionContext.setActiveContext(prev);
                        }
                    }
                    else
                    {
                        LOGGER.warn("⚠️ Further execute() call on an unmanaged AiSession whose SessionFinishedEvent was already dispatched; its outcome ({}) is not reflected in the report. Call session.setManagedLifecycle(true) before the first execute() or use @ExtendWith(NeodymiumAiRunner.class) to aggregate multi-step session lifecycles.",
                            primaryFailure == null ? "success" : "failed: " + primaryFailure.getMessage());
                    }
                }
            }
        }

        if (primaryFailure == null)
        {
            this.executionContext.getTransientData().remove(ExecutionContext.KEY_LAST_EXECUTION_ERROR);
        }
        else
        {
            Throwable root = primaryFailure;
            while (root != null)
            {
                if (root instanceof AssertionError ae)
                {
                    throw ae;
                }
                if (root.getCause() == root)
                {
                    break;
                }
                root = root.getCause();
            }
            if (primaryFailure instanceof PipelineException pe)
            {
                throw pe;
            }
            if (primaryFailure instanceof RuntimeException re)
            {
                throw re;
            }
            if (primaryFailure instanceof Error err)
            {
                throw err;
            }
            throw new RuntimeException(primaryFailure);
        }

        final Map<String, Object> recordingMetadata = new HashMap<>(this.executionContext.getRecordingMetadata());
        recordingMetadata.put("totalLlmCalls", getTotalLlmCalls());
        recordingMetadata.put("standardCallCount", this.executionContext.getTransientData().getOrDefault(ExecutionContext.KEY_STANDARD_CALL_COUNT, 0));
        recordingMetadata.put("verificationCallCount", this.executionContext.getTransientData().getOrDefault(ExecutionContext.KEY_VERIFICATION_CALL_COUNT, 0));
        recordingMetadata.put("judgeCallCount", this.executionContext.getTransientData().getOrDefault(ExecutionContext.KEY_JUDGE_CALL_COUNT, 0));
        recordingMetadata.put("rcaCallCount", this.executionContext.getTransientData().getOrDefault(ExecutionContext.KEY_RCA_CALL_COUNT, 0));
        recordingMetadata.put("totalReplays", getTotalReplays());
        recordingMetadata.put("internalCacheHits", getInternalCacheHits());

        @SuppressWarnings("unchecked")
        final List<StepStats> stepStatsList = (List<StepStats>) this.executionContext.getTransientData().get("execution.stepStatsList");
        final Map<String, Integer> contextLevelCounts = new HashMap<>();
        int totalEscalations = 0;
        if (stepStatsList != null)
        {
            for (final StepStats stats : stepStatsList)
            {
                totalEscalations += aggregateStepStats(stats, contextLevelCounts);
            }
        }
        recordingMetadata.put("totalEscalations", totalEscalations);
        recordingMetadata.put("contextLevelCounts", contextLevelCounts);

        return new PlaybookRecording(allSteps, recordingMetadata, this.executionMode);
    }

    static int aggregateStepStats(final StepStats stats, final Map<String, Integer> contextLevelCounts)
    {
        if (stats == null)
        {
            return 0;
        }
        int escalations = 0;
        final List<String> levels = stats.getContextLevels();
        if (levels != null && !levels.isEmpty())
        {
            escalations += Math.max(0, levels.size() - 1);
            String finalLevel = null;
            for (int i = levels.size() - 1; i >= 0; i--)
            {
                final String lvl = levels.get(i);
                if (lvl != null && !lvl.isBlank())
                {
                    finalLevel = lvl.trim().toUpperCase();
                    break;
                }
            }
            if (finalLevel != null)
            {
                contextLevelCounts.put(finalLevel, contextLevelCounts.getOrDefault(finalLevel, 0) + 1);
            }
        }
        for (final StepStats child : stats.getSubStats())
        {
            escalations += aggregateStepStats(child, contextLevelCounts);
        }
        return escalations;
    }

    private static void flattenSteps(final List<PlaybookStep> source, final List<PlaybookStep> target)
    {
        if (source == null || target == null)
        {
            return;
        }
        for (final PlaybookStep s : source)
        {
            target.add(s);
            if (s.getSubSteps() != null && !s.getSubSteps().isEmpty())
            {
                flattenSteps(s.getSubSteps(), target);
            }
        }
    }

    private static String normalizeInstruction(final String instruction)
    {
        if (instruction == null)
        {
            return "";
        }
        return instruction.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /**
     * Programmatically executes a multiline steps string in this session using the active target executor.
     *
     * @param stepsContent the raw multi-line steps content or YAML string
     * @return the resulting playbook recording
     * @throws PipelineException if parsing or execution fails
     */
    public final PlaybookRecording execute(final String stepsContent) throws PipelineException
    {
        return execute(stepsContent, null);
    }

    /**
     * Programmatically executes a multiline steps string in this session with seeded dataset variables.
     *
     * @param stepsContent the raw multi-line steps content or YAML string
     * @param sessionData parameter dataset values to seed into the execution context
     * @return the resulting playbook recording
     * @throws PipelineException if parsing or execution fails
     */
    public final PlaybookRecording execute(final String stepsContent, final SessionData sessionData) throws PipelineException
    {
        if (stepsContent == null)
        {
            throw new IllegalArgumentException("Steps content must not be null.");
        }

        try
        {
            final Playbook playbook = new YamlPlaybookParser().parseString(stepsContent);
            return execute(playbook, sessionData);
        }
        catch (final IOException e)
        {
            throw new ConclusiveFailureException("Failed to parse inline playbook content", e);
        }
    }

    /**
     * Configures whether this session's lifecycle is managed externally (e.g. by a test runner or batch executor).
     * When managed, individual execute() calls do not dispatch SessionFinishedEvent or log final summaries.
     * <p>
     * An unmanaged session (the default for standalone use) finalizes on its first execute() call: the
     * SessionFinishedEvent, report and recording reflect that call only. Later execute() calls on the same session still
     * run and still throw on failure, but their outcome is not added to the already dispatched event. Call this method
     * with {@code true} before the first execute() when a session is used for several calls.
     *
     * @param managed true to defer session completion to external finalizer
     */
    public final void setManagedLifecycle(final boolean managed)
    {
        if (managed)
        {
            this.executionContext.getTransientData().put(ExecutionContext.KEY_MANAGED_LIFECYCLE, Boolean.TRUE);
            if (!this.executionContext.getTransientData().containsKey(ExecutionContext.KEY_MANAGED_START_TIME))
            {
                this.executionContext.getTransientData().put(ExecutionContext.KEY_MANAGED_START_TIME, System.currentTimeMillis());
            }
        }
        else
        {
            this.executionContext.getTransientData().remove(ExecutionContext.KEY_MANAGED_LIFECYCLE);
            this.executionContext.getTransientData().remove(ExecutionContext.KEY_MANAGED_START_TIME);
        }
    }

    /**
     * Clears any recorded last execution error from the session context.
     * Useful when an execution failure is intentionally handled or asserted in user test code.
     * <p>
     * This only influences sessions that are finalized from the recorded error, i.e. standalone sessions with a managed
     * lifecycle that end in {@link #close()}. Under {@code NeodymiumAiRunner} the JUnit verdict decides the outcome: a test
     * that catches a failed step and ends normally is reported as passed whether or not this method was called.
     */
    public final void clearLastExecutionError()
    {
        this.executionContext.getTransientData().remove(ExecutionContext.KEY_LAST_EXECUTION_ERROR);
    }

    /**
     * Authoritatively finalizes the session if not already handled, dispatching SessionFinishedEvent,
     * logging final execution statistics, and running post-execution hooks.
     */
    public final void finishSession()
    {
        finishSession(null);
    }

    /**
     * Authoritatively finalizes the session with an optional explicit failure override,
     * dispatching SessionFinishedEvent, logging final execution statistics, and running post-execution hooks.
     *
     * @param explicitFailure failure throwable to record, or null to inspect recorded context failure
     */
    public final void finishSession(final Throwable explicitFailure)
    {
        if (Boolean.TRUE.equals(this.executionContext.getTransientData().get(ExecutionContext.KEY_SESSION_FINISHED_HANDLED)))
        {
            return;
        }
        this.executionContext.getTransientData().put(ExecutionContext.KEY_SESSION_FINISHED_HANDLED, true);

        if (explicitFailure != null)
        {
            this.executionContext.getTransientData().put(ExecutionContext.KEY_LAST_EXECUTION_ERROR, explicitFailure);
        }
        final Throwable failure = (Throwable) this.executionContext.getTransientData().get(ExecutionContext.KEY_LAST_EXECUTION_ERROR);
        final boolean overallSuccess = (failure == null);
        final Long startTime = (Long) this.executionContext.getTransientData().get(ExecutionContext.KEY_MANAGED_START_TIME);
        final long totalDurationMs = (startTime != null)
            ? Math.max(1, System.currentTimeMillis() - startTime)
            : 0;

        final List<String> warningsList = StateMachineRunner.collectSessionWarnings(this.executionContext);
        final ExecutionContext prev = ExecutionContext.getActiveContext();
        try
        {
            ExecutionContext.setActiveContext(this.executionContext);
            this.eventBus.dispatch(new SessionFinishedEvent(totalDurationMs, overallSuccess, warningsList));
            StateMachineRunner.logFinalStatsSummary(this.executionContext, totalDurationMs, overallSuccess, failure);
            this.runPostHooks(overallSuccess);
        }
        finally
        {
            ExecutionContext.setActiveContext(prev);
        }
    }

    /**
     * Closes the session and associated resources, ensuring any unfinalized managed session is concluded.
     * If the session is managed or has executed steps, it is authoritatively concluded before closing resources.
     *
     * @throws Exception if closing resources fails
     */
    @Override
    public void close() throws Exception
    {
        try
        {
            final boolean isManaged = Boolean.TRUE.equals(this.executionContext.getTransientData().get(ExecutionContext.KEY_MANAGED_LIFECYCLE));
            if (isManaged)
            {
                finishSession();
            }
        }
        finally
        {
            doClose();
        }
    }

    /**
     * Subclass-specific resource cleanup hook. Default implementation is a no-op
     * to maintain backward compatibility with external subclasses.
     *
     * @throws Exception if cleanup fails
     */
    protected void doClose() throws Exception
    {
    }

    /**
     * Static factory creating a Selenide browser automation session with default LLM_ONLY execution mode.
     *
     * @return a new Selenide browser session
     */
    public static AiSession selenide()
    {
        return selenide(ExecutionMode.LLM_ONLY);
    }

    /**
     * Static factory creating a Selenide browser automation session with custom initial session data and default LLM_ONLY mode.
     *
     * @param sessionData initial session parameters
     * @return a new Selenide browser session
     */
    public static AiSession selenide(final SessionData sessionData)
    {
        return selenide(ExecutionMode.LLM_ONLY, sessionData);
    }

    /**
     * Static factory creating a Selenide browser automation session.
     *
     * @param mode the execution mode
     * @return a new Selenide browser session
     */
    public static AiSession selenide(final ExecutionMode mode)
    {
        return new SelenideBrowserSession(mode);
    }

    /**
     * Static factory creating a Selenide browser session with initial session variables.
     *
     * @param mode the execution mode
     * @param sessionData initial session parameters
     * @return a new Selenide browser session
     */
    public static AiSession selenide(final ExecutionMode mode, final SessionData sessionData)
    {
        return new SelenideBrowserSession(mode, sessionData);
    }

    /**
     * Static factory creating a REST API automation session with default LLM_ONLY execution mode.
     *
     * @return a new REST API session
     */
    public static AiSession rest()
    {
        return rest(ExecutionMode.LLM_ONLY);
    }

    /**
     * Static factory creating a REST API automation session with custom initial session data and default LLM_ONLY mode.
     *
     * @param sessionData initial session parameters
     * @return a new REST API session
     */
    public static AiSession rest(final SessionData sessionData)
    {
        return rest(ExecutionMode.LLM_ONLY, sessionData);
    }

    /**
     * Static factory creating a REST API automation session.
     *
     * @param mode the execution mode
     * @return a new REST API session
     */
    public static AiSession rest(final ExecutionMode mode)
    {
        return new RestApiSession(mode);
    }

    /**
     * Static factory creating a REST API session with initial session variables.
     *
     * @param mode the execution mode
     * @param sessionData initial session parameters
     * @return a new REST API session
     */
    public static AiSession rest(final ExecutionMode mode, final SessionData sessionData)
    {
        return new RestApiSession(mode, sessionData);
    }

    /**
     * Static factory creating a Mock testing session with default LLM_ONLY execution mode.
     *
     * @return a new mock testing session
     */
    public static AiSession mock()
    {
        return mock(ExecutionMode.LLM_ONLY);
    }

    /**
     * Static factory creating a Mock testing session with custom initial session data and default LLM_ONLY mode.
     *
     * @param sessionData initial session parameters
     * @return a new mock testing session
     */
    public static AiSession mock(final SessionData sessionData)
    {
        return mock(ExecutionMode.LLM_ONLY, sessionData);
    }

    /**
     * Static factory creating a Mock testing session with default parameters.
     *
     * @param mode the execution mode
     * @return a new mock testing session
     */
    public static AiSession mock(final ExecutionMode mode)
    {
        return mock(mode, new SessionData());
    }

    /**
     * Static factory creating a Mock testing session with initial session data.
     *
     * @param mode the execution mode
     * @param sessionData initial session parameters
     * @return a new mock testing session
     */
    public static AiSession mock(final ExecutionMode mode, final SessionData sessionData)
    {
        final LlmRegistry registry = new LlmRegistry();
        registry.registerProvider(createMockLlmProvider());
        return new MockSession(sessionData, registry, new ExecutionEventBus(), new MockTargetExecutor(), mode);
    }

    /**
     * Static shortcut method to execute a playbook using a default Selenide browser session in the specified execution mode.
     *
     * @param mode the execution mode governing the session
     * @param playbook the playbook containing steps to run
     * @return the resulting playbook recording
     * @throws Exception if execution or resource closing fails
     */
    public static PlaybookRecording execute(final ExecutionMode mode, final Playbook playbook) throws Exception
    {
        return execute(mode, playbook, null);
    }

    /**
     * Static shortcut method to execute a playbook with session data using a default Selenide browser session in the specified execution mode.
     *
     * @param mode the execution mode governing the session
     * @param playbook the playbook containing steps to run
     * @param sessionData parameter dataset values to seed into the execution context
     * @return the resulting playbook recording
     * @throws Exception if execution or resource closing fails
     */
    public static PlaybookRecording execute(final ExecutionMode mode, final Playbook playbook, final SessionData sessionData) throws Exception
    {
        try (final AiSession session = selenide(mode, sessionData))
        {
            return session.execute(playbook, sessionData);
        }
    }

    /**
     * Static factory creating a mock LLM provider that returns complete_step for testing.
     *
     * @return a mock LlmProvider
     */
    public static LlmProvider createMockLlmProvider()
    {
        return new LlmProvider()
        {
            @Override
            public LlmResponse chat(final LlmRequest request)
            {
                return new LlmResponse("[]", new TokenUsage(10, 0, 10), "mock-model", List.of(new ToolCall("mock_call", "complete_step", JsonNodeFactory.instance.objectNode())), null);
            }

            @Override
            public Set<LlmCapability> getCapabilities()
            {
                return Set.of(LlmCapability.values());
            }
        };
    }

    /**
     * Static factory method to instantiate a Mock session with custom mocks for unit testing.
     *
     * @param data the session variables
     * @param registry the LLM registry
     * @param bus the event bus
     * @param executor the target driver
     * @return a mock execution session
     */
    public static AiSession mock(
        final ExecutionMode mode,
        final SessionData data,
        final LlmRegistry registry,
        final ExecutionEventBus bus,
        final TargetExecutor executor
    )
    {
        return new MockSession(data, registry, bus, executor, mode != null ? mode : ExecutionMode.LLM_ONLY);
    }

    public static AiSession mock(
        final SessionData data,
        final LlmRegistry registry,
        final ExecutionEventBus bus,
        final TargetExecutor executor
    )
    {
        return mock(ExecutionMode.LLM_ONLY, data, registry, bus, executor);
    }

    private static void copySessionDataEntries(final SessionData source, final SessionData target)
    {
        if (source == null || target == null || source == target)
        {
            return;
        }
        source.getStaticEntries().forEach((k, entry) -> {
            if (entry != null)
            {
                target.putDatasetVariable(k, entry.value(), entry.sensitive());
            }
        });
        source.getDynamicEntries().forEach((k, entry) -> {
            if (entry == null)
            {
                return;
            }
            if (source.isStoredVariable(k))
            {
                target.putStored(k, entry.value(), entry.sensitive());
            }
            else if (source.isRuntimeVariable(k))
            {
                target.putRuntime(k, entry.value(), entry.sensitive());
            }
            else
            {
                target.putDatasetVariable(k, entry.value(), entry.sensitive());
            }
        });
    }
}
