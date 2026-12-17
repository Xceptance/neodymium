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

import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.SelenideElement;
import com.codeborne.selenide.WebDriverRunner;
import com.codeborne.selenide.ex.ElementNotFound;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.event.structural.ActionExecutedEvent;
import org.neodymium.ai.executor.TargetExecutor;
import org.neodymium.ai.executor.selenide.PageAnalyzer;
import org.neodymium.ai.executor.selenide.SelenideElementFinder;
import org.neodymium.ai.executor.selenide.plugins.ClickAction;
import org.neodymium.ai.executor.selenide.plugins.ClickAction.CoordinateTarget;
import org.neodymium.ai.model.DomFeatureVector;
import org.neodymium.ai.model.LocatorCascadeResolver;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.model.UnresolvableVariableException;
import org.neodymium.ai.pipeline.ConclusiveFailureException;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.pipeline.steps.AgentToolLoopStep;
import org.neodymium.ai.prompt.DefaultActionSanitizer;
import org.neodymium.ai.prompt.SanitizationContext;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.tool.AiTool;
import org.neodymium.ai.tool.SimpleToolContext;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolCallFieldWalker;
import org.neodymium.ai.tool.ToolCallVariableResolver;
import org.neodymium.ai.tool.ToolContext;
import org.neodymium.ai.tool.ToolRegistry;
import org.neodymium.ai.tool.ToolResult;
import org.neodymium.ai.tool.browser.BrowserToolProvider;
import org.neodymium.ai.tool.browser.ReanchoringBridge;
import org.neodymium.ai.util.DomQuiescenceWatcher;
import org.neodymium.ai.util.ScreenshotHasher;
import org.openqa.selenium.ElementNotInteractableException;
import org.openqa.selenium.NoSuchElementException;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.TimeoutException;
import org.openqa.selenium.WebDriver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Replay engine executing recorded {@link ToolCall}s directly via {@link ToolRegistry}
 * without invoking LLMs. Supports offline sub-millisecond similarity healing and Tier 2
 * perceptual visual dHash matching when selectors shift between application versions.
 *
 * @author AI-generated: Gemini 3.7 Flash
 * @author Xceptance GmbH 2026
 */
public final class PlaybookToolReplayer
{
    private static final Logger LOGGER = LoggerFactory.getLogger(PlaybookToolReplayer.class);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private PlaybookToolReplayer()
    {
    }

    /**
     * Replays all recorded tool calls of a playbook step using the provided registry and context.
     *
     * @param step the playbook step to replay
     * @param registry tool registry containing registered tools
     * @param context tool context for execution
     * @return tool result summarizing replay outcome
     * @throws Exception if execution fails or unrecoverable defect occurs
     */
    public static ToolResult replayStep(
            final PlaybookStep step,
            final ToolRegistry registry,
            final ToolContext context) throws Exception
    {
        return replayStep(step, registry, context, null);
    }

    /**
     * Replays all recorded tool calls of a playbook step using the provided registry, context, and session data.
     *
     * @param step the playbook step to replay
     * @param registry tool registry containing registered tools
     * @param context tool context for execution
     * @param sessionData session data for variable resolution
     * @return tool result summarizing replay outcome
     * @throws Exception if execution fails or unrecoverable defect occurs
     */
    public static ToolResult replayStep(
            final PlaybookStep step,
            final ToolRegistry registry,
            final ToolContext context,
            final SessionData sessionData) throws Exception
    {
        return replayStep(step, registry, context, sessionData, null);
    }

