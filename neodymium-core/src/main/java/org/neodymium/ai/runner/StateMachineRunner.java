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

import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.WebDriverRunner;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.client.LlmCapability;
import org.neodymium.ai.client.LlmProvider;
import org.neodymium.ai.client.LlmRegistry;
import org.neodymium.ai.client.LlmRequest;
import org.neodymium.ai.client.LlmResponse;
import org.neodymium.ai.client.MockLlmProvider;
import org.neodymium.ai.client.TokenUsage;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.event.ExecutionListener;
import org.neodymium.ai.event.InteractiveConsoleListener;
import org.neodymium.ai.event.diagnostic.DiagnosticErrorEvent;
import org.neodymium.ai.event.llm.LlmRequestSentEvent;
import org.neodymium.ai.event.llm.LlmResponseReceivedEvent;
import org.neodymium.ai.event.structural.SessionFinishedEvent;
import org.neodymium.ai.event.structural.StateCapturedEvent;
import org.neodymium.ai.event.structural.StepFinishedEvent;
import org.neodymium.ai.client.SutAttachment;
import org.neodymium.ai.executor.SutState;
import org.neodymium.ai.executor.TargetExecutor;
import org.neodymium.ai.model.ContextLevel;
import org.neodymium.ai.model.IncompatibleFrameworkException;
import org.neodymium.ai.model.Playbook;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.pipeline.ConclusiveFailureException;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.pipeline.ExpectedBugNotReproducedException;
import org.neodymium.ai.pipeline.PipelineException;
import org.neodymium.ai.pipeline.PipelineStep;
import org.neodymium.ai.pipeline.StepStats;
import org.neodymium.ai.pipeline.TokenBudgetExceededException;
import org.neodymium.ai.pipeline.steps.AgentToolLoopStep;
import org.neodymium.ai.pipeline.steps.ExecuteActionsStep;
import org.neodymium.ai.pipeline.structural.TryCatchStep;
import org.neodymium.ai.playbook.linter.PlaybookLinter;
import org.neodymium.ai.playbook.linter.PlaybookLinterException;
import org.neodymium.ai.playbook.linter.PlaybookLinterFinding;
import org.neodymium.ai.prompt.LlmSanitizerHelper;
import org.neodymium.ai.prompt.VerificationIssue;
import org.neodymium.ai.prompt.VisualRcaResult;
import org.neodymium.ai.playbook.linter.PostFlightPlaybookLinter;
import org.neodymium.ai.prompt.VisualRcaPrompt;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.util.DomFormValidationInspector;
import org.neodymium.util.Neodymium;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * State machine loop that pops and executes scheduled steps from the LIFO stack
 * in the active session context. Coordinates execution hooks and Exception handling.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public final class StateMachineRunner
{
    private static final Logger LOGGER = LoggerFactory.getLogger(StateMachineRunner.class);
    /**
     * The active playbook execution session.
     */
    private final AiSession session;

    /**
     * Constructs a StateMachineRunner.
     *
     * @param session the execution session
     */
    public StateMachineRunner(final AiSession session)
    {
        this.session = session;
    }

    /**
     * Wires the pre hooks, executes the scheduled steps on the context stack,
     * handles Try/Catch exceptions routing, and triggers post hooks.
     *
     * @throws PipelineException if a step fails and is not caught by any try-catch block
     */
    public void run() throws PipelineException
    {
        final long startTime = System.currentTimeMillis();
        this.session.runPreHooks();
        final ExecutionContext context = this.session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_SESSION, this.session);
        if (this.session.getTargetExecutor() != null)
        {
            context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, this.session.getTargetExecutor());
        }

        final ExecutionMode mode = (ExecutionMode) context.getTransientData().get(ExecutionContext.KEY_EXECUTION_MODE);
        final String datasetLabel = (String) context.getTransientData().get(ExecutionContext.KEY_ACTIVE_DATASET_LABEL);
        final String testName = Neodymium.getTestName();
        final String loadedPlaybook = (String) context.getTransientData().get("playbook.resolvedPath");

        LOGGER.debug("╔════════════════════════════════════════════════════════════════════════════════════");
        LOGGER.debug("║ 🚀 STARTING TEST CASE: {}", testName != null ? testName : "Unknown Test");
        LOGGER.debug("║ 📂 Active Dataset    : {}", datasetLabel != null ? datasetLabel : "default");
        LOGGER.debug("║ ⚙️ Execution Mode    : {}", mode != null ? mode : "LLM_ONLY");
        LOGGER.debug("║ 📜 Loaded Playbook   : {}", loadedPlaybook != null ? loadedPlaybook : "None");
        LOGGER.debug("╚════════════════════════════════════════════════════════════════════════════════════");

        if (LOGGER.isTraceEnabled())
        {
            final AiConfiguration config = AiConfiguration.getInstance();
            final LlmRegistry llmRegistry = this.session != null ? this.session.getLlmRegistry() : null;
            final boolean deferredBootstrap = llmRegistry != null && llmRegistry.hasPendingBootstrap();
            LOGGER.trace("   ┌─ [Configured LLM Capabilities & Providers] ──────────────────────────────");
            for (final LlmCapability cap : LlmCapability.values())
            {
                final String roleKey = cap.name().toLowerCase();
                String provName = "Unknown";
                if (deferredBootstrap)
                {
                    provName = config.getProvider(roleKey) + " (deferred)";
                }
                else
                {
                    try
                    {
                        final LlmProvider prov = llmRegistry != null ? llmRegistry.getProvider(cap) : null;
                        if (prov != null)
                        {
                            provName = prov.getClass().getSimpleName();
                        }
                    }
                    catch (final Exception ignored)
                    {
                        provName = config.getProvider(roleKey);
                    }
                }

                final String modelName = config.getModel(roleKey);
                final String apiKey = config.getApiKey(roleKey);
                final String keyHint = maskApiKeyHint(apiKey);

                LOGGER.trace("   │ {} Provider: {} Model: {} Key: {}",
                    String.format("%-16s", cap.name() + ":"),
                    String.format("%-22s", provName),
                    String.format("%-24s", modelName != null ? modelName : "default"),
                    keyHint);
            }
            LOGGER.trace("   └──────────────────────────────────────────────────────────────────────────");
        }

        boolean success = false;
        Throwable failureCause = null;

        final ExecutionContext previousContext = ExecutionContext.getActiveContext();
        try
        {
            ExecutionContext.setActiveContext(context);

            final String activeFramework = this.session != null && this.session.getTargetExecutor() != null
                ? this.session.getTargetExecutor().getFrameworkName().toUpperCase()
                : "SELENIUM_SELENIDE";

            @SuppressWarnings("unchecked")
            final List<PlaybookStep> sessionSteps = (List<PlaybookStep>) context.getTransientData().get("playbook.steps");
            if (sessionSteps != null)
            {
                for (final PlaybookStep step : sessionSteps)
                {
                    if (step.getTargetFramework() != null && !step.getTargetFramework().trim().isEmpty())
                    {
                        final String fw = step.getTargetFramework().trim().toUpperCase();
                        final boolean isCompatible;
                        if ("SELENIUM_SELENIDE".equals(activeFramework))
                        {
                            isCompatible = "SELENIUM_SELENIDE".equals(fw) || "SELENIUM".equals(fw) || "SELENIDE".equals(fw);
                        }
                        else
                        {
                            isCompatible = activeFramework.equals(fw);
                        }
                        if (!isCompatible)
                        {
                            throw new IncompatibleFrameworkException("Playbook step '" + step.getInstruction() + "' targets framework '" + step.getTargetFramework() + "' which is incompatible with runner engine '" + activeFramework + "'.");
                        }
                    }
                }

                // Upfront Playbook Pre-Flight Linting
                String scenarioDesc = (String) context.getTransientData().get(ExecutionContext.KEY_SCENARIO_DESCRIPTION);
                if (scenarioDesc == null || scenarioDesc.isBlank())
                {
                    final Playbook playbook = (Playbook) context.getTransientData().get(ExecutionContext.KEY_PLAYBOOK);
                    if (playbook != null && playbook.getDescription() != null && !playbook.getDescription().isBlank())
                    {
                        scenarioDesc = playbook.getDescription();
                    }
                }

                final PlaybookLinter linter = new PlaybookLinter(this.session);
                final List<PlaybookLinterFinding> findings = linter.lint(sessionSteps, scenarioDesc);

                boolean failOnFindings = AiConfiguration.getInstance().isLinterFailOnFindings();
                if (context.getTransientData().containsKey("neodymium.ai.linter.failOnFindings"))
                {
                    final Object val = context.getTransientData().get("neodymium.ai.linter.failOnFindings");
                    if (val instanceof Boolean b)
                    {
                        failOnFindings = b;
                    }
                    else if (val != null)
                    {
                        failOnFindings = Boolean.parseBoolean(String.valueOf(val).trim());
                    }
                }
                else if (this.session != null && this.session.data() != null)
                {
                    final Object val = this.session.data().get("neodymium.ai.linter.failOnFindings");
                    if (val != null)
                    {
                        failOnFindings = Boolean.parseBoolean(String.valueOf(val).trim());
                    }
                }

                if (failOnFindings && findings != null && !findings.isEmpty())
                {
                    LOGGER.error("❌ Upfront Playbook Pre-Flight Linter detected {} finding(s) and failOnFindings is enabled! Aborting execution before browser launch.",
                                 findings.size());
                    throw new PlaybookLinterException("Playbook pre-flight linting failed with " + findings.size() + " finding(s).", findings);
                }
            }

            if (this.session.getExecutionMode().isLinterOnly())
            {
                LOGGER.info("🔍 ExecutionMode.LINTER_ONLY active: Upfront pre-flight linting completed. Skipping step execution loop.");
                context.clearSteps();
                success = true;
            }
            else
            {
                mainLoop: while (context.hasSteps())
                {
                    final PipelineStep step = context.popStep();
                    try
                    {
                        step.execute(context);
                    }
                catch (final Throwable t)
                {
                    final Long origTimeout = (Long) context.getTransientData().remove("KEY_ORIG_SELENIDE_TIMEOUT");
                    if (origTimeout != null)
                    {
                        Configuration.timeout = origTimeout;
                    }

                    if (t instanceof VirtualMachineError || t instanceof LinkageError || t instanceof ExpectedBugNotReproducedException)
                    {
                        throw (Error) t;
                    }
                    if (t.getCause() instanceof ExpectedBugNotReproducedException expectedBugErr)
                    {
                        throw expectedBugErr;
                    }

                    if (t instanceof TokenBudgetExceededException tokenErr)
                    {
                        throw tokenErr;
                    }
                    if (t.getCause() instanceof TokenBudgetExceededException tokenCauseErr)
                    {
                        throw tokenCauseErr;
                    }

                    final PipelineException e;
                    if (t instanceof PipelineException pe)
                    {
                        e = pe;
                    }
                    else if (t.getCause() instanceof PipelineException pe)
                    {
                        e = pe;
                    }
                    else
                    {
                        e = new ConclusiveFailureException(t.getMessage() != null ? t.getMessage() : t.toString(), t);
                    }

                    // Check if an active TryCatch scope can handle this exception
                    final PipelineStep activeScope = context.peekTryCatch();
                    if (activeScope instanceof TryCatchStep tryCatch)
                    {
                        final PipelineStep handler = tryCatch.getHandlerFor(e);
                        if (handler != null)
                        {
                            // Pop TryCatch from the exception scope stack
                            context.popTryCatch();
                            // Discard try block pending steps up to boundary marker
                            context.discardStepsUpToTryCatch(tryCatch);
                            // Store the exception in the context for the handler (e.g. LLM Escalation prompt)
                            context.getTransientData().put(ExecutionContext.KEY_LAST_EXECUTION_ERROR, e);
                            // Schedule exception handler step
                            context.pushStep(handler);
                            continue;
                        }
                    }

                    // Check if the current PlaybookStep is marked with a bug
                    final PlaybookStep playbookStep = (PlaybookStep) context.getTransientData().get(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP);
                    if (playbookStep != null && playbookStep.isBug())
                    {
                        if (activeScope instanceof TryCatchStep tryCatch)
                        {
                            // Pop TryCatch from the exception scope stack
                            context.popTryCatch();
                            // Discard the remaining pending steps of this step block
                            context.discardStepsUpToTryCatch(tryCatch);
                        }

                        // Mark step status on playbook step as FAILED so recorded playbook preserves the failure
                        final String safeBugErrorMsg = maskSensitiveForDisplay(e.getMessage(), context);
                        playbookStep.setStatus(PlaybookStepStatus.FAILED);
                        playbookStep.setFailed(true);
                        playbookStep.setFailureReason(safeBugErrorMsg);

                        if (playbookStep.hasSubSteps())
                        {
                            for (final PlaybookStep child : playbookStep.getSubSteps())
                            {
                                if (child.isBug() || (child.getToolCalls() != null && child.getToolCalls().stream().anyMatch(tc -> tc.toolName() != null && tc.toolName().contains("assert"))))
                                {
                                    child.setStatus(PlaybookStepStatus.FAILED);
                                    child.setFailed(true);
                                    child.setFailureReason(safeBugErrorMsg);
                                }
                            }
                        }

                        context.getTransientData().remove(ExecutionContext.KEY_LAST_EXECUTION_ERROR);
                        context.getTransientData().remove(ExecutionContext.KEY_IS_HEALED_STEP);

                        final String bugComment = playbookStep.getBugDetails();
                        final String bugStr = bugComment != null ? " (" + bugComment + ")" : "";
                        final String resolvedBugInstruction = maskSensitiveForDisplay(
                            (context.getSessionData() != null && playbookStep.getInstruction() != null)
                                ? context.getSessionData().resolveAvailableNonSensitiveVariables(playbookStep.getInstruction())
                                : playbookStep.getInstruction(),
                            context);
                        LOGGER.info("   🐞 Expected bug hit{} on step: {}:{} ({}) - Error: {}",
                            bugStr,
                            playbookStep.getSourceFile(),
                            playbookStep.getLineNumber(),
                            resolvedBugInstruction,
                            safeBugErrorMsg);

                        if (playbookStep.isContinueOnError())
                        {
                            continue;
                        }
                        else
                        {
                            context.clearSteps();
                            continue;
                        }
                    }

                    // Check if the current PlaybookStep is optional
                    if (playbookStep != null && playbookStep.isOptional())
                    {
                        if (activeScope instanceof TryCatchStep tryCatch)
                        {
                            // Pop TryCatch from the exception scope stack
                            context.popTryCatch();
                            // Discard the remaining pending steps of this step block
                            context.discardStepsUpToTryCatch(tryCatch);
                        }

                        // Mark step status on playbook step as FAILED so recorded playbook preserves the failure
                        playbookStep.setStatus(PlaybookStepStatus.FAILED);
                        playbookStep.setFailed(true);
                        if (playbookStep.getFailureReason() == null)
                        {
                            Throwable root = e;
                            while (root.getCause() != null && root != root.getCause())
                            {
                                root = root.getCause();
                            }
                            playbookStep.setFailureReason(maskSensitiveForDisplay(
                                root.getMessage() != null ? root.getMessage() : root.toString(), context));
                        }

                        if (playbookStep.hasSubSteps())
                        {
                            for (final PlaybookStep sub : playbookStep.getSubSteps())
                            {
                                if (sub.getStatus() == null || sub.getStatus() == PlaybookStepStatus.PENDING || sub.getStatus() == PlaybookStepStatus.RUNNING)
                                {
                                    sub.setStatus(PlaybookStepStatus.FAILED);
                                    sub.setFailed(true);
                                    sub.setFailureReason(playbookStep.getFailureReason());
                                }
                            }
                        }

                        context.getTransientData().remove(ExecutionContext.KEY_LAST_EXECUTION_ERROR);
                        context.getTransientData().remove(ExecutionContext.KEY_IS_HEALED_STEP);

                        // Add failure to warnings/reporting list
                        @SuppressWarnings("unchecked")
                        final List<String> warnings = (List<String>) context.getTransientData()
                            .computeIfAbsent(ExecutionContext.KEY_VERIFICATION_WARNINGS, k -> new ArrayList<String>());

                        final String resolvedOptInstruction = maskSensitiveForDisplay(
                            (context.getSessionData() != null && playbookStep.getInstruction() != null)
                                ? context.getSessionData().resolveAvailableNonSensitiveVariables(playbookStep.getInstruction())
                                : playbookStep.getInstruction(),
                            context);
                        final String stepStr = String.format("%s:%d (%s)",
                            playbookStep.getSourceFile(),
                            playbookStep.getLineNumber(),
                            resolvedOptInstruction);

                        final String safeErrorMsg = maskSensitiveForDisplay(e.getMessage(), context);
                        warnings.add(String.format("Step: %s. Optional step execution failed: %s", stepStr, safeErrorMsg));
                        LOGGER.warn("   ⚠️ Optional step execution FAILED: {}", stepStr);
                        LOGGER.warn("   ⚠️ Reason: {}", safeErrorMsg);

                        continue;
                    }

                    if (playbookStep != null)
                    {
                        playbookStep.setStatus(PlaybookStepStatus.FAILED);
                        playbookStep.setFailed(true);
                        playbookStep.setFailureReason(maskSensitiveForDisplay(e.getMessage(), context));
                    }

                    InteractiveConsoleListener interactiveListener = null;
                    if (this.session != null && this.session.getEventBus() != null)
                    {
                        for (final ExecutionListener listener : this.session.getEventBus().getListeners())
                        {
                            if (listener instanceof InteractiveConsoleListener icl && icl.isInteractive())
                            {
                                interactiveListener = icl;
                                break;
                            }
                        }
                    }

                    if (interactiveListener != null)
                    {
                        while (true)
                        {
                            final String userAction = interactiveListener.pauseOnStepFailure(context, playbookStep, e);
                            if ("SUGGEST_FIX".equalsIgnoreCase(userAction))
                            {
                                continue;
                            }
                            else if ("RUN".equalsIgnoreCase(userAction) || "EXECUTE".equalsIgnoreCase(userAction)
                                || "EDIT".equalsIgnoreCase(userAction) || "UPDATE_STEP".equalsIgnoreCase(userAction) || "SAVE_STEP".equalsIgnoreCase(userAction))
                            {
                                if (playbookStep != null)
                                {
                                    playbookStep.setStatus(PlaybookStepStatus.PENDING);
                                    playbookStep.setFailed(false);
                                    playbookStep.setFailureReason(null);
                                    context.pushStep(ExecuteActionsStep.mapPlaybookStepToPipelineStep(playbookStep, this.session, context));
                                }
                                continue mainLoop;
                            }
                            else if ("HEAL".equalsIgnoreCase(userAction))
                            {
                                if (playbookStep != null)
                                {
                                    playbookStep.setStatus(PlaybookStepStatus.RUNNING);
                                    context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.VISUAL_RICH);
                                    context.pushStep(ExecuteActionsStep.mapPlaybookStepToPipelineStep(playbookStep, this.session, context));
                                }
                                continue mainLoop;
                            }
                            else if ("SKIP".equalsIgnoreCase(userAction))
                            {
                                if (playbookStep != null)
                                {
                                    playbookStep.setStatus(PlaybookStepStatus.SKIPPED);
                                    final String safeSkipInstruction = maskSensitiveForDisplay(playbookStep.getInstruction(), context);
                                    if (playbookStep.getParent() != null)
                                    {
                                        final String safeParentInstruction = maskSensitiveForDisplay(playbookStep.getParent().getInstruction(), context);
                                        LOGGER.warn("   ⏭️ Sub-step marked as SKIPPED per user interactive request: \"{}\" (Parent include: \"{}\", includeFile={}). Note: Sub-steps cannot be skipped individually without skipping the parent include block.",
                                            safeSkipInstruction, safeParentInstruction, playbookStep.getSourceFile());
                                    }
                                    else
                                    {
                                        LOGGER.info("   ⏭️ Step marked as SKIPPED per user interactive request: \"{}\"", safeSkipInstruction);
                                    }
                                }
                                continue mainLoop;
                            }
                            else if ("REWIND".equalsIgnoreCase(userAction) || "RESCHEDULE".equalsIgnoreCase(userAction))
                            {
                                continue mainLoop;
                            }
                            else if ("FINISH".equalsIgnoreCase(userAction) || "ACCEPT_FINISH".equalsIgnoreCase(userAction))
                            {
                                context.clearSteps();
                                success = false;
                                break;
                            }
                            else
                            {
                                break;
                            }
                        }
                    }

                    // Bubbling up out of loop
                    if (t.getCause() instanceof final PipelineException pe)
                    {
                        throw pe;
                    }
                    if (t instanceof RuntimeException)
                    {
                        throw (RuntimeException) t;
                    }
                    if (t instanceof Error)
                    {
                        throw (Error) t;
                    }
                    throw e;
                }
            }
            }
            success = true;
            if (!Boolean.TRUE.equals(context.getTransientData().get("playbook.deferSessionFinished")))
            {
                context.getTransientData().remove(ExecutionContext.KEY_LAST_EXECUTION_ERROR);
            }
        }
        catch (final PipelineException e)
        {
            failureCause = e;
            runVisualRca(context, e);
            throw e;
        }
        catch (final Throwable t)
        {
            failureCause = t;
            runVisualRca(context, t);
            throw t;
        }
        finally
        {
            final Long origTimeout = (Long) context.getTransientData().remove("KEY_ORIG_SELENIDE_TIMEOUT");
            if (origTimeout != null)
            {
                Configuration.timeout = origTimeout;
            }

            final long durationMs = System.currentTimeMillis() - startTime;
            if (!success && failureCause != null)
            {
                try
                {
                    final Object currentStepObj = context.getTransientData().get(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP);
                    if (currentStepObj instanceof PlaybookStep currentStep)
                    {
                        currentStep.setStatus(PlaybookStepStatus.FAILED);
                        currentStep.setFailed(true);
                        if (currentStep.getFailureReason() == null)
                        {
                            Throwable root = failureCause;
                            while (root.getCause() != null && root != root.getCause())
                            {
                                root = root.getCause();
                            }
                            currentStep.setFailureReason(maskSensitiveForDisplay(
                                root.getMessage() != null ? root.getMessage() : root.toString(), context));
                        }
                        if (currentStep.hasSubSteps())
                        {
                            AgentToolLoopStep.partitionToolCallsAndActions(
                                currentStep.getSubSteps(), currentStep.getToolCalls(), currentStep.getActions());

                            int failedIndex = -1;
                            for (int i = 0; i < currentStep.getSubSteps().size(); i++)
                            {
                                final PlaybookStep sub = currentStep.getSubSteps().get(i);
                                if (sub.getActions() == null || sub.getActions().isEmpty())
                                {
                                    failedIndex = i;
                                    break;
                                }
                            }

                            if (failedIndex < 0)
                            {
                                failedIndex = currentStep.getSubSteps().size() - 1;
                            }

                            for (int i = 0; i < currentStep.getSubSteps().size(); i++)
                            {
                                final PlaybookStep sub = currentStep.getSubSteps().get(i);
                                if (i < failedIndex)
                                {
                                    sub.setStatus(PlaybookStepStatus.SUCCESS);
                                    sub.setFailed(false);
                                    sub.setFailureReason(null);
                                }
                                else if (i == failedIndex)
                                {
                                    sub.setStatus(PlaybookStepStatus.FAILED);
                                    sub.setFailed(true);
                                    sub.setFailureReason(currentStep.getFailureReason());
                                }
                                else
                                {
                                    sub.setStatus(PlaybookStepStatus.NOT_RUN);
                                    sub.setFailed(false);
                                    sub.setFailureReason(null);
                                    sub.setNotRunReason("Not executed because sub-step #" + (failedIndex + 1) + " failed.");
                                }
                            }
                        }
                        if (currentStep.getParent() != null)
                        {
                            currentStep.getParent().setStatus(PlaybookStepStatus.FAILED);
                            currentStep.getParent().setFailed(true);
                            currentStep.getParent().setFailureReason(currentStep.getFailureReason());
                        }
                        final TargetExecutor executor = (TargetExecutor) context.getTransientData().get(ExecutionContext.KEY_TARGET_EXECUTOR);
                        if (executor != null && this.session != null && this.session.getEventBus() != null)
                        {
                            try
                            {
                                final SutState failureState = executor.captureState(ContextLevel.VISUAL);
                                if (failureState != null)
                                {
                                    this.session.getEventBus().dispatch(new StateCapturedEvent(failureState));
                                }
                            }
                            catch (final Exception ignored)
                            {
                            }
                        }
                        if (this.session != null && this.session.getEventBus() != null)
                        {
                            this.session.getEventBus().dispatch(new StepFinishedEvent(currentStep, PlaybookStepStatus.FAILED));
                        }
                    }
                    markRemainingStepsAsSkipped(context, currentStepObj);
                }
                finally
                {
                    context.clearSteps();
                    clearStepScratchTransientData(context);
                }
            }

            // Empirical Post-Flight Playbook Linting
            try
            {
                @SuppressWarnings("unchecked")
                final List<PlaybookStep> sessionSteps = (List<PlaybookStep>) context.getTransientData().get("playbook.steps");
                if (sessionSteps != null && !sessionSteps.isEmpty())
                {
                    final PostFlightPlaybookLinter postLinter = new PostFlightPlaybookLinter(this.session);
                    postLinter.lint(sessionSteps, context);
                }
            }
            catch (final Throwable t)
            {
                LOGGER.warn("⚠️ Post-flight empirical linter encountered an unexpected error: {}", t.getMessage(), t);
            }

            final boolean isManagedLifecycle = Boolean.TRUE.equals(context.getTransientData().get(ExecutionContext.KEY_MANAGED_LIFECYCLE));
            final boolean isDeferred = Boolean.TRUE.equals(context.getTransientData().get("playbook.deferSessionFinished"));
            if (isManagedLifecycle || isDeferred)
            {
                LOGGER.debug("Playbook intermediate block finished; SessionFinishedEvent deferred until remaining blocks execute.");
                ExecutionContext.setActiveContext(previousContext);
            }
            else
            {
                final List<String> warningsList = collectSessionWarnings(context);

                try
                {
                    context.getTransientData().put(ExecutionContext.KEY_SESSION_FINISHED_HANDLED, true);
                    this.session.getEventBus().dispatch(new SessionFinishedEvent(durationMs, success, warningsList));
                    logFinalStatsSummary(context, durationMs, success, failureCause);
                    this.session.runPostHooks(success);
                }
                finally
                {
                    ExecutionContext.setActiveContext(previousContext);
                }
            }
        }
    }

    /**
     * Collects and deduplicates execution warnings and formatted semantic verification warnings
     * from the given execution context in deterministic insertion order.
     *
     * @param context the execution context, or {@code null}
     * @return merged list of human-readable warning strings
     */
    public static List<String> collectSessionWarnings(final ExecutionContext context)
    {
        if (context == null || context.getTransientData() == null)
        {
            return Collections.emptyList();
        }

        final Set<String> merged = new LinkedHashSet<>();

        final Object execWarningsObj = context.getTransientData().get(ExecutionContext.KEY_EXECUTION_WARNINGS);
        if (execWarningsObj instanceof List<?> execWarnings)
        {
            for (final Object entry : execWarnings)
            {
                if (entry != null)
                {
                    final String text = entry.toString();
                    if (text != null && !text.isBlank())
                    {
                        merged.add(text.trim());
                    }
                }
            }
        }

        final Object verifWarningsObj = context.getTransientData().get(ExecutionContext.KEY_VERIFICATION_WARNINGS);
        if (verifWarningsObj instanceof List<?> verifWarnings)
        {
            for (final Object warnObj : verifWarnings)
            {
                final String formatted = formatVerificationWarning(warnObj);
                if (formatted != null && !formatted.isBlank())
                {
                    merged.add(formatted);
                }
            }
        }

        return new ArrayList<>(merged);
    }

    /**
     * Formats a verification warning entry (such as a {@link VerificationIssue} or string message)
     * into a concise single-line human-readable warning string.
     *
     * @param warnObj the raw warning entry from {@link ExecutionContext#KEY_VERIFICATION_WARNINGS}
     * @return formatted warning message, or {@code null} if empty
     */
    public static String formatVerificationWarning(final Object warnObj)
    {
        if (warnObj == null)
        {
            return null;
        }
        if (warnObj instanceof VerificationIssue issue)
        {
            final StringBuilder sb = new StringBuilder("[Semantic Verification]");
            if (issue.stepLocation() != null && !issue.stepLocation().isBlank())
            {
                sb.append(" Step ").append(issue.stepLocation().trim());
            }
            if (issue.instruction() != null && !issue.instruction().isBlank())
            {
                sb.append(" (\"").append(issue.instruction().trim()).append("\")");
            }
            final String detail = (issue.summary() != null && !issue.summary().isBlank())
                ? issue.summary()
                : issue.rawMessage();
            if (detail != null && !detail.isBlank())
            {
                sb.append(": ").append(detail.trim());
            }

            final List<String> scoreParts = new ArrayList<>();
            if (issue.intentScore() != null && !issue.intentScore().isBlank())
            {
                scoreParts.add("Intent: " + issue.intentScore().trim());
            }
            if (issue.visualScore() != null && !issue.visualScore().isBlank())
            {
                scoreParts.add("Visual: " + issue.visualScore().trim());
            }
            if (issue.errorScore() != null && !issue.errorScore().isBlank())
            {
                scoreParts.add("Error Check: " + issue.errorScore().trim());
            }
            if (!scoreParts.isEmpty())
            {
                sb.append(" [").append(String.join(", ", scoreParts)).append("]");
            }
            return sb.toString().trim();
        }

        final String text = warnObj.toString();
        return (text != null && !text.isBlank()) ? text.trim() : null;
    }

    /**
     * Logs both the cumulative AI execution statistics and the step-by-step trace statistics.
     */
    public static void logFinalStatsSummary(final ExecutionContext context, final long durationMs, final boolean success, final Throwable failureCause)
    {
        @SuppressWarnings("unchecked")
        final List<StepStats> stepStatsList = 
            (List<StepStats>) context.getTransientData().get("execution.stepStatsList");
        
        if (stepStatsList != null && !stepStatsList.isEmpty())
        {
            if (!success && failureCause != null)
            {
                final StepStats lastStats = stepStatsList.get(stepStatsList.size() - 1);
                if (lastStats.getDurationMs() == 0)
                {
                    lastStats.setDurationMs(System.currentTimeMillis() - lastStats.getStartTime());
                    Throwable root = failureCause;
                    while (root.getCause() != null && root != root.getCause())
                    {
                        root = root.getCause();
                    }
                    lastStats.setFailureReason(maskSensitiveForDisplay(
                        root.getMessage() != null ? root.getMessage() : root.toString(), context));
                    
                    @SuppressWarnings("unchecked")
                    final List<Action> stepActions = 
                        (List<Action>) context.getTransientData().get(ExecutionContext.KEY_CURRENT_STEP_ACTIONS);
                    if (stepActions != null)
                    {
                        lastStats.getActions().addAll(stepActions);
                    }
                }
            }

            if (!success && failureCause != null)
            {
                Throwable root = failureCause;
                while (root.getCause() != null && root != root.getCause())
                {
                    root = root.getCause();
                }
                LOGGER.error("   ❌ Step Execution Failed: {}",
                    maskSensitiveForDisplay(root.getMessage() != null ? root.getMessage() : root.toString(), context));
            }

            LOGGER.debug("======== 📊 AI Step Execution Statistics ========");
            for (final StepStats stats : stepStatsList)
            {
                calculateDuration(stats);
            }
            for (int i = 0; i < stepStatsList.size(); i++)
            {
                final StepStats stats = stepStatsList.get(i);
                if (stats.isExecuted())
                {
                    logStats(stats, "  ", String.valueOf(i + 1));
                }
            }
            LOGGER.debug("=================================================");
        }

        final Integer replays = (Integer) context.getTransientData().getOrDefault(ExecutionContext.KEY_TOTAL_REPLAYS, 0);

        final Integer stdCallsObj = (Integer) context.getTransientData().get(ExecutionContext.KEY_STANDARD_CALL_COUNT);
        final Integer judgeCallsObj = (Integer) context.getTransientData().get(ExecutionContext.KEY_JUDGE_CALL_COUNT);
        final Integer verifCallsObj = (Integer) context.getTransientData().get(ExecutionContext.KEY_VERIFICATION_CALL_COUNT);
        final Integer rcaCallsObj = (Integer) context.getTransientData().get(ExecutionContext.KEY_RCA_CALL_COUNT);

        final TokenUsage standardUsage = (TokenUsage) context.getTransientData().get(ExecutionContext.KEY_STANDARD_TOKEN_USAGE);
        final TokenUsage judgeUsage = (TokenUsage) context.getTransientData().get(ExecutionContext.KEY_JUDGE_TOKEN_USAGE);
        final TokenUsage verificationUsage = (TokenUsage) context.getTransientData().get(ExecutionContext.KEY_VERIFICATION_TOKEN_USAGE);
        final TokenUsage rcaUsage = (TokenUsage) context.getTransientData().get(ExecutionContext.KEY_RCA_TOKEN_USAGE);

        final int standardCalls = stdCallsObj != null ? stdCallsObj : (standardUsage != null ? 1 : 0);
        final int judgeCalls = judgeCallsObj != null ? judgeCallsObj : (judgeUsage != null ? 1 : 0);
        final int verificationCalls = verifCallsObj != null ? verifCallsObj : (verificationUsage != null ? 1 : 0);
        final int rcaCalls = rcaCallsObj != null ? rcaCallsObj : (rcaUsage != null ? 1 : 0);

        final long standardIn = standardUsage != null ? standardUsage.inputTokenCount() : 0;
        final long standardOut = standardUsage != null ? standardUsage.outputTokenCount() : 0;
        final long standardCached = standardUsage != null ? standardUsage.cachedTokenCount() : 0;
        final long standardTotal = standardIn + standardOut;

        final long judgeIn = judgeUsage != null ? judgeUsage.inputTokenCount() : 0;
        final long judgeOut = judgeUsage != null ? judgeUsage.outputTokenCount() : 0;
        final long judgeCached = judgeUsage != null ? judgeUsage.cachedTokenCount() : 0;
        final long judgeTotal = judgeIn + judgeOut;

        final long verificationIn = verificationUsage != null ? verificationUsage.inputTokenCount() : 0;
        final long verificationOut = verificationUsage != null ? verificationUsage.outputTokenCount() : 0;
        final long verificationCached = verificationUsage != null ? verificationUsage.cachedTokenCount() : 0;
        final long verificationTotal = verificationIn + verificationOut;

        final long rcaIn = rcaUsage != null ? rcaUsage.inputTokenCount() : 0;
        final long rcaOut = rcaUsage != null ? rcaUsage.outputTokenCount() : 0;
        final long rcaCached = rcaUsage != null ? rcaUsage.cachedTokenCount() : 0;
        final long rcaTotal = rcaIn + rcaOut;

        final int totalCalls = standardCalls + judgeCalls + verificationCalls + rcaCalls;
        final long totalIn = standardIn + judgeIn + verificationIn + rcaIn;
        final long totalOut = standardOut + judgeOut + verificationOut + rcaOut;
        final long totalCached = standardCached + judgeCached + verificationCached + rcaCached;
        final long totalTokens = totalIn + totalOut;

        LOGGER.debug("╔════════════════════════════════════════════════════════════════════════════════════");
        LOGGER.debug("║ 🏁 TEST CASE COMPLETED: {}", success ? "SUCCESS" : "FAILED");
        if (!success && failureCause != null)
        {
            Throwable root = failureCause;
            while (root.getCause() != null && root != root.getCause())
            {
                root = root.getCause();
            }
            LOGGER.debug("║ ❌ Failure Reason:      {}",
                maskSensitiveForDisplay(root.getMessage() != null ? root.getMessage() : root.toString(), context));
        }
        LOGGER.debug("║ ⏱️ Duration:            {} ms", String.format("%,d", durationMs));
        LOGGER.debug("║ 🎟️ Replays:             {}", replays);
        final Integer internalCacheHits = (Integer) context.getTransientData().getOrDefault(ExecutionContext.KEY_INTERNAL_CACHE_HITS, 0);
        if (internalCacheHits > 0)
        {
            LOGGER.debug("║ ⚡ Internal Cache Hits: {} hits", internalCacheHits);
        }
        LOGGER.debug("║ 🤖 LLM Calls & Tokens:  {} calls | {} tokens (In: {}, Out: {}, Cached: {})",
                String.format("%,d", totalCalls),
                String.format("%,d", totalTokens),
                String.format("%,d", totalIn),
                String.format("%,d", totalOut),
                String.format("%,d", totalCached));
        LOGGER.debug("║   ├─ Action:            {} calls | {} tokens (In: {}, Out: {}, Cached: {})",
                String.format("%,d", standardCalls), String.format("%,d", standardTotal), String.format("%,d", standardIn), String.format("%,d", standardOut), String.format("%,d", standardCached));
        LOGGER.debug("║   ├─ Judge:             {} calls | {} tokens (In: {}, Out: {}, Cached: {})",
                String.format("%,d", judgeCalls), String.format("%,d", judgeTotal), String.format("%,d", judgeIn), String.format("%,d", judgeOut), String.format("%,d", judgeCached));
        LOGGER.debug("║   ├─ Verification:      {} calls | {} tokens (In: {}, Out: {}, Cached: {})",
                String.format("%,d", verificationCalls), String.format("%,d", verificationTotal), String.format("%,d", verificationIn), String.format("%,d", verificationOut), String.format("%,d", verificationCached));
        LOGGER.debug("║   └─ Visual RCA:        {} calls | {} tokens (In: {}, Out: {}, Cached: {})",
                String.format("%,d", rcaCalls), String.format("%,d", rcaTotal), String.format("%,d", rcaIn), String.format("%,d", rcaOut), String.format("%,d", rcaCached));
        LOGGER.debug("╚════════════════════════════════════════════════════════════════════════════════════");
        @SuppressWarnings("unchecked")
        final List<Object> warnings = (List<Object>) context.getTransientData().get(ExecutionContext.KEY_VERIFICATION_WARNINGS);
        if (warnings != null && !warnings.isEmpty())
        {
            LOGGER.warn("════════════════════════════════════════════════════════════════════════════════");
            LOGGER.warn("⚠️ Semantic Verification Warnings/Failures ({} issue(s) detected):", warnings.size());
            LOGGER.warn("════════════════════════════════════════════════════════════════════════════════");

            for (int i = 0; i < warnings.size(); i++)
            {
                final Object warnObj = warnings.get(i);
                final int issueNum = i + 1;

                if (warnObj instanceof VerificationIssue issue)
                {
                    LOGGER.warn("  📌 [Issue {}/{}] Step {}", issueNum, warnings.size(), issue.stepLocation());
                    if (issue.instruction() != null && !issue.instruction().isBlank())
                    {
                        LOGGER.warn("     Instruction: \"{}\"", issue.instruction());
                    }
                    if (issue.summary() != null && !issue.summary().isBlank())
                    {
                        LOGGER.warn("     Summary:     {}", issue.summary());
                    }
                    if (issue.intentAnalysis() != null && !issue.intentAnalysis().isBlank())
                    {
                        LOGGER.warn("     • Intent Match:   [{}] {}", issue.intentScore(), issue.intentAnalysis());
                    }
                    if (issue.visualAnalysis() != null && !issue.visualAnalysis().isBlank())
                    {
                        LOGGER.warn("     • Visual Delta:   [{}] {}", issue.visualScore(), issue.visualAnalysis());
                    }
                    if (issue.errorAnalysis() != null && !issue.errorAnalysis().isBlank())
                    {
                        LOGGER.warn("     • Error Check:    [{}] {}", issue.errorScore(), issue.errorAnalysis());
                    }
                }
                else if (warnObj != null)
                {
                    final String warnStr = warnObj.toString();
                    if (warnStr.contains(" | "))
                    {
                        final String[] parts = warnStr.split(" \\| ");
                        LOGGER.warn("  📌 [Issue {}/{}] {}", issueNum, warnings.size(), parts[0]);
                        for (int p = 1; p < parts.length; p++)
                        {
                            LOGGER.warn("     • {}", parts[p]);
                        }
                    }
                    else
                    {
                        LOGGER.warn("  📌 [Issue {}/{}] {}", issueNum, warnings.size(), warnStr);
                    }
                }

                if (i < warnings.size() - 1)
                {
                    LOGGER.warn("");
                }
            }
            LOGGER.warn("════════════════════════════════════════════════════════════════════════════════");
        }
    }

    /**
     * Resolves the effective {@link ExecutionMode} from the active {@link ExecutionContext} or session.
     *
     * @param context the execution context
     * @return the resolved execution mode, or {@code null} if unavailable
     */
    private ExecutionMode resolveExecutionMode(final ExecutionContext context)
    {
        if (context != null)
        {
            final Object modeObj = context.getTransientData().get(ExecutionContext.KEY_EXECUTION_MODE);
            if (modeObj instanceof ExecutionMode em)
            {
                return em;
            }
        }
        return this.session != null ? this.session.getExecutionMode() : null;
    }

    /**
     * Captures SUT state and schedules Vision-based LLM query to analyze and document visual root causes.
     */
    private void runVisualRca(final ExecutionContext context, final Throwable exception)
    {
        if (exception instanceof PlaybookLinterException)
        {
            return;
        }

        final ExecutionContext previousContext = ExecutionContext.getActiveContext();
        try
        {
            ExecutionContext.setActiveContext(context);
            final ExecutionMode activeMode = resolveExecutionMode(context);
            if (!AiConfiguration.getInstance().isVisualRcaEnabled(activeMode))
            {
                if (activeMode == ExecutionMode.REPLAY_STRICT)
                {
                    LOGGER.debug("Visual RCA is disabled by default in REPLAY_STRICT mode (set neodymium.ai.visualRca.enabled=true to opt in). Skipping Visual RCA analysis.");
                }
                else
                {
                    LOGGER.debug("Visual RCA is disabled via configuration (neodymium.ai.visualRca.enabled=false). Skipping Visual RCA analysis.");
                }
                return;
            }

            final TargetExecutor executor = (TargetExecutor) context.getTransientData().get(ExecutionContext.KEY_TARGET_EXECUTOR);
            if (executor == null)
            {
                return;
            }

            final SutState state = executor.captureState(ContextLevel.VISUAL_RICH);
            if (state == null)
            {
                return;
            }

            final String failedInstruction = maskSensitiveForDisplay(
                (String) context.getTransientData().get(ExecutionContext.KEY_CURRENT_INSTRUCTION), context);
            final String errorMessage = maskSensitiveForDisplay(
                exception != null ? exception.getMessage() : "Unknown execution error", context);

            String pageUrl = null;
            String pageTitle = null;
            String activeFormValidationState = null;
            if (WebDriverRunner.hasWebDriverStarted())
            {
                try
                {
                    pageUrl = WebDriverRunner.url();
                    pageTitle = Selenide.title();
                }
                catch (final Exception e)
                {
                    LOGGER.debug("Could not extract page URL/title for Visual RCA in StateMachineRunner: {}", e.getMessage());
                }
                activeFormValidationState = maskSensitiveForDisplay(
                    DomFormValidationInspector.collectActiveFormValidationState(), context);
            }

            final VisualRcaPrompt rcaPrompt = new VisualRcaPrompt(
                failedInstruction,
                errorMessage,
                pageUrl,
                pageTitle,
                null,
                activeFormValidationState
            );
            final String system = rcaPrompt.compileSystemMessage(context);
            final String user = rcaPrompt.compileUserMessage(context);

            LOGGER.debug("Compiling prompt: VisualRcaPrompt");
            if (LOGGER.isTraceEnabled())
            {
                LOGGER.trace("System Prompt:\n{}", system);
                LOGGER.trace("User Prompt:\n{}", maskSensitiveForDisplay(user, context));
            }

            final List<SutAttachment> imageAttachments = new ArrayList<>();
            if (state.getAttachments() != null)
            {
                for (final SutAttachment attachment : state.getAttachments())
                {
                    if (attachment.mediaType() != null && attachment.mediaType().startsWith("image/"))
                    {
                        imageAttachments.add(attachment);
                    }
                }
            }

            final LlmCapability requiredCap = imageAttachments.isEmpty() ? LlmCapability.TEXT_ONLY : LlmCapability.VISION;
            final LlmProvider provider = this.session.getLlmRegistry().getProvider(requiredCap);
            if (provider == null)
            {
                return;
            }
            if (provider instanceof MockLlmProvider mlp && !mlp.hasQueuedResponses())
            {
                return;
            }

            final LlmRequest request = new LlmRequest(
                system,
                user,
                imageAttachments,
                rcaPrompt.getResponseSchema(),
                0.0,
                60
            );

            LOGGER.debug("Calling LLM provider '{}' via capability: {} (Visual RCA)", provider.getClass().getSimpleName(), requiredCap);
            this.session.getEventBus().dispatch(new LlmRequestSentEvent(request, "VISUAL_RCA"));
            final long startTime = System.currentTimeMillis();
            final LlmResponse response = provider.chat(request);
            final long durationMs = System.currentTimeMillis() - startTime;
            this.session.getEventBus().dispatch(new LlmResponseReceivedEvent(request, response, durationMs, "VISUAL_RCA"));

            LOGGER.debug("LLM response received. Length: {} chars (duration: {} ms)", response.content() != null ? response.content().length() : 0, durationMs);
            if (LOGGER.isDebugEnabled() && response.content() != null)
            {
                LOGGER.debug("   🔍 [Visual RCA Response]:\n{}", response.content());
            }
            if (LOGGER.isTraceEnabled())
            {
                LOGGER.trace("Raw response content:\n{}", response.content());
            }

            final Integer calls = (Integer) context.getTransientData().getOrDefault(ExecutionContext.KEY_TOTAL_LLM_CALLS, 0);
            context.getTransientData().put(ExecutionContext.KEY_TOTAL_LLM_CALLS, calls + 1);
            final Integer rcaCalls = (Integer) context.getTransientData().getOrDefault(ExecutionContext.KEY_RCA_CALL_COUNT, 0);
            context.getTransientData().put(ExecutionContext.KEY_RCA_CALL_COUNT, rcaCalls + 1);

            final TokenUsage newUsage = response.tokenUsage();
            if (newUsage != null)
            {
                LOGGER.debug("   📊 Visual RCA Tokens: {} in ({} cached) → {} out (total: {})",
                    newUsage.inputTokenCount(), newUsage.cachedTokenCount(), newUsage.outputTokenCount(), newUsage.totalTokenCount());

                final TokenUsage existing = (TokenUsage) context.getTransientData().get(ExecutionContext.KEY_RCA_TOKEN_USAGE);
                if (existing == null)
                {
                    context.getTransientData().put(ExecutionContext.KEY_RCA_TOKEN_USAGE, newUsage);
                }
                else
                {
                    context.getTransientData().put(ExecutionContext.KEY_RCA_TOKEN_USAGE, new TokenUsage(
                        existing.inputTokenCount() + newUsage.inputTokenCount(),
                        existing.outputTokenCount() + newUsage.outputTokenCount(),
                        existing.totalTokenCount() + newUsage.totalTokenCount(),
                        existing.cachedTokenCount() + newUsage.cachedTokenCount()
                    ));
                }

                @SuppressWarnings("unchecked")
                final List<StepStats> stepStatsList = (List<StepStats>) context.getTransientData().get("execution.stepStatsList");
                if (stepStatsList != null && !stepStatsList.isEmpty())
                {
                    final StepStats lastStats = stepStatsList.get(stepStatsList.size() - 1);
                    lastStats.addRcaCall((int) newUsage.inputTokenCount(), (int) newUsage.outputTokenCount(), (int) newUsage.cachedTokenCount());
                }
            }
            else
            {
                @SuppressWarnings("unchecked")
                final List<StepStats> stepStatsList = (List<StepStats>) context.getTransientData().get("execution.stepStatsList");
                if (stepStatsList != null && !stepStatsList.isEmpty())
                {
                    final StepStats lastStats = stepStatsList.get(stepStatsList.size() - 1);
                    lastStats.addRcaCall(0, 0, 0);
                }
            }

            final VisualRcaResult rcaResult = rcaPrompt.parseResponse(response.content(), context);
            final String rcaExplanation = rcaResult != null ? rcaResult.toFormattedDiagnosis() : "";

            LOGGER.info("🚨 [Visual RCA Diagnosis]: {}", rcaExplanation);
            context.getTransientData().put(ExecutionContext.KEY_VISUAL_RCA_RESULT, rcaResult);
            context.getTransientData().put(ExecutionContext.KEY_VISUAL_RCA_EXPLANATION, rcaExplanation);
            context.getTransientData().put(ExecutionContext.KEY_VISUAL_RCA_SUMMARY, rcaResult != null && rcaResult.getRootCause() != null ? rcaResult.getRootCause() : rcaExplanation);
            this.session.getEventBus().dispatch(new DiagnosticErrorEvent("Visual RCA analysis: " + rcaExplanation, exception));
        }
        catch (final Exception e)
        {
            LOGGER.debug("   ⚠️ Visual RCA skipped or failed: {}", e.getMessage());
        }
        finally
        {
            ExecutionContext.setActiveContext(previousContext);
        }
    }

    private static long calculateDuration(final StepStats stats)
    {
        if (stats.getDurationMs() > 0)
        {
            return stats.getDurationMs();
        }
        if (stats.getSubStats() != null && !stats.getSubStats().isEmpty())
        {
            long sum = 0;
            for (final StepStats child : stats.getSubStats())
            {
                sum += calculateDuration(child);
            }
            stats.setDurationMs(sum);
            return sum;
        }
        return 0;
    }

    private static void logStats(final StepStats stats, final String prefix, final String stepNum)
    {
        LOGGER.debug("{}Step {}: {}", prefix, stepNum, stats.getInstruction());
        final String indent = prefix + "    ";
        LOGGER.debug("{}Mode:           {}", indent, stats.isReplayed() ? "REPLAY" : "LLM");
        LOGGER.debug("{}Duration:       {} ms", indent, stats.getDurationMs());
        LOGGER.debug("{}Escalations:    {}", indent, Math.max(0, stats.getContextLevels().size() - 1));
        if (!stats.getContextLevels().isEmpty())
        {
            LOGGER.debug("{}Context Levels: {}", indent, String.join(" -> ", stats.getContextLevels()));
        }
        
        final List<Action> actions = stats.getActions();
        if (actions != null && !actions.isEmpty())
        {
            final String actionTypes = actions.stream()
                .map(act -> act.getType())
                .collect(Collectors.joining(", "));
            LOGGER.debug("{}Actions:        {} ({})", indent, actions.size(), actionTypes);
        }
        else
        {
            LOGGER.debug("{}Actions:        0", indent);
        }

        if (stats.getStandardCalls() > 0)
        {
            LOGGER.debug("{}Standard Calls:     {} (Tokens: {} in ({} cached) → {} out)",
                indent,
                stats.getStandardCalls(),
                stats.getStandardInputTokens(),
                stats.getStandardCachedTokens(),
                stats.getStandardOutputTokens());
        }
        if (stats.getVerificationCalls() > 0)
        {
            LOGGER.debug("{}Verification Calls: {} (Tokens: {} in ({} cached) → {} out)",
                indent,
                stats.getVerificationCalls(),
                stats.getVerificationInputTokens(),
                stats.getVerificationCachedTokens(),
                stats.getVerificationOutputTokens());
        }
        if (stats.getRcaCalls() > 0)
        {
            LOGGER.debug("{}Visual RCA Calls:   {} (Tokens: {} in ({} cached) → {} out)",
                indent,
                stats.getRcaCalls(),
                stats.getRcaInputTokens(),
                stats.getRcaCachedTokens(),
                stats.getRcaOutputTokens());
        }
        if (stats.getFailureReason() != null)
        {
            LOGGER.debug("{}Failure:        {}", indent, stats.getFailureReason());
        }

        if (stats.getSubStats() != null && !stats.getSubStats().isEmpty())
        {
            for (int j = 0; j < stats.getSubStats().size(); j++)
            {
                final StepStats child = stats.getSubStats().get(j);
                if (child.isExecuted())
                {
                    logStats(child, prefix + "  ", stepNum + "." + (j + 1));
                }
            }
        }
    }

    /**
     * Masks raw sensitive session variable values in log and warning strings using
     * {@link LlmSanitizerHelper#maskSensitiveForDisplay}.
     *
     * @param text text to sanitize
     * @param context execution context carrying session data, or {@code null}
     * @return sanitized text, or original text if no sensitive entries apply
     */
    private static String maskSensitiveForDisplay(final String text, final ExecutionContext context)
    {
        return LlmSanitizerHelper.maskSensitiveForDisplay(text, context != null ? context.getSessionData() : null);
    }

    /**
     * Masks an API key for TRACE log hints, displaying the prefix and at least the last 4 characters (e.g. AQ....1234 or ${...._KEY}).
     *
     * @param apiKey the raw API key to format
     * @return the masked API key hint
     */
    static String maskApiKeyHint(final String apiKey)
    {
        if (apiKey == null || apiKey.isBlank())
        {
            return "None";
        }
        final String trimmed = apiKey.trim();
        if (trimmed.length() <= 4)
        {
            return "****";
        }
        final int prefixLen = Math.min(2, trimmed.length() - 4);
        return trimmed.substring(0, prefixLen) + "...." + trimmed.substring(trimmed.length() - 4);
    }

    /**
     * Marks all unexecuted subsequent playbook steps as {@link PlaybookStepStatus#SKIPPED}
     * when a test failure halts execution.
     *
     * @param context active execution context
     * @param failedStepObj the step that failed
     */
    private void markRemainingStepsAsSkipped(final ExecutionContext context, final Object failedStepObj)
    {
        if (context == null)
        {
            return;
        }

        @SuppressWarnings("unchecked")
        final List<PlaybookStep> beforeSteps = (List<PlaybookStep>) context.getTransientData().get("playbook.beforeSteps");
        @SuppressWarnings("unchecked")
        final List<PlaybookStep> sessionSteps = (List<PlaybookStep>) context.getTransientData().get("playbook.steps");
        @SuppressWarnings("unchecked")
        final List<PlaybookStep> afterSteps = (List<PlaybookStep>) context.getTransientData().get("playbook.afterSteps");

        final boolean failedInAfter;
        if (failedStepObj instanceof final PlaybookStep fs)
        {
            if ("after".equalsIgnoreCase(fs.getBlock()))
            {
                failedInAfter = true;
            }
            else if (afterSteps != null && !afterSteps.isEmpty())
            {
                failedInAfter = afterSteps.contains(fs)
                    || afterSteps.stream().anyMatch(s -> s.hasSubSteps() && s.getSubSteps().contains(fs));
            }
            else
            {
                failedInAfter = false;
            }
        }
        else
        {
            failedInAfter = false;
        }

        final List<PlaybookStep> targetSteps = new ArrayList<>();
        if (failedInAfter)
        {
            if (afterSteps != null && !afterSteps.isEmpty())
            {
                targetSteps.addAll(afterSteps);
            }
        }
        else
        {
            @SuppressWarnings("unchecked")
            final List<PlaybookStep> flatSteps = (List<PlaybookStep>) context.getTransientData().get("playbook.flatSteps");
            if (flatSteps != null && !flatSteps.isEmpty())
            {
                for (final PlaybookStep s : flatSteps)
                {
                    if (!"after".equalsIgnoreCase(s.getBlock()) && (afterSteps == null || !afterSteps.contains(s)))
                    {
                        targetSteps.add(s);
                    }
                }
            }
            final Set<PlaybookStep> targetSet = new HashSet<>(targetSteps);
            final Set<PlaybookStep> afterSet = afterSteps != null ? new HashSet<>(afterSteps) : Collections.emptySet();
            if (beforeSteps != null && !beforeSteps.isEmpty())
            {
                for (final PlaybookStep s : beforeSteps)
                {
                    if (targetSet.add(s))
                    {
                        targetSteps.add(s);
                    }
                }
            }
            if (sessionSteps != null && !sessionSteps.isEmpty())
            {
                for (final PlaybookStep s : sessionSteps)
                {
                    if (!"after".equalsIgnoreCase(s.getBlock()) && !afterSet.contains(s) && targetSet.add(s))
                    {
                        targetSteps.add(s);
                    }
                }
            }
            @SuppressWarnings("unchecked")
            final List<PlaybookStep> mainSteps = (List<PlaybookStep>) context.getTransientData().get("playbook.mainSteps");
            if (mainSteps != null && !mainSteps.isEmpty())
            {
                for (final PlaybookStep s : mainSteps)
                {
                    if (!"after".equalsIgnoreCase(s.getBlock()) && !afterSet.contains(s) && targetSet.add(s))
                    {
                        targetSteps.add(s);
                    }
                }
            }
        }

        boolean foundFailed = (failedStepObj == null);
        String failedStepLabel = null;
        if (failedStepObj != null)
        {
            @SuppressWarnings("unchecked")
            final List<PlaybookStep> allFlat = (List<PlaybookStep>) context.getTransientData().get("playbook.flatSteps");
            if (allFlat != null)
            {
                for (int fi = 0; fi < allFlat.size(); fi++)
                {
                    final PlaybookStep s = allFlat.get(fi);
                    if (s == failedStepObj)
                    {
                        failedStepLabel = "#" + (fi + 1);
                        break;
                    }
                    else if (failedStepObj instanceof final PlaybookStep fs && (s.equals(fs) || (s.hasSubSteps() && s.getSubSteps().contains(fs))))
                    {
                        final int subIdx = s.hasSubSteps() ? s.getSubSteps().indexOf(fs) : -1;
                        failedStepLabel = "#" + (fi + 1) + (subIdx >= 0 ? "." + (subIdx + 1) : "");
                        break;
                    }
                }
            }
        }

        for (int i = 0; i < targetSteps.size(); i++)
        {
            final PlaybookStep step = targetSteps.get(i);
            if (!foundFailed)
            {
                if (step == failedStepObj)
                {
                    foundFailed = true;
                    if (failedStepLabel == null)
                    {
                        failedStepLabel = "#" + (i + 1);
                    }
                }
                else if (failedStepObj instanceof final PlaybookStep fs && (step.equals(fs) || (step.hasSubSteps() && step.getSubSteps().contains(fs))))
                {
                    foundFailed = true;
                    if (failedStepLabel == null)
                    {
                        final int subIdx = step.hasSubSteps() ? step.getSubSteps().indexOf(fs) : -1;
                        failedStepLabel = "#" + (i + 1) + (subIdx >= 0 ? "." + (subIdx + 1) : "");
                    }
                }
                continue;
            }

            final PlaybookStepStatus st = step.getStatus();
            if (st == null || st == PlaybookStepStatus.PENDING || st == PlaybookStepStatus.RUNNING || st == PlaybookStepStatus.SUCCESS)
            {
                step.setStatus(PlaybookStepStatus.NOT_RUN);
                step.setFailed(false);
                step.setStartTimeMs(null);
                step.setDurationMs(null);
                if (failedStepLabel != null && step.getNotRunReason() == null)
                {
                    step.setNotRunReason("Not executed because step " + failedStepLabel + " failed.");
                }

                if (step.hasSubSteps())
                {
                    for (final PlaybookStep sub : step.getSubSteps())
                    {
                        final PlaybookStepStatus subSt = sub.getStatus();
                        if (subSt == null || subSt == PlaybookStepStatus.PENDING || subSt == PlaybookStepStatus.RUNNING || subSt == PlaybookStepStatus.SUCCESS)
                        {
                            sub.setStatus(PlaybookStepStatus.NOT_RUN);
                            sub.setFailed(false);
                            sub.setStartTimeMs(null);
                            sub.setDurationMs(null);
                            if (failedStepLabel != null && sub.getNotRunReason() == null)
                            {
                                sub.setNotRunReason("Not executed because step " + failedStepLabel + " failed.");
                            }
                        }
                    }
                }

                if (this.session != null && this.session.getEventBus() != null)
                {
                    this.session.getEventBus().dispatch(new StepFinishedEvent(step, PlaybookStepStatus.NOT_RUN));
                }
            }
        }
    }

    /**
     * Removes per-step scratch entries from {@link ExecutionContext#getTransientData()} that would
     * normally be cleaned up by a step's end-hook or verification step, preventing stale step state
     * from leaking into subsequent teardown blocks (such as {@code after:}) while preserving failure
     * diagnostics and reporting metadata.
     *
     * @param context active execution context
     */
    private static void clearStepScratchTransientData(final ExecutionContext context)
    {
        if (context == null || context.getTransientData() == null)
        {
            return;
        }
        final Map<String, Object> transientData = context.getTransientData();
        transientData.remove(ExecutionContext.KEY_PRE_CLICK_COORD_TILE_MATRIX);
        transientData.remove(ExecutionContext.KEY_PRE_HEALING_TARGETS);
        transientData.remove(ExecutionContext.KEY_POST_ACTION_STATE);
        transientData.remove(ExecutionContext.KEY_PRE_ACTION_STATE);
        transientData.remove(AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY);
        transientData.remove("KEY_IS_FULL_PAGE_SCREENSHOT");
    }
}