    /**
     * Replays all recorded tool calls of a playbook step using the provided registry, context, session data, and target executor.
     *
     * @param step the playbook step to replay
     * @param registry tool registry containing registered tools
     * @param context tool context for execution
     * @param sessionData session data for variable resolution
     * @param targetExecutor target executor for fallback action dispatch
     * @return tool result summarizing replay outcome
     * @throws Exception if execution fails or unrecoverable defect occurs
     */
    public static ToolResult replayStep(
            final PlaybookStep step,
            final ToolRegistry registry,
            final ToolContext context,
            final SessionData sessionData,
            final TargetExecutor targetExecutor) throws Exception
    {
        if (step == null)
        {
            throw new IllegalArgumentException("PlaybookStep must not be null.");
        }

        final String schemaVersion = step.getSchemaVersion();
        if (schemaVersion == null || !PlaybookStep.CURRENT_SCHEMA_VERSION.equals(schemaVersion.trim()))
        {
            throw new IncompatiblePlaybookSchemaException(schemaVersion, PlaybookStep.CURRENT_SCHEMA_VERSION);
        }

        final ToolRegistry effectiveRegistry = registry != null ? registry : createDefaultRegistry();
        final ToolContext effectiveContext = context != null ? context : new SimpleToolContext(effectiveRegistry);
        final AiSession session = effectiveContext.getVariable("neodymium.session", AiSession.class).orElse(null);
        final SessionData effectiveSessionData = sessionData != null
            ? sessionData
            : effectiveContext.getVariable("neodymium.sessionData", SessionData.class)
                .or(() -> effectiveContext.getVariable("neodymium.executionContext", ExecutionContext.class)
                    .map(ExecutionContext::getSessionData))
                .orElseGet(() -> session != null ? session.getSessionData() : null);
        if (effectiveSessionData != null && effectiveContext.getVariable("neodymium.sessionData", SessionData.class).isEmpty())
        {
            effectiveContext.setVariable("neodymium.sessionData", effectiveSessionData);
        }
        final TargetExecutor effectiveExecutor = targetExecutor != null
            ? targetExecutor
            : effectiveContext.getVariable("neodymium.targetExecutor", TargetExecutor.class).orElse(null);

        final List<ToolCall> toolCalls = new ArrayList<>(step.getToolCalls());
        if (toolCalls.isEmpty())
        {
            LOGGER.debug("No tool calls recorded for step: {}", step.getInstruction());
            step.setStatus(PlaybookStepStatus.SUCCESS);
            return ToolResult.success(UUID.randomUUID().toString(), "No tool calls recorded for step");
        }

        LOGGER.info("▶ Replaying {} tool calls for step: \"{}\"", toolCalls.size(), step.getInstruction());

        final ExecutionMode executionMode = effectiveContext.getVariable("neodymium.executionMode", ExecutionMode.class)
                .orElseGet(() -> {
                    if (session != null && session.getExecutionMode() != null)
                    {
                        return session.getExecutionMode();
                    }
                    return AiConfiguration.getInstance().getExecutionMode();
                });

        boolean anyHealed = false;

        for (int i = 0; i < toolCalls.size(); i++)
        {
            final ToolCall rawCall = toolCalls.get(i);
            final ToolCall variableResolvedCall = resolveVariables(rawCall, effectiveSessionData);

            // Attempt locator self-healing if candidates or DomFeatureVector are available,
            // strictly bypassing in REPLAY_STRICT or when healing is unsupported
            ToolCall healedCall = null;
            if (executionMode != ExecutionMode.REPLAY_STRICT && (executionMode == null || executionMode.supportsHealing()))
            {
                try
                {
                    healedCall = attemptHealing(variableResolvedCall, step, i, effectiveContext);
                }
                catch (final AssertionError | Exception e)
                {
                    LOGGER.debug("Self-healing evaluation skipped due to exception: {}", e.getMessage());
                }
            }
            final ToolCall intermediateCall;
            if (healedCall != null)
            {
                intermediateCall = healedCall;
                anyHealed = true;
            }
            else
            {
                intermediateCall = variableResolvedCall;
            }

            // Check if tool is complete_step completion marker
            if ("complete_step".equals(intermediateCall.toolName()))
            {
                LOGGER.debug("Skipping completion marker tool 'complete_step' during replay");
                continue;
            }

            final ToolCall finalCall = intermediateCall;
            final boolean isToolHealed = healedCall != null;

            if (executionMode == ExecutionMode.REPLAY_STRICT)
            {
                verifyStrictReplayGuards(finalCall, step, i, effectiveContext);
            }

            // Check if tool is registered
            final Optional<AiTool> toolOpt = effectiveRegistry.getTool(finalCall.toolName());
            ToolResult result;
            if (toolOpt.isPresent())
            {
                try
                {
                    result = toolOpt.get().execute(finalCall, effectiveContext);
                    dispatchActionEvent(step, session, effectiveSessionData, rawCall, finalCall, isToolHealed, true);
                    syncStepActionOnSuccess(step, i, rawCall, variableResolvedCall, finalCall, isToolHealed, effectiveSessionData);
                }
                catch (final AssertionError e)
                {
                    dispatchActionEvent(step, session, effectiveSessionData, rawCall, finalCall, isToolHealed, false);
                    step.setStatus(PlaybookStepStatus.FAILED);
                    step.setFailed(true);
                    step.setFailureReason(e.getMessage());
                    if (PlaybookStep.isAssertionToolName(finalCall.toolName()) || (step != null && step.isAssertionStep()))
                    {
                        throw new ConclusiveFailureException("Assertion failed during replay: " + e.getMessage(), e);
                    }
                    throw e;
                }
                catch (final Exception e)
                {
                    ToolResult retryResult = null;
                    if (!isToolHealed && executionMode != ExecutionMode.REPLAY_STRICT
                            && (executionMode == null || executionMode.supportsHealing())
                            && isRecoverableElementFailure(e))
                    {
                        LOGGER.info("⚠️ Replay tool call '{}' failed with {}. Attempting reactive fallback self-healing...", finalCall.toolName(), e.getClass().getSimpleName());
                        DomQuiescenceWatcher.waitForDomQuiet(Duration.ofMillis(1200), Duration.ofMillis(100));
                        ToolCall reactiveHealedCall = null;
                        try
                        {
                            reactiveHealedCall = attemptHealing(variableResolvedCall, step, i, effectiveContext);
                        }
                        catch (final AssertionError | Exception healEx)
                        {
                            LOGGER.debug("Reactive fallback self-healing evaluation skipped due to exception: {}", healEx.getMessage());
                        }

                        if (reactiveHealedCall != null && !reactiveHealedCall.equals(finalCall))
                        {
                            LOGGER.info("🧬 Reactive fallback healed locator to: {}", reactiveHealedCall.arguments());
                            try
                            {
                                retryResult = toolOpt.get().execute(reactiveHealedCall, effectiveContext);
                                dispatchActionEvent(step, session, effectiveSessionData, rawCall, reactiveHealedCall, true, true);
                                syncStepActionOnSuccess(step, i, rawCall, variableResolvedCall, reactiveHealedCall, true, effectiveSessionData);
                                anyHealed = true;
                            }
                            catch (final Exception retryEx)
                            {
                                LOGGER.warn("Reactive fallback healed execution failed: {}", retryEx.getMessage());
                            }
                        }
                    }

                    if (retryResult != null)
                    {
                        result = retryResult;
                    }
                    else
                    {
                        dispatchActionEvent(step, session, effectiveSessionData, rawCall, finalCall, isToolHealed, false);
                        step.setStatus(PlaybookStepStatus.FAILED);
                        step.setFailed(true);
                        step.setFailureReason(e.getMessage());
                        if (PlaybookStep.isAssertionToolName(finalCall.toolName()) || (step != null && step.isAssertionStep()))
                        {
                            throw new ConclusiveFailureException("Assertion failed during replay: " + e.getMessage(), e);
                        }
                        throw e;
                    }
                }
            }
            else if (effectiveExecutor != null)
            {
                final Action mapped = AgentToolLoopStep.mapToolCallToAction(finalCall);
                try
                {
                    effectiveExecutor.execute(mapped);
                    result = ToolResult.success(finalCall.callId(), "Action executed via TargetExecutor");
                    dispatchActionEvent(step, session, effectiveSessionData, rawCall, finalCall, isToolHealed, true);
                    syncStepActionOnSuccess(step, i, rawCall, variableResolvedCall, finalCall, isToolHealed, effectiveSessionData);
                }
                catch (final AssertionError e)
                {
                    dispatchActionEvent(step, session, effectiveSessionData, rawCall, finalCall, isToolHealed, false);
                    step.setStatus(PlaybookStepStatus.FAILED);
                    step.setFailed(true);
                    step.setFailureReason(e.getMessage());
                    if (PlaybookStep.isAssertionToolName(finalCall.toolName()) || (step != null && step.isAssertionStep()))
                    {
                        throw new ConclusiveFailureException("Assertion failed during replay: " + e.getMessage(), e);
                    }
                    throw e;
                }
                catch (final Exception e)
                {
                    ToolResult retryResult = null;
                    if (!isToolHealed && executionMode != ExecutionMode.REPLAY_STRICT
                            && (executionMode == null || executionMode.supportsHealing())
                            && isRecoverableElementFailure(e))
                    {
                        LOGGER.info("⚠️ Replay executor action failed with {}. Attempting reactive fallback self-healing...", e.getClass().getSimpleName());
                        DomQuiescenceWatcher.waitForDomQuiet(Duration.ofMillis(1200), Duration.ofMillis(100));
                        ToolCall reactiveHealedCall = null;
                        try
                        {
                            reactiveHealedCall = attemptHealing(variableResolvedCall, step, i, effectiveContext);
                        }
                        catch (final AssertionError | Exception healEx)
                        {
                            LOGGER.debug("Reactive fallback self-healing evaluation skipped due to exception: {}", healEx.getMessage());
                        }

                        if (reactiveHealedCall != null && !reactiveHealedCall.equals(finalCall))
                        {
                            final Action reactiveMapped = AgentToolLoopStep.mapToolCallToAction(reactiveHealedCall);
                            try
                            {
                                effectiveExecutor.execute(reactiveMapped);
                                retryResult = ToolResult.success(reactiveHealedCall.callId(), "Action executed via TargetExecutor after reactive self-healing");
                                dispatchActionEvent(step, session, effectiveSessionData, rawCall, reactiveHealedCall, true, true);
                                syncStepActionOnSuccess(step, i, rawCall, variableResolvedCall, reactiveHealedCall, true, effectiveSessionData);
                                anyHealed = true;
                            }
                            catch (final Exception retryEx)
                            {
                                LOGGER.warn("Reactive fallback executor execution failed: {}", retryEx.getMessage());
                            }
                        }
                    }

                    if (retryResult != null)
                    {
                        result = retryResult;
                    }
                    else
                    {
                        dispatchActionEvent(step, session, effectiveSessionData, rawCall, finalCall, isToolHealed, false);
                        step.setStatus(PlaybookStepStatus.FAILED);
                        step.setFailed(true);
                        step.setFailureReason(e.getMessage());
                        if (PlaybookStep.isAssertionToolName(finalCall.toolName()) || (step != null && step.isAssertionStep()))
                        {
                            throw new ConclusiveFailureException("Assertion failed during replay: " + e.getMessage(), e);
                        }
                        throw e;
                    }
                }
            }
            else
            {
                throw new IllegalArgumentException("Unknown tool during replay: " + finalCall.toolName());
            }

            if (result != null && result.status() == ToolResult.Status.ERROR)
            {
                step.setStatus(PlaybookStepStatus.FAILED);
                step.setFailed(true);
                step.setFailureReason(result.content());
                if (PlaybookStep.isAssertionToolName(finalCall.toolName()) || (step != null && step.isAssertionStep()))
                {
                    throw new ConclusiveFailureException("Assertion failed during replay: " + result.content());
                }
                if (result.content() != null && result.content().startsWith("AssertionError"))
                {
                    throw new AssertionError(result.content());
                }
                throw new RuntimeException("Tool execution error in '" + finalCall.toolName() + "': " + result.content());
            }
        }

        final boolean isTransientHealed = session != null && session.getExecutionContext() != null
                && Boolean.TRUE.equals(session.getExecutionContext().getTransientData().get(ExecutionContext.KEY_IS_HEALED_STEP));
        if (anyHealed || step.getStatus() == PlaybookStepStatus.HEALED || isTransientHealed)
        {
            step.setStatus(PlaybookStepStatus.HEALED);
            step.setSchemaVersion(PlaybookStep.CURRENT_SCHEMA_VERSION);
            if (session != null && session.getExecutionContext() != null && session.getExecutionContext().getTransientData() != null)
            {
                session.getExecutionContext().getTransientData().put(ExecutionContext.KEY_IS_HEALED_STEP, Boolean.TRUE);
            }
            LOGGER.info("✨ Step successfully replayed with self-healing: \"{}\"", step.getInstruction());
        }
        else
        {
            step.setStatus(PlaybookStepStatus.SUCCESS);
            LOGGER.info("✅ Step successfully replayed: \"{}\"", step.getInstruction());
        }

        return ToolResult.success(UUID.randomUUID().toString(), "Successfully replayed " + toolCalls.size() + " tool calls");
    }

    private static void dispatchActionEvent(
        final PlaybookStep step,
        final AiSession session,
        final SessionData sessionData,
        final ToolCall rawCall,
        final ToolCall finalCall,
        final boolean isHealed,
        final boolean success
    )
    {
        if (session == null || session.getEventBus() == null)
        {
            return;
        }

        final SessionData effectiveSessionData = sessionData != null ? sessionData : session.getSessionData();
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
        final ToolCall baseCall = rawCall != null ? rawCall : finalCall;
        final SanitizationContext stepCtx = effectiveSessionData != null && step != null
            ? SanitizationContext.forStep(step, effectiveSessionData)
            : null;
        final ToolCall normalizedCanonical = effectiveSessionData != null && baseCall != null
            ? (stepCtx != null
                ? ToolCallVariableResolver.normalizePlaceholders(
                    baseCall, effectiveSessionData, stepCtx.explicitStepVariables())
                : ToolCallVariableResolver.normalizePlaceholders(baseCall, effectiveSessionData))
            : baseCall;
        final Action mappedCanonical = AgentToolLoopStep.mapToolCallToAction(normalizedCanonical);
        final Action canonicalAction = effectiveSessionData != null
            ? sanitizer.sanitize(mappedCanonical, effectiveSessionData, stepCtx)
            : mappedCanonical;

        ToolCall safeResolvedCall = baseCall;
        if (effectiveSessionData != null && baseCall != null)
        {
            try
            {
                safeResolvedCall = ToolCallVariableResolver.resolveNonSensitiveVariables(baseCall, effectiveSessionData);
            }
            catch (final UnresolvableVariableException e)
            {
                safeResolvedCall = normalizedCanonical;
            }
        }
        if (isHealed && finalCall != null && safeResolvedCall != null)
        {
            safeResolvedCall = overlayHealedLocatorArgs(safeResolvedCall, finalCall);
        }

        Action resolvedAction = AgentToolLoopStep.mapToolCallToAction(safeResolvedCall);
        if (effectiveSessionData != null)
        {
            resolvedAction = sanitizer.sanitizeSecretsOnly(resolvedAction, effectiveSessionData, stepCtx);
        }

        if (isHealed && canonicalAction != null)
        {
            final String origTarget = canonicalAction.getExpectedTarget() != null && !canonicalAction.getExpectedTarget().isBlank()
                ? canonicalAction.getExpectedTarget()
                : canonicalAction.getTarget();
            resolvedAction.setExpectedTarget(origTarget);
            resolvedAction.setHealed(true);
            session.getEventBus().dispatch(new ActionExecutedEvent(canonicalAction, resolvedAction, success, null, true));
        }
        else
        {
            session.getEventBus().dispatch(new ActionExecutedEvent(canonicalAction, resolvedAction, success));
        }
    }

    private static void syncStepActionOnSuccess(
        final PlaybookStep step,
        final int callIndex,
        final ToolCall rawCall,
        final ToolCall canonicalCall,
        final ToolCall finalCall,
        final boolean isHealed,
        final SessionData sessionData
    )
    {
        if (step == null)
        {
            return;
        }

        if (isHealed)
        {
            syncHealedToolCall(step, callIndex, rawCall, finalCall, sessionData);
        }

        if (step.getActions() == null || callIndex < 0 || callIndex >= step.getActions().size())
        {
            return;
        }

        final Action act = step.getActions().get(callIndex);
        if (act == null)
        {
            return;
        }

        if (isHealed && (rawCall != null || canonicalCall != null))
        {
            final Action rawMappedAction = AgentToolLoopStep.mapToolCallToAction(rawCall != null ? rawCall : canonicalCall);
            final Action resolvedAction = AgentToolLoopStep.mapToolCallToAction(finalCall);
            final String origTarget = act.getExpectedTarget() != null && !act.getExpectedTarget().isBlank()
                ? act.getExpectedTarget()
                : (rawMappedAction.getExpectedTarget() != null && !rawMappedAction.getExpectedTarget().isBlank()
                    ? rawMappedAction.getExpectedTarget()
                    : rawMappedAction.getTarget());
            final DomFeatureVector healedVector = parseDomFeatureVector(finalCall);
            final Action persistedAction;
            if (sessionData != null)
            {
                final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
                final SanitizationContext stepCtx = SanitizationContext.forStep(step, sessionData);
                final Action scrubbedBase = sanitizer.sanitizeSecretsOnly(act, sessionData, stepCtx);
                final List<String> tempValues = "store".equals(ToolCallFieldWalker.normalizeToolName(act.getType())) && act.getValues() != null
                    ? act.getValues()
                    : List.of();
                final Action tempOrig = new Action(act.getType(), origTarget != null ? origTarget : "", tempValues, "", "");
                tempOrig.setDomFeatureVector(healedVector);
                final Action scrubbedHealedMeta = sanitizer.sanitizeSecretsOnly(tempOrig, sessionData, stepCtx);
                final String scrubbedOrig = origTarget != null ? scrubbedHealedMeta.getTarget() : null;
                final String sanitizedHealedTarget = sanitizer.sanitize(
                    new Action(act.getType(), resolvedAction.getTarget(), tempValues, "", ""),
                    sessionData, stepCtx).getTarget();
                final DomFeatureVector sanitizedHealedVector = healedVector != null
                    ? scrubbedHealedMeta.getDomFeatureVector()
                    : scrubbedBase.getDomFeatureVector();
                persistedAction = applyHealedActionMetadata(
                    scrubbedBase.withTarget(sanitizedHealedTarget),
                    scrubbedOrig,
                    act.getSubStepIndex(),
                    scrubbedBase.getSubStepInstruction(),
                    sanitizedHealedVector);
                if (persistedAction.getToolCall() != null && callIndex < step.getToolCalls().size())
                {
                    persistedAction.setToolCall(step.getToolCalls().get(callIndex));
                }
            }
            else
            {
                persistedAction = applyHealedActionMetadata(
                    act.withTarget(resolvedAction.getTarget()),
                    origTarget,
                    act.getSubStepIndex(),
                    act.getSubStepInstruction(),
                    healedVector);
            }
            step.getActions().set(callIndex, persistedAction);
            if (callIndex == 0 && healedVector != null && step.getDomFeatureVector() != null)
            {
                step.setDomFeatureVector(persistedAction.getDomFeatureVector());
            }
        }
        else if (!isHealed && act.isHealed())
        {
            // Converge cleanly replayed steps back to unhealed metadata on disk
            act.setHealed(false);
            act.setExpectedTarget(null);
            act.setOriginalTarget(null);
            act.setHealedFrom(null);
        }
    }

    private static Action applyHealedActionMetadata(
            final Action targetAction,
            final String origTarget,
            final Integer subStepIndex,
            final String subStepInstruction,
            final DomFeatureVector healedVector)
    {
        targetAction.setExpectedTarget(origTarget);
        targetAction.setOriginalTarget(origTarget);
        targetAction.setHealedFrom(origTarget);
        targetAction.setHealed(true);
        targetAction.setSubStepIndex(subStepIndex);
        targetAction.setSubStepInstruction(subStepInstruction);
        if (healedVector != null)
        {
            targetAction.setDomFeatureVector(healedVector);
        }
        return targetAction;
    }

    private static void syncHealedToolCall(
        final PlaybookStep step,
        final int callIndex,
        final ToolCall rawCall,
        final ToolCall finalCall,
        final SessionData sessionData
    )
    {
        final List<ToolCall> updatedCalls = new ArrayList<>(step.getToolCalls());
        if (callIndex < 0 || callIndex >= updatedCalls.size() || rawCall == null || finalCall == null)
        {
            return;
        }

        // Preserve variable placeholders and unchanged literals in rawCall while sanitizing only newly healed locator/DOM args
        final ToolCall sanitizedCall;
        if (sessionData != null)
        {
            final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
            final SanitizationContext stepCtx = SanitizationContext.forStep(step, sessionData);
            final ToolCall scrubbedRawCall = sanitizer.sanitizeSecretsOnly(rawCall, sessionData, stepCtx);
            final ObjectNode healedOnlyArgs = MAPPER.createObjectNode();
            final JsonNode rawArgs = rawCall.arguments();
            final JsonNode finalArgs = finalCall.arguments();
            if ("store".equals(ToolCallFieldWalker.normalizeToolName(rawCall.toolName())))
            {
                for (final String storeCtxKey : List.of("variableName", "variable", "name", "key", "values", "value"))
                {
                    if (rawArgs != null && rawArgs.hasNonNull(storeCtxKey))
                    {
                        healedOnlyArgs.set(storeCtxKey, rawArgs.get(storeCtxKey).deepCopy());
                    }
                    else if (finalArgs != null && finalArgs.hasNonNull(storeCtxKey))
                    {
                        healedOnlyArgs.set(storeCtxKey, finalArgs.get(storeCtxKey).deepCopy());
                    }
                }
            }
            if (finalArgs != null)
            {
                for (final String key : List.of("selector", "target", "x", "y", "domFeatureVector"))
                {
                    if (finalArgs.hasNonNull(key))
                    {
                        healedOnlyArgs.set(key, finalArgs.get(key).deepCopy());
                    }
                }
            }
            final ToolCall sanitizedHealedOnly = sanitizer.sanitizeToolCall(
                new ToolCall(rawCall.callId(), rawCall.toolName(), healedOnlyArgs),
                sessionData,
                stepCtx);
            sanitizedCall = overlayHealedLocatorArgs(scrubbedRawCall, sanitizedHealedOnly);
        }
        else
        {
            sanitizedCall = overlayHealedLocatorArgs(rawCall, finalCall);
        }
        updatedCalls.set(callIndex, sanitizedCall);
        step.setToolCalls(updatedCalls);
    }

    private static ToolCall overlayHealedLocatorArgs(final ToolCall baseCall, final ToolCall healedCall)
    {
        if (baseCall == null || healedCall == null)
        {
            return baseCall;
        }

        final ObjectNode updatedArgs = baseCall.arguments() != null
            ? baseCall.arguments().deepCopy()
            : MAPPER.createObjectNode();
        final JsonNode finalArgs = healedCall.arguments();
        if (finalArgs != null)
        {
            if (finalArgs.hasNonNull("selector"))
            {
                updatedArgs.set("selector", finalArgs.get("selector").deepCopy());
            }
            if (finalArgs.hasNonNull("target"))
            {
                updatedArgs.set("target", finalArgs.get("target").deepCopy());
            }
            syncOptionalArg(finalArgs, updatedArgs, "x");
            syncOptionalArg(finalArgs, updatedArgs, "y");
            if (finalArgs.hasNonNull("domFeatureVector"))
            {
                updatedArgs.set("domFeatureVector", finalArgs.get("domFeatureVector").deepCopy());
            }
        }

        return new ToolCall(baseCall.callId(), baseCall.toolName(), updatedArgs);
    }

    private static void syncOptionalArg(final JsonNode finalArgs, final ObjectNode updatedRawArgs, final String field)
    {
        if (finalArgs.hasNonNull(field))
        {
            updatedRawArgs.set(field, finalArgs.get(field).deepCopy());
        }
        else
        {
            updatedRawArgs.remove(field);
        }
    }

    private static DomFeatureVector parseDomFeatureVector(final ToolCall call)
    {
        if (call == null || call.arguments() == null || !call.arguments().hasNonNull("domFeatureVector"))
        {
            return null;
        }
        try
        {
            return MAPPER.treeToValue(call.arguments().get("domFeatureVector"), DomFeatureVector.class);
        }
        catch (final Exception ignored)
        {
            return null;
        }
    }

    /**
     * Replays a step within an {@link ExecutionContext}.
     *
     * @param step playbook step
     * @param registry tool registry
     * @param executionContext pipeline execution context
     * @return tool result
     * @throws Exception on error
     */
    public static ToolResult replayStep(
            final PlaybookStep step,
            final ToolRegistry registry,
            final ExecutionContext executionContext) throws Exception
    {
        final ToolRegistry effectiveRegistry = registry != null ? registry : createDefaultRegistry();
        final ToolContext toolContext = new SimpleToolContext(effectiveRegistry);
        if (executionContext != null)
        {
            toolContext.setVariable("neodymium.executionContext", executionContext);
            if (executionContext.getSessionData() != null)
            {
                toolContext.setVariable("neodymium.sessionData", executionContext.getSessionData());
            }
            final Integer replays = (Integer) executionContext.getTransientData().getOrDefault(ExecutionContext.KEY_TOTAL_REPLAYS, 0);
            executionContext.getTransientData().put(ExecutionContext.KEY_TOTAL_REPLAYS, replays + 1);
            return replayStep(step, effectiveRegistry, toolContext, executionContext.getSessionData());
        }
        return replayStep(step, effectiveRegistry, toolContext, null);
    }

    private static ToolCall resolveVariables(final ToolCall call, final SessionData sessionData)
    {
        return ToolCallVariableResolver.resolveVariables(call, sessionData);
    }

    private static ToolCall attemptHealing(
            final ToolCall call,
            final PlaybookStep step,
            final int callIndex,
            final ToolContext context)
    {
        final JsonNode args = call.arguments();
        if (args == null || (!args.hasNonNull("target") && !args.hasNonNull("selector")))
        {
            return null;
        }

        final ExecutionMode executionMode = context != null
                ? context.getVariable("neodymium.executionMode", ExecutionMode.class).orElse(null)
                : null;
        if (executionMode == ExecutionMode.REPLAY_STRICT || (executionMode != null && !executionMode.supportsHealing()))
        {
            return null;
        }

        // Only interactive / actionable tools targeting an element can be healed.
        // Read-only inspection / navigation tools must never trigger locator healing.
        final String toolName = call.toolName() != null ? call.toolName().trim().toLowerCase(Locale.ROOT) : "";
        final String cleanTool = stripNamespacePrefix(toolName);
        if ("query_dom".equals(toolName) || "inspect_element".equals(toolName) || "execute_script".equals(toolName)
                || "take_screenshot".equals(toolName) || "screenshot".equals(toolName) || "navigate".equals(toolName)
                || "browser_navigate".equals(toolName) || "get_page_source".equals(toolName)
                || "assert_url".equals(toolName) || "browser_assert_url".equals(toolName)
                || "assert_title".equals(toolName) || "browser_assert_title".equals(toolName)
                || "assert_count".equals(toolName) || "browser_assert_count".equals(toolName)
                || (("store".equals(cleanTool) || "browser_store".equals(cleanTool))
                        && "count".equalsIgnoreCase(args.path("mode").asText("").trim())))
        {
            return null;
        }

        final boolean requireVisible;
        if (isAssertElementStateTool(cleanTool))
        {
            final List<String> resolvedStates = resolveAssertElementStates(args);
            if (shouldSkipProactiveHealingForElementState(resolvedStates))
            {
                return null;
            }
            requireVisible = requiresVisibleTargetForElementState(resolvedStates);
        }
        else
        {
            requireVisible = true;
        }

        final String currentTarget = args.hasNonNull("target") ? args.path("target").asText().trim() : args.path("selector").asText().trim();
        final boolean isCoordinateTarget = currentTarget.startsWith("coord:")
                || (args.hasNonNull("x") && args.hasNonNull("y") && (!args.hasNonNull("selector") || args.path("selector").asText().isBlank()));
        if (currentTarget.isBlank() && !isCoordinateTarget)
        {
            return null;
        }

        // Check if DomFeatureVector is recorded
        final DomFeatureVector recordedVector = extractRecordedVector(args, step, callIndex);
        if (recordedVector == null)
        {
            return null;
        }

        if (isCoordinateTarget)
        {
            if (WebDriverRunner.hasWebDriverStarted())
            {
                final int[] resolvedCoords = resolveCoordinatePoint(args, currentTarget);
                final int x = resolvedCoords[0];
                final int y = resolvedCoords[1];
                final WebDriver driver = WebDriverRunner.getWebDriver();
                final ReanchoringBridge.ReanchoredElement liveEl = ReanchoringBridge.resolveElementAtPoint(driver, x, y);
                if (matchesRecordedIdentity(liveEl, recordedVector)
                        && evaluateCoordinateVisualTile(driver, x, y, liveEl, recordedVector, context).matched())
                {
                    return null;
                }
            }
            else if (context == null || context.getVariable("liveCandidates", Object.class).isEmpty())
            {
                return null;
            }
        }
        else
        {
            // If the current target is already directly available on the live page for the required
            // visibility contract, no healing is needed. Never overwrite or corrupt a working locator.
            try
            {
                if (WebDriverRunner.hasWebDriverStarted() && isTargetDirectlyAvailable(currentTarget, requireVisible))
                {
                    return null;
                }
            }
            catch (final AssertionError | Exception ignored)
            {
            }
        }

        // Optional steps (e.g. dismissible modals, cookie banners) must not perform heavy full-DOM healing scans
        if (step != null && step.isOptional())
        {
            return null;
        }

        // Check for live candidate vectors provided via context variable or dynamically extracted from active page
        List<DomFeatureVector> liveCandidates = null;
        final Object candidateObj = context != null ? context.getVariable("liveCandidates", Object.class).orElse(null) : null;
        if (candidateObj instanceof final List<?> candidateList && !candidateList.isEmpty()
                && candidateList.get(0) instanceof DomFeatureVector)
        {
            @SuppressWarnings("unchecked")
            final List<DomFeatureVector> cast = (List<DomFeatureVector>) candidateList;
            liveCandidates = cast;
        }
        else if (WebDriverRunner.hasWebDriverStarted())
        {
            // For standard CSS or ID locators, wait for in-flight DOM mutations and network requests to settle cleanly
            if (!currentTarget.contains("data-ai=") && !currentTarget.contains("#xc"))
            {
                DomQuiescenceWatcher.waitForDomQuiet(Duration.ofMillis(400), Duration.ofMillis(50));
                if (isTargetDirectlyAvailable(currentTarget, requireVisible))
                {
                    return null;
                }
            }

            try
            {
                liveCandidates = new PageAnalyzer().extractFeatureVectors(WebDriverRunner.getWebDriver());
            }
            catch (final Exception ignored)
            {
            }
        }

        if (liveCandidates != null && !liveCandidates.isEmpty())
        {
            liveCandidates = enrichCandidatesWithVisualSignatures(recordedVector, liveCandidates, context);
            // Sub-millisecond similarity healing on CPU
            final DomFeatureVector best = LocatorCascadeResolver.findBestMatch(recordedVector, liveCandidates, 0.70);
            if (best != null)
            {
                if (PlaybookStep.isAssertionToolName(toolName) && !candidateMatchesAssertionExpectation(best, toolName, args))
                {
                    LOGGER.info("🚫 Rejected locator healing for assertion tool '{}': candidate element did not match assertion criteria", toolName);
                    return null;
                }
                final String healedSelector = resolveSelectorForCandidate(best);
                final ObjectNode updatedArgs = args.deepCopy();
                if (healedSelector != null && !currentTarget.equals(healedSelector) && (!isCoordinateTarget || !isBareGenericTag(healedSelector)))
                {
                    LOGGER.info("🧬 Healed locator '{}' -> '{}' using DomFeatureVector similarity", currentTarget, healedSelector);
                    if (args.hasNonNull("selector") || isCoordinateTarget)
                    {
                        updatedArgs.put("selector", healedSelector);
                    }
                    if (args.hasNonNull("target") || isCoordinateTarget)
                    {
                        updatedArgs.put("target", healedSelector);
                    }
                    if (isCoordinateTarget)
                    {
                        updatedArgs.remove("x");
                        updatedArgs.remove("y");
                    }
                    return buildHealedToolCall(call, updatedArgs, best);
                }
                else if (isCoordinateTarget)
                {
                    final int newX = best.getX() + (best.getWidth() / 2);
                    final int newY = best.getY() + (best.getHeight() / 2);
                    final CoordinateTarget origCoord = ClickAction.parseCoordinateTarget(currentTarget);
                    final String origAnchor = (origCoord != null && origCoord.anchorSelector() != null && !origCoord.anchorSelector().isBlank())
                            ? origCoord.anchorSelector().trim()
                            : (args.hasNonNull("selector")
                                    && !args.path("selector").asText().isBlank()
                                    && !args.path("selector").asText().trim().startsWith("coord:")
                                    ? args.path("selector").asText().trim()
                                    : null);
                    if (origAnchor != null)
                    {
                        final int[] anchorTopLeft = resolveAnchorTopLeft(origAnchor, context);
                        final int relX = anchorTopLeft != null ? (newX - anchorTopLeft[0]) : newX;
                        final int relY = anchorTopLeft != null ? (newY - anchorTopLeft[1]) : newY;
                        final String newTarget = "coord:" + origAnchor + "@" + relX + "," + relY;
                        LOGGER.info("🧬 Relocated anchored coordinate target '{}' -> '{}' using DomFeatureVector similarity", currentTarget, newTarget);
                        updatedArgs.put("target", newTarget);
                        updatedArgs.put("selector", origAnchor);
                        updatedArgs.put("x", relX);
                        updatedArgs.put("y", relY);
                        return buildHealedToolCall(call, updatedArgs, best);
                    }
                    final String newTarget = "coord: " + newX + "," + newY;
                    LOGGER.info("🧬 Relocated coordinate target '{}' -> '{}' using DomFeatureVector similarity", currentTarget, newTarget);
                    updatedArgs.put("target", newTarget);
                    updatedArgs.put("x", newX);
                    updatedArgs.put("y", newY);
                    return buildHealedToolCall(call, updatedArgs, best);
                }
            }
        }

        return null;
    }

    private static ToolCall buildHealedToolCall(
        final ToolCall original,
        final ObjectNode updatedArgs,
        final DomFeatureVector healedCandidate
    )
    {
        if (healedCandidate != null)
        {
            updatedArgs.set("domFeatureVector", MAPPER.valueToTree(healedCandidate));
        }
        return new ToolCall(original.callId(), original.toolName(), updatedArgs);
    }

    private static int[] resolveAnchorTopLeft(final String anchorSelector, final ToolContext context)
    {
        if (context != null)
        {
            final Optional<int[]> boundsOpt = context.getVariable("anchorBounds", int[].class);
            if (boundsOpt.isPresent() && boundsOpt.get().length >= 2)
            {
                return boundsOpt.get();
            }
        }
        if (WebDriverRunner.hasWebDriverStarted() && anchorSelector != null && !anchorSelector.isBlank())
        {
            try
            {
                final SelenideElement anchorEl = SelenideElementFinder.findElement(anchorSelector);
                if (anchorEl != null && anchorEl.exists())
                {
                    SelenideElementFinder.scrollIntoViewIfNeeded(anchorEl);
                    final Object rectObj = Selenide.executeJavaScript(
                            "var r = arguments[0].getBoundingClientRect(); return [Math.round(r.left), Math.round(r.top)];",
                            anchorEl);
                    if (rectObj instanceof final List<?> list && list.size() >= 2)
                    {
                        return new int[] { ((Number) list.get(0)).intValue(), ((Number) list.get(1)).intValue() };
                    }
                }
            }
            catch (final Exception | AssertionError ignored)
            {
            }
        }
        return null;
    }

    private static List<DomFeatureVector> enrichCandidatesWithVisualSignatures(
            final DomFeatureVector recordedVector,
            final List<DomFeatureVector> candidates,
            final ToolContext context)
    {
        if (recordedVector == null || candidates == null || candidates.isEmpty())
        {
            return candidates;
        }
        final boolean needDHash = recordedVector.hasVisualHash();
        final boolean needTileSsim = recordedVector.getTileSsim() != null && !recordedVector.getTileSsim().isBlank();
        if (!needDHash && !needTileSsim)
        {
            return candidates;
        }
        String base64Screenshot = context != null
                ? context.getVariable("liveScreenshotBase64", String.class).orElse(null)
                : null;
        if ((base64Screenshot == null || base64Screenshot.isBlank()) && WebDriverRunner.hasWebDriverStarted())
        {
            final WebDriver driver = WebDriverRunner.getWebDriver();
            if (driver instanceof final TakesScreenshot ts)
            {
                try
                {
                    base64Screenshot = ts.getScreenshotAs(OutputType.BASE64);
                }
                catch (final Throwable ignored)
                {
                }
            }
        }
        if (base64Screenshot == null || base64Screenshot.isBlank())
        {
            return candidates;
        }
        final List<DomFeatureVector> enriched = new ArrayList<>(candidates.size());
        for (final DomFeatureVector c : candidates)
        {
            if (c == null || c.getWidth() <= 0 || c.getHeight() <= 0)
            {
                enriched.add(c);
                continue;
            }
            final boolean alreadyHasDHash = !needDHash || c.hasVisualHash();
            final boolean alreadyHasTile = !needTileSsim || (c.getTileSsim() != null && !c.getTileSsim().isBlank());
            if (alreadyHasDHash && alreadyHasTile)
            {
                enriched.add(c);
                continue;
            }
            final String vHash = alreadyHasDHash
                    ? c.getVisualHash()
                    : ScreenshotHasher.computeElementDHash(base64Screenshot, c.getX(), c.getY(), c.getWidth(), c.getHeight());
            final String tSsim = alreadyHasTile
                    ? c.getTileSsim()
                    : ScreenshotHasher.computeTileSsimMatrix(
                            base64Screenshot,
                            c.getX() + (c.getWidth() / 2),
                            c.getY() + (c.getHeight() / 2),
                            32);
            enriched.add(new DomFeatureVector(
                    c.getTag(),
                    c.getText(),
                    c.getClasses(),
                    c.getAttributes(),
                    c.getRole(),
                    c.getAccessibleName(),
                    c.getParentTag(),
                    c.getSiblingIndex(),
                    c.getX(),
                    c.getY(),
                    c.getWidth(),
                    c.getHeight(),
                    vHash != null ? vHash : "",
                    tSsim != null ? tSsim : ""));
        }
        return enriched;
    }

    /**
     * Element tags whose visual coordinates cannot rely purely on inner text for safe threshold relaxation.
     */
    private static final Set<String> WEAK_IDENTITY_GRAPHIC_TAGS = Set.of(
            "canvas", "svg", "img", "image", "video", "picture", "iframe", "map", "area",
            "object", "embed", "path", "circle", "rect", "g", "polygon", "polyline",
            "line", "ellipse", "use");

    /**
     * Outcome of evaluating a coordinate target's 64x64 luminance tile SSIM against its recorded baseline.
     *
     * @param matched whether the tile SSIM check passed (or was skipped when baseline/capture was unavailable)
     * @param score computed SSIM score, or {@code null} when tile evaluation was skipped
     * @param threshold effective minimum SSIM threshold applied
     * @param strongDomIdentityVerified whether strong, text-backed non-graphic DOM identity was verified at (x, y)
     */
    record CoordinateTileEvaluation(boolean matched, Double score, double threshold, boolean strongDomIdentityVerified)
    {
    }

    /**
     * Checks whether the live element resolved at a coordinate point provides strong, text-backed
     * DOM identity matching the recorded element vector, excluding graphic, media, and SVG/canvas tags.
     *
     * @param liveEl live element resolved at the target coordinates
     * @param recordedVector recorded element feature vector
     * @return {@code true} when DOM identity matches with non-blank text on a non-graphic element tag
     */
    public static boolean hasVerifiedStrongDomIdentity(
            final ReanchoringBridge.ReanchoredElement liveEl,
            final DomFeatureVector recordedVector)
    {
        if (liveEl == null || recordedVector == null || !matchesRecordedIdentity(liveEl, recordedVector))
        {
            return false;
        }
        if (recordedVector.getText() == null || recordedVector.getText().isBlank()
                || liveEl.text() == null || liveEl.text().isBlank())
        {
            return false;
        }
        final String recTag = recordedVector.getTag() != null ? recordedVector.getTag().trim().toLowerCase(Locale.ROOT) : "";
        final String liveTag = liveEl.tagName() != null ? liveEl.tagName().trim().toLowerCase(Locale.ROOT) : "";
        if (recTag.isEmpty() || liveTag.isEmpty()
                || WEAK_IDENTITY_GRAPHIC_TAGS.contains(recTag) || WEAK_IDENTITY_GRAPHIC_TAGS.contains(liveTag))
        {
            return false;
        }
        return true;
    }

    static CoordinateTileEvaluation evaluateCoordinateVisualTile(
            final WebDriver driver,
            final int x,
            final int y,
            final ReanchoringBridge.ReanchoredElement liveEl,
            final DomFeatureVector recordedVector,
            final ToolContext context)
    {
        final boolean strongIdentity = hasVerifiedStrongDomIdentity(liveEl, recordedVector);
        final double minScore = AiConfiguration.getInstance().getCoordinateSsimMinScore(strongIdentity);
        if (recordedVector == null)
        {
            return new CoordinateTileEvaluation(true, null, minScore, strongIdentity);
        }
        final String recordedTile = recordedVector.getTileSsim();
        if (recordedTile == null || recordedTile.isBlank())
        {
            return new CoordinateTileEvaluation(true, null, minScore, strongIdentity);
        }
        String base64Screenshot = context != null
                ? context.getVariable("liveScreenshotBase64", String.class).orElse(null)
                : null;
        if ((base64Screenshot == null || base64Screenshot.isBlank()) && driver instanceof final TakesScreenshot ts)
        {
            try
            {
                base64Screenshot = ts.getScreenshotAs(OutputType.BASE64);
            }
            catch (final Throwable ignored)
            {
            }
        }
        if (base64Screenshot == null || base64Screenshot.isBlank())
        {
            return new CoordinateTileEvaluation(true, null, minScore, strongIdentity);
        }
        final String liveTile = ScreenshotHasher.computeTileSsimMatrix(base64Screenshot, x, y, 32);
        if (liveTile == null || liveTile.isBlank())
        {
            return new CoordinateTileEvaluation(true, null, minScore, strongIdentity);
        }
        final double ssim = ScreenshotHasher.calculateSsim(recordedTile, liveTile);
        return new CoordinateTileEvaluation(ssim >= minScore, ssim, minScore, strongIdentity);
    }

    /**
     * Derives a selector for a healed candidate element, in decreasing order of stability.
     * <p>
     * The result is written back into the replayed tool call, so it has to match the candidate: every
     * attribute value is escaped, and no selector is invented from data the element does not carry.
     * In particular the computed accessible name is <em>not</em> turned into an {@code aria-label}
     * attribute selector (it usually comes from the element text or a label, so such a selector never
     * matches), and raw viewport coordinates are never produced because they are not an element identity.
     *
     * @param candidate the best matching live element
     * @return a CSS-style selector for the candidate, or {@code null} if none can be derived
     */
    static String resolveSelectorForCandidate(final DomFeatureVector candidate)
    {
        if (candidate.getAttributes().containsKey("id") && !candidate.getAttributes().get("id").isBlank())
        {
            final String idVal = candidate.getAttributes().get("id").trim();
            if (isStandardCssIdentifier(idVal))
            {
                return "#" + idVal;
            }
            final String tag = candidate.getTag() != null && !candidate.getTag().isBlank() ? candidate.getTag() : "";
            return tag + "[id=\"" + escapeAttributeValue(idVal) + "\"]";
        }
        for (final String testAttr : new String[] {"data-testid", "data-test-id", "data-test", "data-qa", "data-cy"})
        {
            if (candidate.getAttributes().containsKey(testAttr) && !candidate.getAttributes().get(testAttr).isBlank())
            {
                final String tag = candidate.getTag() != null ? candidate.getTag() : "";
                return tag + "[" + testAttr + "=\"" + escapeAttributeValue(candidate.getAttributes().get(testAttr)) + "\"]";
            }
        }
        if (candidate.getAttributes().containsKey("name") && !candidate.getAttributes().get("name").isBlank())
        {
            return candidate.getTag() + "[name=\"" + escapeAttributeValue(candidate.getAttributes().get("name")) + "\"]";
        }

        final List<String> validClasses = candidate.getClasses() != null
                ? candidate.getClasses().stream()
                        .filter(PlaybookToolReplayer::isStandardCssIdentifier)
                        .toList()
                : List.of();

        if (candidate.getText() != null && !candidate.getText().isBlank())
        {
            final String cleanText = escapeAttributeValue(candidate.getText().trim());
            final String base = !validClasses.isEmpty()
                    ? candidate.getTag() + "." + String.join(".", validClasses)
                    : candidate.getTag();
            return base + ":has-text(\"" + cleanText + "\")";
        }
        if (candidate.getAttributes().containsKey("aria-label") && !candidate.getAttributes().get("aria-label").isBlank())
        {
            return candidate.getTag() + "[aria-label=\"" + escapeAttributeValue(candidate.getAttributes().get("aria-label")) + "\"]";
        }
        if (!validClasses.isEmpty())
        {
            return candidate.getTag() + "." + String.join(".", validClasses);
        }
        return candidate.getTag().isBlank() ? null : candidate.getTag();
    }

    /**
     * Checks whether the given string is a standard, unescaped CSS identifier (letters, digits,
     * underscores, and hyphens, not starting with a digit or a hyphen followed by a digit).
     *
     * @param identifier candidate identifier string
     * @return {@code true} if safe to use directly without CSS escaping
     */
    private static boolean isBareGenericTag(final String selector)
    {
        if (selector == null)
        {
            return true;
        }
        final String s = selector.trim().toLowerCase();
        return "div".equals(s) || "span".equals(s) || "section".equals(s) || "p".equals(s)
                || "li".equals(s) || "ul".equals(s) || "ol".equals(s) || "body".equals(s);
    }

    private static boolean isStandardCssIdentifier(final String identifier)
    {
        return identifier != null && identifier.matches("^-?[a-zA-Z_][a-zA-Z0-9_-]*$");
    }

    /**
     * Escapes a value for use inside a double-quoted CSS attribute selector string.
     * Backslashes and double quotes are escaped; line breaks, which cannot appear unescaped in a CSS
     * string, are replaced by a space.
     *
     * @param value the raw attribute value
     * @return the value safe to embed between double quotes
     */
    private static String escapeAttributeValue(final String value)
    {
        return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\r", " ").replace("\n", " ");
    }

    private static ToolRegistry createDefaultRegistry()
    {
        final ToolRegistry registry = new ToolRegistry();
        BrowserToolProvider.registerBrowserTools(registry);
        return registry;
    }

    private static String formatElementIdentity(final ReanchoringBridge.ReanchoredElement liveEl)
    {
        if (liveEl == null)
        {
            return "none";
        }
        final String tag = liveEl.tagName() != null && !liveEl.tagName().isBlank() ? liveEl.tagName().trim() : "unknown";
        final String text = liveEl.text() != null ? liveEl.text().trim() : "";
        return text.isEmpty() ? tag : tag + " ['" + text + "']";
    }

    private static String formatElementIdentity(final DomFeatureVector recordedVector)
    {
        if (recordedVector == null)
        {
            return "none";
        }
        final String tag = recordedVector.getTag() != null && !recordedVector.getTag().isBlank()
                ? recordedVector.getTag().trim()
                : "unknown";
        final String text = recordedVector.getText() != null ? recordedVector.getText().trim() : "";
        return text.isEmpty() ? tag : tag + " ['" + text + "']";
    }

    static void verifyStrictReplayGuards(
            final ToolCall call,
            final PlaybookStep step,
            final int callIndex,
            final ToolContext context)
    {
        final String toolName = call.toolName() != null ? call.toolName().trim().toLowerCase(Locale.ROOT) : "";
        if (!"click".equals(toolName) && !"browser_click".equals(toolName))
        {
            return;
        }

        final JsonNode args = call.arguments();
        if (args == null)
        {
            return;
        }

        final String target = args.hasNonNull("target") ? args.path("target").asText().trim() : "";
        final boolean isCoord = target.startsWith("coord:")
                || (args.hasNonNull("x") && args.hasNonNull("y") && (!args.hasNonNull("selector") || args.path("selector").asText().isBlank()));
        if (!isCoord)
        {
            return;
        }

        final DomFeatureVector recordedVector = extractRecordedVector(args, step, callIndex);
        if (recordedVector != null && WebDriverRunner.hasWebDriverStarted())
        {
            final int[] resolvedCoords = resolveCoordinatePoint(args, target);
            final int x = resolvedCoords[0];
            final int y = resolvedCoords[1];
            final WebDriver driver = WebDriverRunner.getWebDriver();
            final ReanchoringBridge.ReanchoredElement liveEl = ReanchoringBridge.resolveElementAtPoint(driver, x, y);
            if (!matchesRecordedIdentity(liveEl, recordedVector))
            {
                final String actualIdentity = formatElementIdentity(liveEl);
                final String expectedIdentity = formatElementIdentity(recordedVector);
                throw new AssertionError("Coordinate click target drifted in REPLAY_STRICT at (" + x + ", " + y + "): expected "
                        + expectedIdentity + ", but found " + actualIdentity + " on the live page");
            }

            final CoordinateTileEvaluation tileEval = evaluateCoordinateVisualTile(driver, x, y, liveEl, recordedVector, context);
            if (!tileEval.matched())
            {
                final String liveIdentity = formatElementIdentity(liveEl);
                final String scoreStr = tileEval.score() != null
                        ? String.format(Locale.ROOT, "%.4f", tileEval.score())
                        : "N/A";
                final String thresholdStr = String.format(Locale.ROOT, "%.2f", tileEval.threshold());
                final String msg = "Coordinate visual tile SSIM mismatch in REPLAY_STRICT at (" + x + ", " + y + ") for "
                        + liveIdentity + " (score: " + scoreStr + " < " + thresholdStr
                        + ", strongDomIdentity=" + tileEval.strongDomIdentityVerified() + ")";
                LOGGER.warn("   ❌ {}", msg);
                throw new AssertionError(msg);
            }
        }
    }

    /**
     * Extracts the recorded {@link DomFeatureVector} from the matching step action or fallback tool arguments.
     *
     * @param args serialized tool call arguments
     * @param step parent playbook step
     * @param callIndex index of the tool call within the step
     * @return extracted recorded feature vector, or {@code null} if unavailable
     */
    public static DomFeatureVector extractRecordedVector(final JsonNode args, final PlaybookStep step, final int callIndex)
    {
        DomFeatureVector recordedVector = null;
        if (step != null && callIndex >= 0 && callIndex < step.getActions().size())
        {
            final Action matchingAction = step.getActions().get(callIndex);
            if (matchingAction != null)
            {
                recordedVector = matchingAction.getDomFeatureVector();
            }
        }
        if (recordedVector == null && args != null && args.has("domFeatureVector"))
        {
            try
            {
                recordedVector = MAPPER.treeToValue(args.path("domFeatureVector"), DomFeatureVector.class);
            }
            catch (final Exception ignored)
            {
            }
        }
        return recordedVector;
    }

    static int[] resolveCoordinatePoint(final JsonNode args, final String target)
    {
        final CoordinateTarget coordTarget = ClickAction.parseCoordinateTarget(target);
        if (coordTarget != null && coordTarget.anchorSelector() != null && !coordTarget.anchorSelector().isBlank())
        {
            try
            {
                final SelenideElement anchorEl = SelenideElementFinder.findElement(coordTarget.anchorSelector());
                if (anchorEl != null && anchorEl.exists())
                {
                    SelenideElementFinder.scrollIntoViewIfNeeded(anchorEl);
                    final Object rectObj = Selenide.executeJavaScript(
                        "var r = arguments[0].getBoundingClientRect(); return [Math.round(r.left), Math.round(r.top)];",
                        anchorEl);
                    if (rectObj instanceof List<?> list && list.size() >= 2)
                    {
                        final int cx = ((Number) list.get(0)).intValue() + coordTarget.x();
                        final int cy = ((Number) list.get(1)).intValue() + coordTarget.y();
                        return new int[]{cx, cy};
                    }
                }
            }
            catch (final Exception | AssertionError ignored)
            {
            }
            return new int[]{coordTarget.x(), coordTarget.y()};
        }
        final int x = extractCoordinate(args, "x", target, 0);
        final int y = extractCoordinate(args, "y", target, 1);
        return new int[]{x, y};
    }

    static int extractCoordinate(final JsonNode args, final String prop, final String target, final int index)
    {
        final CoordinateTarget coordTarget = ClickAction.parseCoordinateTarget(target);
        if (coordTarget != null)
        {
            return index == 0 ? coordTarget.x() : coordTarget.y();
        }
        if (args != null && args.hasNonNull(prop))
        {
            return args.path(prop).asInt();
        }
        if (target != null && target.startsWith("coord:"))
        {
            final String[] parts = target.substring(6).split(",");
            if (parts.length > index)
            {
                try
                {
                    return Integer.parseInt(parts[index].trim());
                }
                catch (final NumberFormatException ignored)
                {
                }
            }
        }
        return 0;
    }

    private static final List<String> IDENTITY_ATTRIBUTE_KEYS = List.of(
            "data-graphic-sig",
            "id",
            "name",
            "type",
            "role",
            "aria-label",
            "title",
            "data-action",
            "data-testid",
            "data-test-id",
            "data-test",
            "data-qa",
            "data-cy",
            "data-canvas-item",
            "href");

    static boolean matchesRecordedIdentity(final ReanchoringBridge.ReanchoredElement liveEl, final DomFeatureVector recordedVector)
    {
        if (liveEl == null || recordedVector == null)
        {
            return false;
        }
        final String liveTag = liveEl.tagName();
        final String recordedTag = recordedVector.getTag();
        if (liveTag == null || recordedTag == null || !liveTag.equalsIgnoreCase(recordedTag))
        {
            return false;
        }
        final String recordedText = recordedVector.getText();
        if (recordedText != null && !recordedText.isBlank())
        {
            final String liveText = liveEl.text();
            if (liveText == null || liveText.isBlank())
            {
                return false;
            }
            final String normRecorded = recordedText.trim().toLowerCase(Locale.ROOT);
            final String normLive = liveText.trim().toLowerCase(Locale.ROOT);
            return normLive.contains(normRecorded) || normRecorded.contains(normLive);
        }

        // Recorded element was textless (e.g. icon button, SVG action, or canvas item).
        // If the live element at (x, y) now has visible text, it is not the same textless element.
        if (liveEl.text() != null && !liveEl.text().isBlank())
        {
            return false;
        }

        final Map<String, Object> liveVecMap = liveEl.domFeatureVector();
        if (liveVecMap == null || liveVecMap.isEmpty())
        {
            return true;
        }

        final Map<String, String> recordedAttrs = recordedVector.getAttributes();
        @SuppressWarnings("unchecked")
        final Map<String, Object> liveAttrs = liveVecMap.get("attributes") instanceof Map<?, ?> m
                ? (Map<String, Object>) m
                : Map.of();

        boolean anyIdentityAttrMatched = false;
        if (recordedAttrs != null && !recordedAttrs.isEmpty())
        {
            for (final String key : IDENTITY_ATTRIBUTE_KEYS)
            {
                final String recVal = recordedAttrs.get(key);
                if (recVal != null && !recVal.isBlank())
                {
                    final Object liveValObj = liveAttrs.get(key);
                    final String liveVal = liveValObj != null ? String.valueOf(liveValObj).trim() : "";
                    if (!recVal.trim().equalsIgnoreCase(liveVal))
                    {
                        return false;
                    }
                    anyIdentityAttrMatched = true;
                }
            }
        }
        if (liveAttrs.containsKey("data-graphic-sig")
                && (recordedAttrs == null || !recordedAttrs.containsKey("data-graphic-sig")))
        {
            final String liveSig = String.valueOf(liveAttrs.get("data-graphic-sig")).trim();
            if (!liveSig.isEmpty() && recordedAttrs != null && !recordedAttrs.isEmpty())
            {
                return false;
            }
        }

        final String recordedAccName = recordedVector.getAccessibleName();
        if (recordedAccName != null && !recordedAccName.isBlank())
        {
            final Object liveAccObj = liveVecMap.get("accessibleName");
            if (liveAccObj != null)
            {
                final String liveAcc = String.valueOf(liveAccObj).trim().toLowerCase(Locale.ROOT);
                final String recAcc = recordedAccName.trim().toLowerCase(Locale.ROOT);
                if (liveAcc.isEmpty() || (!liveAcc.contains(recAcc) && !recAcc.contains(liveAcc)))
                {
                    return false;
                }
                anyIdentityAttrMatched = true;
            }
        }

        final String recordedParent = recordedVector.getParentTag();
        if (recordedParent != null && !recordedParent.isBlank() && liveVecMap.get("parentTag") instanceof final String liveParent && !liveParent.isBlank())
        {
            if (!recordedParent.trim().equalsIgnoreCase(liveParent.trim()))
            {
                return false;
            }
        }

        if (!anyIdentityAttrMatched && liveVecMap.get("siblingIndex") instanceof final Number liveSibling)
        {
            if (liveSibling.intValue() != recordedVector.getSiblingIndex())
            {
                return false;
            }
        }

        return true;
    }

    private static boolean candidateMatchesAssertionExpectation(
            final DomFeatureVector candidate,
            final String toolName,
            final JsonNode args)
    {
        if (candidate == null || toolName == null || args == null)
        {
            return false;
        }

        final String cleanTool = stripNamespacePrefix(toolName).toLowerCase(Locale.ROOT);

        if ("assert_text".equals(cleanTool) || "browser_assert_text".equals(cleanTool))
        {
            final String rawExpectedText = args.hasNonNull("expectedText")
                    ? args.path("expectedText").asText()
                    : args.path("text").asText("");
            final boolean exact = args.path("exact").asBoolean(false);
            final boolean regex = args.path("regex").asBoolean(false);
            final boolean negated = args.path("negated").asBoolean(false)
                    || args.path("not").asBoolean(false)
                    || args.path("invert").asBoolean(false);

            final List<String> textCandidates = new ArrayList<>();
            if (candidate.getText() != null && !candidate.getText().isBlank())
            {
                textCandidates.add(candidate.getText());
            }
            if (candidate.getAccessibleName() != null && !candidate.getAccessibleName().isBlank())
            {
                textCandidates.add(candidate.getAccessibleName());
            }
            final String valAttr = candidate.getAttributes().get("value");
            if (valAttr != null && !valAttr.isBlank())
            {
                textCandidates.add(valAttr);
            }
            final String placeholder = candidate.getAttributes().get("placeholder");
            if (placeholder != null && !placeholder.isBlank())
            {
                textCandidates.add(placeholder);
            }
            final String title = candidate.getAttributes().get("title");
            if (title != null && !title.isBlank())
            {
                textCandidates.add(title);
            }

            boolean matched = false;
            for (final String text : textCandidates)
            {
                if (BrowserToolProvider.matchesCandidate(text, rawExpectedText, regex, exact))
                {
                    matched = true;
                    break;
                }
            }

            return negated ? !matched : matched;
        }

        if ("assert_attribute".equals(cleanTool) || "browser_assert_attribute".equals(cleanTool))
        {
            final String attrName = args.hasNonNull("attribute")
                    ? args.path("attribute").asText()
                    : args.path("attributeName").asText("");
            if (attrName.isBlank())
            {
                return false;
            }

            final boolean hasExpectedVal = args.hasNonNull("expectedValue") || args.hasNonNull("value");
            final String expectedVal = args.hasNonNull("expectedValue")
                    ? args.path("expectedValue").asText()
                    : args.path("value").asText("");
            final boolean exact = args.path("exact").asBoolean(false);
            final boolean regex = args.path("regex").asBoolean(false);
            final boolean negated = args.path("negated").asBoolean(false)
                    || args.path("not").asBoolean(false);

            String actualVal = null;
            for (final Map.Entry<String, String> entry : candidate.getAttributes().entrySet())
            {
                if (entry.getKey().equalsIgnoreCase(attrName))
                {
                    actualVal = entry.getValue();
                    break;
                }
            }

            if (actualVal == null)
            {
                return negated;
            }

            if (!hasExpectedVal)
            {
                return !negated;
            }

            boolean matched = false;
            if (regex)
            {
                Pattern pattern;
                try
                {
                    pattern = Pattern.compile(expectedVal, Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
                }
                catch (final PatternSyntaxException e)
                {
                    pattern = Pattern.compile(Pattern.quote(expectedVal), Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
                }
                matched = pattern.matcher(actualVal).find();
            }
            else if (exact)
            {
                matched = actualVal.equalsIgnoreCase(expectedVal);
            }
            else
            {
                matched = actualVal.toLowerCase(Locale.ROOT).contains(expectedVal.toLowerCase(Locale.ROOT));
            }

            return negated ? !matched : matched;
        }

        if (isAssertElementStateTool(cleanTool))
        {
            final List<String> resolvedStates = resolveAssertElementStates(args);
            final Map<String, String> attrs = candidate.getAttributes() != null ? candidate.getAttributes() : Map.of();

            for (final String state : resolvedStates)
            {
                final boolean satisfies = switch (state)
                {
                    case "visible" -> candidate.getWidth() > 0 && candidate.getHeight() > 0;
                    case "hidden" -> candidate.getWidth() <= 0 || candidate.getHeight() <= 0;
                    case "disabled" -> attrs.containsKey("disabled")
                            || "true".equalsIgnoreCase(attrs.get("aria-disabled"));
                    case "enabled" -> !attrs.containsKey("disabled")
                            && !"true".equalsIgnoreCase(attrs.get("aria-disabled"));
                    case "checked" -> attrs.containsKey("checked")
                            || "true".equalsIgnoreCase(attrs.get("aria-checked"));
                    case "unchecked" -> !attrs.containsKey("checked")
                            && !"true".equalsIgnoreCase(attrs.get("aria-checked"));
                    case "readonly" -> attrs.containsKey("readonly")
                            || "true".equalsIgnoreCase(attrs.get("aria-readonly"));
                    case "not_readonly" -> !attrs.containsKey("readonly")
                            && !"true".equalsIgnoreCase(attrs.get("aria-readonly"));
                    case "editable" -> !attrs.containsKey("readonly")
                            && !attrs.containsKey("disabled");
                    case "not_editable" -> attrs.containsKey("readonly")
                            || attrs.containsKey("disabled");
                    case "exists" -> true;
                    case "absent" -> false;
                    default -> true;
                };

                if (!satisfies)
                {
                    return false;
                }
            }
            return true;
        }

        // For any other assertion tools, do not allow healing without exact validation
        return false;
    }

    /**
     * Resolves and normalizes target state tokens for {@code assert_element_state} arguments,
     * applying {@code negated}/{@code not} inversion to match {@link BrowserToolProvider}.
     *
     * @param args tool call arguments JSON node
     * @return immutable list of normalized, effective state names
     */
    static List<String> resolveAssertElementStates(final JsonNode args)
    {
        if (args == null)
        {
            return List.of();
        }

        final List<String> rawStates = new ArrayList<>();
        if (args.has("states") && args.path("states").isArray())
        {
            for (final JsonNode s : args.path("states"))
            {
                if (s.isTextual() && !s.asText().isBlank())
                {
                    rawStates.add(s.asText().trim());
                }
            }
        }
        if (rawStates.isEmpty())
        {
            final String rawState = args.hasNonNull("state")
                    ? args.path("state").asText()
                    : (args.hasNonNull("expectedState")
                            ? args.path("expectedState").asText()
                            : args.path("value").asText(""));
            for (final String part : rawState.split("[,&]|\\band\\b"))
            {
                final String trimmed = part.trim();
                if (!trimmed.isBlank())
                {
                    rawStates.add(trimmed);
                }
            }
        }

        if (rawStates.isEmpty())
        {
            return List.of();
        }

        final boolean negated = args.path("negated").asBoolean(false)
                || args.path("not").asBoolean(false);
        final List<String> resolvedStates = new ArrayList<>(rawStates.size());
        for (final String rawState : rawStates)
        {
            final String normalized = BrowserToolProvider.normalizeElementState(rawState);
            if (normalized.isBlank())
            {
                continue;
            }
            final String targetState = negated ? switch (normalized)
            {
                case "visible" -> "hidden";
                case "hidden" -> "visible";
                case "enabled" -> "disabled";
                case "disabled" -> "enabled";
                case "checked" -> "unchecked";
                case "unchecked" -> "checked";
                case "selected" -> "unselected";
                case "unselected" -> "selected";
                case "focused" -> "unfocused";
                case "unfocused" -> "focused";
                case "exists" -> "absent";
                case "absent" -> "exists";
                case "editable" -> "not_editable";
                case "not_editable" -> "editable";
                case "readonly" -> "not_readonly";
                case "not_readonly" -> "readonly";
                case "empty" -> "not_empty";
                case "not_empty" -> "empty";
                default -> normalized;
            } : normalized;
            resolvedStates.add(targetState);
        }
        return List.copyOf(resolvedStates);
    }

    private static boolean isAssertElementStateTool(final String cleanTool)
    {
        return "assert_element_state".equals(cleanTool) || "browser_assert_element_state".equals(cleanTool);
    }

    private static boolean shouldSkipProactiveHealingForElementState(final List<String> resolvedStates)
    {
        if (resolvedStates.isEmpty())
        {
            return false;
        }
        // Pure hidden/absent assertions are satisfied when the element is absent from DOM;
        // scanning and healing onto a similar sibling hidden element would mask regressions or misbind locators.
        return resolvedStates.contains("absent")
                || resolvedStates.stream().allMatch(s -> "hidden".equals(s) || "absent".equals(s));
    }

    private static boolean requiresVisibleTargetForElementState(final List<String> resolvedStates)
    {
        if (resolvedStates.isEmpty())
        {
            return true;
        }
        return resolvedStates.stream().anyMatch(s -> "visible".equals(s) || "editable".equals(s) || "focused".equals(s));
    }

    private static boolean isTargetDirectlyAvailable(final String target, final boolean requireVisible)
    {
        return requireVisible ? SelenideElementFinder.isDirectlyPresent(target) : SelenideElementFinder.isDirectlyAttached(target);
    }

    private static boolean isRecoverableElementFailure(final Throwable t)
    {
        if (t == null)
        {
            return false;
        }
        if (t instanceof ElementNotFound
                || t instanceof NoSuchElementException
                || t instanceof StaleElementReferenceException
                || t instanceof ElementNotInteractableException
                || t instanceof TimeoutException)
        {
            return true;
        }
        if (t.getCause() != null && isRecoverableElementFailure(t.getCause()))
        {
            return true;
        }
        final String msg = t.getMessage();
        if (msg != null)
        {
            final String lower = msg.toLowerCase(Locale.ROOT);
            return lower.contains("element not found")
                    || lower.contains("nosuchelement")
                    || lower.contains("not interactable")
                    || lower.contains("stale element")
                    || lower.contains("cannot locate");
        }
        return false;
    }

    private static String stripNamespacePrefix(final String toolName)
    {
        if (toolName == null)
        {
            return "";
        }
        final int colonIdx = toolName.indexOf(':');
        return colonIdx >= 0 ? toolName.substring(colonIdx + 1) : toolName;
    }
}
