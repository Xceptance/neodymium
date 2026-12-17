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

import com.codeborne.selenide.WebDriverRunner;
import com.codeborne.selenide.ex.ElementNotFound;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.client.ChatMessage;
import org.neodymium.ai.client.ChatMessage.Role;
import org.neodymium.ai.client.LlmCapability;
import org.neodymium.ai.client.LlmProvider;
import org.neodymium.ai.client.LlmRequest;
import org.neodymium.ai.client.LlmResponse;
import org.neodymium.ai.client.ReasoningEffort;
import org.neodymium.ai.client.ResponseSchema;
import org.neodymium.ai.client.SutAttachment;
import org.neodymium.ai.client.TokenUsage;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.event.ExecutionListener;
import org.neodymium.ai.event.InteractiveConsoleListener;
import org.neodymium.ai.event.llm.LlmRequestSentEvent;
import org.neodymium.ai.event.llm.LlmResponseReceivedEvent;
import org.neodymium.ai.event.structural.ActionExecutedEvent;
import org.neodymium.ai.event.structural.StateCapturedEvent;
import org.neodymium.ai.event.structural.StepFinishedEvent;
import org.neodymium.ai.executor.SutState;
import org.neodymium.ai.executor.TargetExecutor;
import org.neodymium.ai.executor.selenide.BrowserSutState;
import org.neodymium.ai.executor.selenide.HoverStateManager;
import org.neodymium.ai.executor.selenide.frame.FrameContextManager;
import org.neodymium.ai.executor.selenide.plugins.ClickAction;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.model.ContextLevel;
import org.neodymium.ai.monitor.ConsoleLogEntry;
import org.neodymium.ai.monitor.ConsoleLogMonitor;
import org.neodymium.ai.monitor.NetworkFailure;
import org.neodymium.ai.monitor.NetworkTrafficMonitor;
import org.neodymium.ai.pipeline.AgentThrashingException;
import org.neodymium.ai.pipeline.ConclusiveFailureException;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.pipeline.InvalidAgentResponseException;
import org.neodymium.ai.pipeline.PipelineException;
import org.neodymium.ai.pipeline.PipelineStep;
import org.neodymium.ai.pipeline.StepStats;
import org.neodymium.ai.pipeline.StepTimeoutExceededException;
import org.neodymium.ai.pipeline.StepTurnLimitExceededException;
import org.neodymium.ai.pipeline.TokenBudgetExceededException;
import org.neodymium.ai.prompt.AiAgentPrompts;
import org.neodymium.ai.prompt.DefaultActionSanitizer;
import org.neodymium.ai.prompt.LlmResponseSanitizer;
import org.neodymium.ai.prompt.LlmSanitizerHelper;
import org.neodymium.ai.prompt.SanitizationContext;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.model.SessionData.DataEntry;
import org.neodymium.ai.model.UnresolvableVariableException;
import org.neodymium.ai.tool.AiTool;
import org.neodymium.ai.tool.SimpleToolContext;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolCallVariableResolver;
import org.neodymium.ai.tool.ToolContext;
import org.neodymium.ai.tool.ToolDefinition;
import org.neodymium.ai.tool.ToolRegistry;
import org.neodymium.ai.tool.ToolResult;
import org.neodymium.ai.tool.browser.BrowserToolProvider;
import org.neodymium.ai.tool.browser.VisualBadgeInjector;
import org.neodymium.ai.tool.guard.CompositeToolInterceptor;
import org.neodymium.ai.tool.guard.InterceptionVerdict;
import org.neodymium.ai.tool.guard.NavigationProvenanceInterceptor;
import org.neodymium.ai.tool.guard.QualityJudgeToolInterceptor;
import org.neodymium.ai.tool.guard.ToolCallPlaceholderGuard;
import org.neodymium.ai.tool.guard.ToolInterceptor;
import org.neodymium.ai.util.DomQuiescenceWatcher;
import org.openqa.selenium.ElementNotInteractableException;
import org.openqa.selenium.InvalidElementStateException;
import org.openqa.selenium.InvalidSelectorException;
import org.openqa.selenium.JavascriptException;
import org.openqa.selenium.NoSuchElementException;
import org.openqa.selenium.NoSuchFrameException;
import org.openqa.selenium.NoSuchSessionException;
import org.openqa.selenium.NoSuchWindowException;
import org.openqa.selenium.SessionNotCreatedException;
import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.TimeoutException;
import org.openqa.selenium.UnhandledAlertException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebDriverException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Pipeline step driving iterative agent tool execution (Think -&gt; ToolCall -&gt; Observe -&gt; Finish)
 * until one of the six explicit stop criteria terminates the loop.
 *
 * @author AI-generated: Gemini 3.7 Flash
 * @author Xceptance GmbH 2026
 */
public final class AgentToolLoopStep implements PipelineStep
{
    private static final Logger LOGGER = LoggerFactory.getLogger(AgentToolLoopStep.class);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String TURN_DIVIDER =
            "────────────────────────────────────────────────────────────────────────────────";

    public static final String KEY_TOOL_LOOP_SUMMARY = "toolLoopSummary";
    public static final String KEY_EXECUTED_TOOL_CALLS = "executedToolCalls";

    /**
     * Minimum character length above which a stale {@code inspect} tool output is eligible
     * for post-mutation pruning from conversation history.
     */
    static final int INSPECT_TOOL_PRUNE_THRESHOLD_CHARS = 512;

    private static final Pattern HINT_SELECTOR_PATTERN = Pattern.compile("(?i)\\(\\s*hint\\s*:\\s*([^)]+)\\)");
    private static final Pattern IF_IS_VISIBLE_PATTERN = Pattern.compile("(?i)\\bif\\s+is\\s+visible\\b");
    private static final int COMPOUND_TOKEN_BUDGET_INCREMENT_DIVISOR = 4;
    private static final int COMPOUND_TOKEN_BUDGET_MAX_MULTIPLIER = 2;
    private static final long JUDGE_TIMEOUT_EXCLUSION_MAX_MULTIPLIER = 1L;

    private final ToolRegistry toolRegistry;
    private final boolean defaultToolRegistry;
    private final ToolInterceptor interceptor;
    private final AgentLoopLlmCaller llmCaller;
    private final long timeoutSeconds;
    private final int maxTurns;
    private final int maxTokens;

    /**
     * Constructs a default AgentToolLoopStep with browser tools and standard navigation/locator guards.
     */
    public AgentToolLoopStep()
    {
        this(null, createDefaultInterceptor(), createDefaultLlmCaller(), resolveDefaultTimeout(), resolveDefaultMaxTurns(), resolveDefaultMaxTokens());
    }

    private static ToolInterceptor createDefaultInterceptor()
    {
        return new CompositeToolInterceptor(
                new ToolCallPlaceholderGuard(),
                new NavigationProvenanceInterceptor(),
                new QualityJudgeToolInterceptor());
    }

    /**
     * Constructs an AgentToolLoopStep with custom dependencies (primarily for testing).
     *
     * @param registry tool registry
     * @param interceptor pre-invocation tool interceptor/guard
     * @param llmCaller LLM invoker
     * @param timeoutSeconds wall-clock timeout in seconds
     */
    public AgentToolLoopStep(
            final ToolRegistry registry,
            final ToolInterceptor interceptor,
            final AgentLoopLlmCaller llmCaller,
            final long timeoutSeconds)
    {
        this(registry, interceptor, llmCaller, timeoutSeconds, resolveDefaultMaxTurns(), resolveDefaultMaxTokens());
    }

    /**
     * Constructs an AgentToolLoopStep with custom dependencies and explicit step bounds.
     *
     * @param registry tool registry
     * @param interceptor pre-invocation tool interceptor/guard
     * @param llmCaller LLM invoker
     * @param timeoutSeconds wall-clock timeout in seconds
     * @param maxTurns maximum allowed turns per step
     * @param maxTokens maximum allowed cumulative tokens per step
     */
    public AgentToolLoopStep(
            final ToolRegistry registry,
            final ToolInterceptor interceptor,
            final AgentLoopLlmCaller llmCaller,
            final long timeoutSeconds,
            final int maxTurns,
            final int maxTokens)
    {
        this.defaultToolRegistry = registry == null;
        this.toolRegistry = registry != null ? registry : createDefaultRegistry();
        this.interceptor = interceptor != null ? interceptor : createDefaultInterceptor();
        this.llmCaller = llmCaller != null ? llmCaller : createDefaultLlmCaller();
        this.timeoutSeconds = timeoutSeconds > 0 ? timeoutSeconds : resolveDefaultTimeout();
        this.maxTurns = maxTurns > 0 ? maxTurns : resolveDefaultMaxTurns();
        this.maxTokens = maxTokens > 0 ? maxTokens : resolveDefaultMaxTokens();
    }

    /**
     * Gets the configured maximum turn limit per step.
     *
     * @return maximum turns per step
     */
    public int getMaxTurns()
    {
        return this.maxTurns;
    }

    /**
     * Gets the configured cumulative token budget per step.
     *
     * @return maximum tokens per step
     */
    public int getMaxTokens()
    {
        return this.maxTokens;
    }

    /**
     * Calculates the effective cumulative token budget for a step, proportionally scaling
     * multi-milestone compound steps (+25% of {@code baseMaxTokens} per extra milestone beyond
     * the first, capped at 2x {@code baseMaxTokens}) while keeping single steps unchanged.
     *
     * @param baseMaxTokens configured base step token budget
     * @param milestones    parsed compound-step milestones, or {@code null} for single steps
     * @return effective cumulative token budget for the step
     */
    static int calculateEffectiveMaxTokens(final int baseMaxTokens, final List<String> milestones)
    {
        if (baseMaxTokens <= 0 || milestones == null || milestones.size() <= 1)
        {
            return baseMaxTokens;
        }
        final long base = baseMaxTokens;
        final long extraMilestones = milestones.size() - 1L;
        final long perMilestoneBonus = Math.max(1L, base / COMPOUND_TOKEN_BUDGET_INCREMENT_DIVISOR);
        final long cap = base * COMPOUND_TOKEN_BUDGET_MAX_MULTIPLIER;
        final long scaled = Math.min(cap, base + (perMilestoneBonus * extraMilestones));
        return (int) Math.min(Integer.MAX_VALUE, scaled);
    }

    /**
     * Calculates the bounded Quality Judge deliberation duration in milliseconds that may be
     * excluded from the step wall-clock timeout. Excluded time is capped at
     * {@code 1x effectiveTimeoutSeconds} so normal Judge deliberations do not prematurely expire
     * the step while runaway stalls still fail safely.
     *
     * @param judgeDurationMs         cumulative Judge deliberation duration recorded during this step loop in milliseconds
     * @param effectiveTimeoutSeconds effective wall-clock timeout for the step in seconds
     * @return bounded Judge duration to exclude in milliseconds
     */
    static long calculateExcludedJudgeDurationMs(final long judgeDurationMs, final long effectiveTimeoutSeconds)
    {
        if (judgeDurationMs <= 0L || effectiveTimeoutSeconds <= 0L)
        {
            return 0L;
        }
        final long maxSafeSeconds = Long.MAX_VALUE / (1000L * JUDGE_TIMEOUT_EXCLUSION_MAX_MULTIPLIER);
        final long clampedSeconds = Math.min(effectiveTimeoutSeconds, maxSafeSeconds);
        final long capMs = clampedSeconds * 1000L * JUDGE_TIMEOUT_EXCLUSION_MAX_MULTIPLIER;
        return Math.min(judgeDurationMs, capMs);
    }

    @Override
    public void execute(final ExecutionContext context) throws PipelineException
    {
        final ExecutionContext previousContext = ExecutionContext.getActiveContext();
        try
        {
            ExecutionContext.setActiveContext(context);
            executeLoop(context);
        }
        finally
        {
            ExecutionContext.setActiveContext(previousContext);
        }
    }

    @SuppressWarnings("resource")
    private void executeLoop(final ExecutionContext context) throws PipelineException
    {
        final long startTimeMs = System.currentTimeMillis();
        final long initialJudgeDurationMs = context.getStepJudgeDurationMs();
        final ToolContext toolContext = new SimpleToolContext(resolveEffectiveToolRegistry(context));
        toolContext.setVariable("neodymium.executionContext", context);
        final List<ToolCall> executedCalls = new ArrayList<>();
        final List<Action> executedActions = new ArrayList<>();
        long totalPauseDurationMs = 0L;
        context.getTransientData().remove("KEY_STEP_EXECUTION_FINALIZED");
        try
        {
            final Object stepObj = context.getTransientData().get(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP);
        final PlaybookStep step = stepObj instanceof PlaybookStep ps ? ps : null;
        String instruction = (String) context.getTransientData().getOrDefault(ExecutionContext.KEY_CURRENT_INSTRUCTION, "");
        String rawInstruction = (String) context.getTransientData().get("KEY_CURRENT_STEP_RAW_INSTRUCTION");
        final boolean isVisual = (step != null && step.isVisualOrLayoutStep())
                || (rawInstruction != null && (rawInstruction.toLowerCase().contains("(visual)") || rawInstruction.toLowerCase().contains("(layout)")))
                || (instruction != null && (instruction.toLowerCase().contains("(visual)") || instruction.toLowerCase().contains("(layout)")));
        final boolean isMarker = (step != null && step.isMarker())
                || (rawInstruction != null && rawInstruction.toLowerCase(Locale.ROOT).contains("(marker)"))
                || (instruction != null && instruction.toLowerCase(Locale.ROOT).contains("(marker)"));
        final boolean isOptional = (step != null && step.isOptional())
                || (rawInstruction != null && rawInstruction.toLowerCase(Locale.ROOT).contains("(optional)"))
                || (instruction != null && instruction.toLowerCase(Locale.ROOT).contains("(optional)"));
        final boolean hasInteractive = hasInteractiveMilestones(context);
        final boolean isVisualAssertion = isVisual && !hasInteractive;

        @SuppressWarnings("unchecked")
        final List<String> milestones = (List<String>) context.getTransientData().get(ExecutionContext.KEY_INTERNAL_MILESTONES);
        final List<String> displayMilestones = buildDisplayMilestones(step, milestones);
        Set<String> stepTemplateRefs = extractStepTemplateRefs(step, rawInstruction, instruction, displayMilestones, context.getSessionData());

        final TargetExecutor executor = (TargetExecutor) context.getTransientData().get(ExecutionContext.KEY_TARGET_EXECUTOR);

        final int effectiveMaxTurns = (milestones != null && !milestones.isEmpty())
                ? this.maxTurns + (milestones.size() * 3)
                : this.maxTurns;
        final int effectiveMaxTokens = calculateEffectiveMaxTokens(this.maxTokens, milestones);
        Set<String> previousElementSignatures = new HashSet<>();
        String lastSeenUrl = null;
        String lastSeenWindowHandle = null;

        final StringBuilder userPrompt = new StringBuilder();
        if (step != null && step.getParent() != null && step.getParent().getInstruction() != null
            && !SanitizationContext.isSyntheticSubstepsHeader(step.getParent().getInstruction())
            && !SanitizationContext.isSyntheticSubstepsHeader(step.getParent().getRawInstruction()))
        {
            final String parentRawTemplate = step.getParent().getRawInstruction();
            final String parentInstruction = step.getParent().getInstruction();
            final String parentPrompt;
            if (parentRawTemplate != null && parentRawTemplate.contains("${"))
            {
                parentPrompt = ExecuteActionsStep.prepareInstruction(parentRawTemplate);
            }
            else if (parentInstruction != null && parentInstruction.contains("${"))
            {
                parentPrompt = ExecuteActionsStep.prepareInstruction(parentInstruction);
            }
            else
            {
                parentPrompt = context.getSessionData() != null
                    ? context.getSessionData().resolveAvailableNonSensitiveVariables(parentInstruction)
                    : parentInstruction;
            }
            userPrompt.append("### Scoping Context:\n")
                .append(parentPrompt)
                .append(" (Note: Scoping defines context for actions/assertions targeting this element or pronouns like 'it' / 'its'. Global page elements such as the header cart, page title, or notifications remain global and should be verified globally.)")
                .append("\n\n");
        }

        final SessionData activeSessionData = context.getSessionData();
        appendActiveSessionVariablesSection(userPrompt, context, step, activeSessionData, stepTemplateRefs);

        final String stepRawTpl = step != null ? step.getRawInstruction() : null;
        String rawHintSource = (stepRawTpl != null && HINT_SELECTOR_PATTERN.matcher(stepRawTpl).find())
            ? stepRawTpl
            : null;
        if (rawHintSource == null && step != null && step.hasSubSteps())
        {
            rawHintSource = findHintTemplateInSubSteps(step.getSubSteps());
        }
        if (rawHintSource == null)
        {
            rawHintSource = rawInstruction;
        }
        String displayInstruction;
        if (stepRawTpl != null && stepRawTpl.contains("${"))
        {
            displayInstruction = ExecuteActionsStep.prepareInstruction(stepRawTpl);
        }
        else if (step == null && rawInstruction != null && rawInstruction.contains("${"))
        {
            displayInstruction = ExecuteActionsStep.prepareInstruction(rawInstruction);
        }
        else
        {
            displayInstruction = instruction;
        }
        if (rawHintSource != null)
        {
            final Matcher hintMatcher = HINT_SELECTOR_PATTERN.matcher(rawHintSource);
            if (hintMatcher.find())
            {
                final String selectorHint = hintMatcher.group(1).trim();
                if (displayInstruction != null && displayInstruction.toLowerCase(Locale.ROOT).contains("if is visible"))
                {
                    displayInstruction = IF_IS_VISIBLE_PATTERN.matcher(displayInstruction)
                        .replaceAll(Matcher.quoteReplacement("If " + selectorHint + " is visible"));
                }
                userPrompt.append("### Target Selector Hint:\n")
                        .append("Target element selector: `").append(selectorHint).append("`\n\n");
            }
        }

        if (!isVisualAssertion
                && context.getTransientData().get(ExecutionContext.KEY_RECENT_STEP_TARGETS) instanceof final List<?> recentTargets
                && !recentTargets.isEmpty())
        {
            userPrompt.append("### Previously Observed Selectors (Prior Steps):\n");
            for (final Object entry : recentTargets)
            {
                if (entry != null)
                {
                    userPrompt.append(entry).append("\n");
                }
            }
            userPrompt.append("(Reference only — reuse a matching prior selector when verifying that a previously shown element is now hidden/absent or interacting with the same component. Do not re-execute prior steps.)\n\n");
        }

        userPrompt.append("### Test Instruction:\n");
        if (displayMilestones != null && !displayMilestones.isEmpty())
        {
            if (displayInstruction != null && !displayInstruction.isBlank())
            {
                String header = displayInstruction.trim();
                final int firstNl = header.indexOf('\n');
                if (firstNl > 0)
                {
                    header = header.substring(0, firstNl).trim();
                }
                userPrompt.append(header);
                if (!header.endsWith(":"))
                {
                    userPrompt.append(":");
                }
                userPrompt.append("\n");
            }
            for (int i = 0; i < displayMilestones.size(); i++)
            {
                userPrompt.append(i + 1).append(". ").append(displayMilestones.get(i)).append("\n");
            }
            if (isVisual && displayInstruction != null && !displayInstruction.toLowerCase(Locale.ROOT).contains("(visual)") && !displayInstruction.toLowerCase(Locale.ROOT).contains("(layout)"))
            {
                userPrompt.append(" (visual)");
            }
            userPrompt.append("\nThis is a compound goal. You must execute tool calls to complete each of the following milestones before calling 'complete_step':\n");
            userPrompt.append("Important: For any assertion or verification milestone (e.g. 'Assert that...', 'Verify that...'), invoke the commanded assertion tool ('assert_text', 'assert_element_state', 'assert_attribute', 'assert_count', etc.). If the target element or text is not found, execute the assertion tool directly to test the condition rather than retrying earlier action milestones.\n\n");
        }
        else
        {
            userPrompt.append(displayInstruction != null ? displayInstruction : "");
            if (isVisual && displayInstruction != null && !displayInstruction.toLowerCase(Locale.ROOT).contains("(visual)") && !displayInstruction.toLowerCase(Locale.ROOT).contains("(layout)"))
            {
                userPrompt.append(" (visual)");
            }
            userPrompt.append("\n\n");
        }

        if (isVisual)
        {
            userPrompt.append("### Visual Inspection Directive:\n")
                    .append("This instruction is marked for visual verification. A screenshot of the active page is attached. ")
                    .append("Visually inspect the screenshot to verify whether the condition (appearance, layout, colors, elements, checkmarks, badges) is met on screen. ")
                    .append("If the visual condition is satisfied, invoke tool 'complete_step' immediately. ")
                    .append("If the visual condition is not met or expected elements are missing/off-screen, conclude the visual check with an appropriate summary or fail — do NOT repeatedly scroll or attempt DOM recovery.\n\n");
        }

        if (isMarker)
        {
            userPrompt.append("### Visual Marker Directive:\n")
                    .append("This instruction is marked with (marker). Visual element markers [1..N] have been activated on screen. ")
                    .append("A marked screenshot is attached. Target the intended element using its marker index (e.g. click(target: \"marker:3\")).\n\n");
        }

        List<SutAttachment> attachments = Collections.emptyList();

        final ContextLevel configuredDefault = AiConfiguration.getInstance().getContextLevel();
        final Object levelObj = context.getTransientData().get(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL);
        final ContextLevel baseLevel = levelObj instanceof ContextLevel cl
                ? cl
                : configuredDefault;
        ContextLevel activeContextLevel = ContextLevel.clean(baseLevel);

        // Explicit step context level tag takes strict precedence
        if (step != null && step.getContextLevel() != null && !step.getContextLevel().isBlank())
        {
            activeContextLevel = ContextLevel.fromString(step.getContextLevel(), activeContextLevel);
        }
        else if (rawInstruction != null)
        {
            final Matcher ctxMatcher = PlaybookStep.CONTEXT_LEVEL_PATTERN.matcher(rawInstruction);
            if (ctxMatcher.find())
            {
                activeContextLevel = ContextLevel.fromString(ctxMatcher.group(1), activeContextLevel);
            }
        }

        // Interactive Turn 1: Supply pierced DOM Light or configured context level
        if (executor != null)
        {
            try
            {
                // Visual or marker tag check (only applied when step did not explicitly override context level)
                if ((isVisual || isMarker) && (step == null || step.getContextLevel() == null || step.getContextLevel().isBlank() || ContextLevel.LEAN.name().equalsIgnoreCase(step.getContextLevel())))
                {
                    if (!activeContextLevel.includesScreenshot())
                    {
                        activeContextLevel = ContextLevel.VISUAL_LEAN;
                    }
                }

                if (isMarker && WebDriverRunner.hasWebDriverStarted())
                {
                    VisualBadgeInjector.injectMarkers(WebDriverRunner.getWebDriver());
                }

                context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, activeContextLevel);
                final boolean isFullPage = (step != null && step.isFullPageVisualStep())
                        || Boolean.TRUE.equals(context.getTransientData().get("KEY_IS_FULL_PAGE_SCREENSHOT"))
                        || activeContextLevel.isFullPageScreenshot();
                final SutState initialState = executor.captureState(activeContextLevel, isFullPage);
                context.getTransientData().put(ExecutionContext.KEY_LAST_STATE, initialState);
                final Object statsObj = context.getTransientData().get("KEY_CURRENT_STEP_STATS");
                if (statsObj instanceof final StepStats stats)
                {
                    stats.addContextLevel(activeContextLevel.name());
                }
                if (step != null)
                {
                    step.setContextLevel(activeContextLevel.name());
                }
                if (initialState.getTextContent() != null && !initialState.getTextContent().isBlank())
                {
                    previousElementSignatures = extractElementSignatures(initialState.getTextContent());
                    userPrompt.append("### Current Page State & Interactive Elements:\n")
                            .append(initialState.getTextContent())
                            .append("\n\n");
                }
                if (initialState.getAttachments() != null)
                {
                    attachments = initialState.getAttachments();
                }
                if (isMarker && attachments != null && !attachments.isEmpty())
                {
                    final AiSession session = (AiSession) context.getTransientData().get(ExecutionContext.KEY_SESSION);
                    if (session != null && session.getEventBus() != null)
                    {
                        final String stepDesc = step != null ? step.getInstruction() : "step";
                        final SutState markedState = new BrowserSutState("Visual Markers (proactive hint on " + stepDesc + ")", attachments, "screenshot");
                        session.getEventBus().dispatch(new StateCapturedEvent(markedState));
                    }
                }
            }
            catch (final Exception e)
            {
                LOGGER.debug("Could not capture initial SUT state for AgentToolLoopStep: {}", e.getMessage());
            }
        }

        final WebDriver initialDriver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
        if (initialDriver != null)
        {
            try
            {
                lastSeenUrl = BrowserToolProvider.getSafeUrl(initialDriver);
                lastSeenWindowHandle = initialDriver.getWindowHandle();
            }
            catch (final Exception ignored)
            {
            }
        }

        // Compile available tools
        final List<ToolDefinition> availableTools = filterTools(isVisual, context);

        final StringBuilder systemPrompt = new StringBuilder();
        systemPrompt.append("You are a deterministic QA test automation executor, not an exploratory browsing assistant. Execute only what the test instruction specifies using available tools.\n\n");
        systemPrompt.append("### OPERATING RULES:\n");
        systemPrompt.append("1. SCOPE & FAIL-FAST DISCIPLINE: Execute only the explicit action or assertion described in the instruction or milestones. Do not anticipate subsequent steps, invent off-script 'navigate' URLs, or click unrelated menus/links when a target is missing. If the page displays an error (e.g. 404/500) or active CAPTCHA/bot challenge: execute normally if the instructed target or check is present on that page; otherwise, if the target is missing or blocked (ignoring passive footer badges), invoke 'fail_step' with a clear QA reason.\n");
        systemPrompt.append("2. GROUNDING & EXECUTION: Selectors are evaluated via Selenide (standard CSS, XPath, or text matching). Selenide auto-scrolls elements into view during actions; use 'scroll' only to trigger lazy-loaded content or to reposition elements for visual verification. To inspect DOM, use 'query_dom'. Prior DOM snapshots are pruned after Turn 1 to minimize token context; if you need DOM details or element selectors in subsequent turns, invoke 'query_dom' (for specific element subtrees) or 'request_context' (for a fresh DOM snapshot). When querying DOM with 'query_dom', specify distinctive multi-word phrases or specific selectors from the instruction (rather than generic single words) to locate the exact target element directly. When targeting an element specified by an ordinal or position (e.g. 'the first item', 'second row', '3rd element', 'nth element', 'the last row', or checking order after sorting), you MUST preserve that positional targeting using parent-scoped positional selectors (prefer 0-based Playwright indexing on the item or data-row selector, such as `ul >> li >> nth=2` or `#table .data-row >> nth=2 >> button`; avoid `.row-class:nth-of-type(N)` or `:nth-child(N)` in `<div>`-based tables/grids with header or mixed sibling elements, since CSS `:nth-of-type`/`:nth-child` count by HTML tag rather than class) rather than substituting an ID, text, or class of the element found at that position during recording. When targeting an element described by a dynamic name or parameter in a container (e.g. 'table row with item name X', 'the card for product Y'), you MUST scope the selector to the matching container (e.g. `tr[title=\"X\"] td.price` or `tr:has-text(\"X\") >> td.price`) rather than using an un-scoped selector (such as bare `tr td.price`) that matches multiple rows or relies on accidental row ordering. NEVER click interactive controls via generic wrapper tags with `:has-text(...)` (such as `div:has-text(\"...\")` or `div:has-text(\"...\") >> nth=0`), because `:has-text(...)` matches enclosing ancestor `<div>` wrappers; prefer specific classes, attributes, roles, or exact-text `:text-is(\"...\")` targeting the interactive leaf element. Remember that Playwright '>> nth=N' indexes across ALL matches in DOM order (including hidden elements such as closed header menus/drawers) and flattens descendants across all matched containers; when chaining '>> nth=N' after a generic container selector, scope to a unique visible ancestor or append ':visible' before '>> nth=N' (e.g. 'div:has(> span:text-is(\"...\")):visible >> span >> nth=1'). If target elements lack distinctive text, IDs, or stable classes (e.g. icon-only buttons, SVG/canvas controls, or CSS-in-JS obfuscated soup), invoke 'mark_elements' to overlay visual markers and target by marker index (e.g. click(target: \"marker:3\")). Never propose the exact same failing tool call without changing selector or state.\n");
        systemPrompt.append("3. ACTION STEPS: For action instructions (such as clicking buttons or links, filling fields, selecting dropdowns, checking checkboxes/radios, or navigating), once all actions and field values explicitly requested by the instruction are executed, the step goal is completely satisfied. When interacting with form controls, use 'fill' for text inputs, 'select' for dropdown menus, and 'check' for checkboxes and radio buttons (which is idempotent and sets the target state) rather than 'click'. Propose [action, complete_step] in the same turn if only a single action was requested, or call 'complete_step' once all requested actions have succeeded. DO NOT execute uncommanded assertions, probe unrelated elements, or verify downstream side-effects that belong to subsequent steps. If the target element is missing (including when 'query_dom' returns 0 matches) or an action fails (e.g., target element is disabled, missing, or non-interactable), DO NOT substitute uncommanded assertions (such as 'assert_element_state') and DO NOT call 'complete_step' to skip the step; invoke 'fail_step' instead (even if the wording calls the target optional—only explicit conditional clauses under Rule 6 may complete without acting). Cohesive multi-field operations: When an instruction commands setting multiple form fields or values (e.g. entering card number, expiry date, and CVV), you may propose the sequential [fill/type, ..., complete_step] calls in the same turn to execute all requested fields cohesively. Do not batch actions across navigation or state-changing page transitions. You may also precede a single action with read-only 'store' call(s) in the same turn (e.g. [store, scroll, complete_step]) to capture pre-action state.\n");
        systemPrompt.append("4. VERIFICATION STEPS: For verification or check instructions (such as asserting text, checking counts, validating attributes/values, or confirming expected state like visible, editable, readonly, checked, disabled), you MUST invoke an assertion tool ('assert_text', 'assert_element_state', 'assert_attribute', 'assert_count', 'assert_url', 'assert_title') before calling 'complete_step'. Propose [assertion, complete_step] in the same turn once the verification condition is satisfied. Directly assert the commanded property or content rather than splitting verification into separate intermediate visibility checks. To assert multiple states on the same element (e.g. 'displayed and enabled'), combine them into a single 'assert_element_state' call using compound states (e.g. state: 'visible, enabled' or states: ['visible', 'enabled']) rather than executing multiple separate tool calls. If 'query_dom' returns 0 matches for an expected verification element or text, DO NOT repeatedly re-execute previous action milestones (such as re-submitting forms). Immediately invoke the commanded assertion tool on the expected target/text so that any verification failure or expected defect is definitively asserted and recorded. For negative visibility checks ('hidden', 'absent', or negated 'visible'), because Turn 1 LEAN DOM omits hidden elements, prefer a matching selector from 'Previously Observed Selectors (Prior Steps)' or a Target Selector Hint if available, or inspect with 'query_dom' first rather than guessing broad wildcard selectors like '[class*=\"...\"], [id*=\"...\"]' that can match persistent wrapper containers. When validating that an option, setting, country, language, or currency is selected, first check if the active trigger or header element reflects this (via text, title, or attributes like aria-label); assert on it directly without opening menus. If you perform temporary interactions (such as expanding dropdowns, opening modals/dialogs, or switching tabs) to reveal hidden content to verify, you MUST restore the initial page state before completing the step: close the opened modal/dialog/overlay (e.g. clicking the close button or pressing Escape) or collapse the dropdown so that ephemeral dialogs and backdrops do not leak into and block subsequent steps. Never invoke 'complete_step' while a temporary verification modal or overlay remains open on screen. Cohesive multi-assertion operations: When an instruction commands verifying multiple elements or conditions, you may propose all commanded [assert_*, ..., complete_step] calls in the same turn to execute all verifications cohesively. For relative or dynamic element count checks, use 'store' with mode: 'count' before the action and 'assert_count' with 'GT'/'LT' and 'compareToVariable' referencing the stored variable name.\n");
        if (isVisual)
        {
            systemPrompt.append("5. VISUAL CHECKS: When verifying visual appearance or when a screenshot is provided, inspect the screenshot visually to verify whether the condition is met on screen, then invoke 'complete_step'. Do not query DOM or escalate context for visual checks.\n");
        }
        systemPrompt.append("6. CONDITIONAL & INCLUDE STEPS: When instructed to conditionally execute actions or playbooks (e.g. 'If (condition), Include fileA, else Include fileB'): First evaluate the condition using available tools (e.g. 'query_dom' or inspecting element presence). If the condition is satisfied, execute the matching action or invoke 'include' with the target playbook path. If the condition is not satisfied and an 'else' branch is provided, execute the 'else' action or invoke 'include'. If the condition is not satisfied and no 'else' branch is provided, call 'complete_step'. When invoking 'include', you may co-propose 'complete_step' in the same turn [include, complete_step], or call 'complete_step' once include succeeds.\n");
        systemPrompt.append("\n### LOCATOR SYNTAX RULES:\n");
        systemPrompt.append(AiAgentPrompts.getSelenideLocatorRule().trim()).append("\n");

        final List<ChatMessage> conversation = new ArrayList<>();
        conversation.add(ChatMessage.system(systemPrompt.toString()));
        conversation.add(ChatMessage.user(userPrompt.toString(), attachments));

        int stepCumulativeTokens = 0;
        int turn = 0;
        int invalidResponseCount = 0;

        // Thrashing tracking
        String lastToolName = null;
        JsonNode lastArguments = null;
        int consecutiveIdenticalCalls = 0;
        boolean lastProposedToolWasCompleteStep = false;
        boolean hasChallengedEmptyOptionalCompleteStep = false;
        boolean hasAutoEscalatedOnFailStep = false;
        boolean hasActionToolFailed = false;
        String lastFailedActionTarget = null;
        String lastActionFailureMessage = null;
        boolean hasUnresolvedAssertion = false;
        String lastAssertionFailureMessage = null;
        List<SutAttachment> pendingVisualAttachments = null;
        String pendingVisualNote = null;
        int visualScrollCount = 0;
        boolean domAttachedToCurrentTurn = true;
        String safeInstruction = LlmSanitizerHelper.maskSensitiveForDisplay(instruction, context.getSessionData());

        LOGGER.info("🚀 Starting Agent Tool Loop for instruction: \"{}\" (milestones: {})",
                safeInstruction, milestones != null ? milestones.size() : 0);
        if (LOGGER.isDebugEnabled())
        {
            LOGGER.debug("🛠️ Available Native Tools ({}): {}", availableTools.size(), ToolDefinition.formatToolsCompact(availableTools));
            if (LOGGER.isTraceEnabled())
            {
                LOGGER.trace("Detailed Native Tool Schemas:\n{}", ToolDefinition.formatTools(availableTools));
            }
        }

        ReasoningEffort reasoningEffort = AiConfiguration.getInstance().getReasoningEffort();
        if (context.getSessionData() != null)
        {
            final Object dynamicEffort = context.getSessionData().get("neodymium.ai.execution.reasoningEffort") != null
                ? context.getSessionData().get("neodymium.ai.execution.reasoningEffort")
                : (context.getSessionData().get("neodymium.ai.reasoningEffort") != null
                    ? context.getSessionData().get("neodymium.ai.reasoningEffort")
                    : context.getSessionData().get("neodymium.ai.thinkingLevel"));
            if (dynamicEffort != null)
            {
                final ReasoningEffort parsed = AiConfiguration.parseReasoningEffort(String.valueOf(dynamicEffort));
                if (parsed != null)
                {
                    reasoningEffort = parsed;
                }
            }
        }

        turnLoop: while (true)
        {
            turn++;
            LOGGER.info(TURN_DIVIDER);
            LOGGER.info("🤖 Agent Turn #{} (max: {}) | Step: \"{}\"", turn, effectiveMaxTurns, safeInstruction);

            if (turn > effectiveMaxTurns)
            {
                throw new StepTurnLimitExceededException(safeInstruction, turn, effectiveMaxTurns);
            }

            // Stop Criterion 5: Step Wall-Clock Timeout (compensated for interactive pauses and bounded Judge deliberation)
            final long baseTimeoutSeconds = (step != null && step.getTimeoutMs() != null && step.getTimeoutMs() > 0)
                    ? (step.getTimeoutMs() + 999L) / 1000L
                    : this.timeoutSeconds;
            final long effectiveTimeoutSeconds = (step != null && step.hasSubSteps())
                    ? baseTimeoutSeconds * step.getSubSteps().size()
                    : baseTimeoutSeconds;
            final long stepPauseMs = Math.max(totalPauseDurationMs, context.getStepInteractivePauseMs());
            final long stepJudgeDurationMs = Math.max(0L, context.getStepJudgeDurationMs() - initialJudgeDurationMs);
            final long excludedJudgeMs = calculateExcludedJudgeDurationMs(stepJudgeDurationMs, effectiveTimeoutSeconds);
            final long elapsedSeconds = Math.max(0L, (System.currentTimeMillis() - startTimeMs - stepPauseMs - excludedJudgeMs) / 1000);
            if (elapsedSeconds >= effectiveTimeoutSeconds)
            {
                if (stepJudgeDurationMs > 0L)
                {
                    LOGGER.warn("⏱️ Step timeout exceeded (compensated elapsed: {}s >= {}s; Judge deliberation: {}ms, excluded: {}ms)",
                            elapsedSeconds, effectiveTimeoutSeconds, stepJudgeDurationMs, excludedJudgeMs);
                }
                throw new StepTimeoutExceededException(safeInstruction, elapsedSeconds, (int) effectiveTimeoutSeconds);
            }

            if (LOGGER.isTraceEnabled())
            {
                LOGGER.trace("Conversation context for Turn #{}:\n{}\n\nRegistered Native Tools ({}):\n{}",
                        turn,
                        LlmSanitizerHelper.maskSensitiveForDisplay(
                                ChatMessage.formatConversation(conversation),
                                context.getSessionData()),
                        availableTools.size(),
                        ToolDefinition.formatTools(availableTools));
            }

            final int turnTimeoutSeconds = AiConfiguration.getInstance().getInt(
                    "neodymium.ai.execution.timeoutSeconds",
                    AiConfiguration.getInstance().getInt("neodymium.ai.execution.timeout", 30));

            final LlmRequest request = new LlmRequest(
                    conversation,
                    availableTools,
                    attachments,
                    ResponseSchema.TEXT,
                    0.0,
                    turnTimeoutSeconds,
                    reasoningEffort
            );

            // Query LLM
            final LlmResponse response;
            try
            {
                response = this.llmCaller.call(request, context);
                recordTurnMetrics(context, response);
                if (response != null && response.tokenUsage() != null)
                {
                    stepCumulativeTokens += response.tokenUsage().totalTokenCount();
                }
            }
            catch (final TokenBudgetExceededException e)
            {
                throw e;
            }
            catch (final Exception e)
            {
                // Stop Criterion 6: Fatal Environment / Abort Failure
                if (e instanceof WebDriverException)
                {
                    throw new ConclusiveFailureException("Fatal environment failure during LLM invocation: " + e.getMessage(), e);
                }
                throw new ConclusiveFailureException("Failed during agent LLM turn: " + e.getMessage(), e);
            }

            final String thought = extractThought(response);
            if (thought != null && !thought.isBlank())
            {
                final String safeThought = LlmSanitizerHelper.maskSensitiveForDisplay(thought, context.getSessionData());
                if (safeThought.contains("\n"))
                {
                    LOGGER.info("💭 Thought:\n{}", indent(safeThought, "   "));
                }
                else
                {
                    LOGGER.info("💭 Thought: {}", safeThought);
                }
            }

            // Extract proposed tool calls (native first, then text JSON fallback)
            List<ToolCall> proposedCalls = null;
            boolean isSingleShotAction = false;
            if (response != null && response.hasToolCalls())
            {
                proposedCalls = response.toolCalls();
            }
            else if (response != null && response.content() != null && !response.content().isBlank())
            {
                final ParsedCallsResult parsed = parseLlmToolCalls(response.content());
                if (parsed != null && parsed.calls() != null && !parsed.calls().isEmpty())
                {
                    proposedCalls = parsed.calls();
                    final String firstParsedTool = proposedCalls.get(0).toolName();
                    isSingleShotAction = parsed.isSingleShotAction()
                            && !"complete_step".equals(firstParsedTool)
                            && !"fail_step".equals(firstParsedTool);
                }
            }

            // Stop Criterion 5: Step Token Budget Enforcement (with 20% grace for completing turns)
            if (effectiveMaxTokens > 0 && stepCumulativeTokens > effectiveMaxTokens)
            {
                final boolean proposesCompletion = isSingleShotAction
                        || (proposedCalls != null && !proposedCalls.isEmpty() && (
                                "complete_step".equals(proposedCalls.get(0).toolName())
                                || "fail_step".equals(proposedCalls.get(0).toolName())
                                || "include".equals(proposedCalls.get(0).toolName())
                                || (proposedCalls.size() == 2 && ("complete_step".equals(proposedCalls.get(1).toolName()) || "fail_step".equals(proposedCalls.get(1).toolName())))
                                || (isCohesiveBatch(proposedCalls) && "complete_step".equals(proposedCalls.get(proposedCalls.size() - 1).toolName()))
                        ));
                final long graceLimit = (long) (effectiveMaxTokens * 1.20);
                if (!proposesCompletion || stepCumulativeTokens > graceLimit)
                {
                    throw new TokenBudgetExceededException(
                            TokenBudgetExceededException.BudgetType.TOTAL,
                            stepCumulativeTokens,
                            effectiveMaxTokens
                    );
                }
                LOGGER.warn("⚠️ Turn #{} exceeded token budget ({} / {} tokens), but proposes step completion. Granting grace completion execution (grace limit: {}).",
                        turn, stepCumulativeTokens, effectiveMaxTokens, graceLimit);
            }

            // If no tool call could be parsed
            if (proposedCalls == null || proposedCalls.isEmpty())
            {
                if (hasUnresolvedAssertion)
                {
                    final String safeAssertionMsg = LlmSanitizerHelper.maskSensitiveForDisplay(
                            lastAssertionFailureMessage, context.getSessionData());
                    LOGGER.info("🛑 Assertion failed and agent concluded failure without tool calls: {}", safeAssertionMsg);
                    if (isAssertionStepContext(step, instruction, rawInstruction, true, hasActionToolFailed))
                    {
                        throw new AssertionError("Cannot complete step: Pending assertion failed: "
                                + safeAssertionMsg);
                    }
                    throw new ConclusiveFailureException("Cannot complete step: Pending assertion failed: "
                            + safeAssertionMsg);
                }

                if (hasActionToolFailed && !isVisual && isInteractiveActionInstruction(rawInstruction, instruction, step))
                {
                    final String detail = (lastActionFailureMessage != null && !lastActionFailureMessage.isBlank())
                            ? lastActionFailureMessage
                            : (response != null && response.content() != null && !response.content().isBlank()
                                    ? response.content().trim()
                                    : "Action failed");
                    final String safeDetail = LlmSanitizerHelper.maskSensitiveForDisplay(detail, context.getSessionData());
                    LOGGER.info("🛑 Action failed and agent concluded failure without tool calls: {}", safeDetail);
                    throw new ConclusiveFailureException("Cannot complete step: Action instruction '" + safeInstruction
                            + "' failed: " + safeDetail);
                }

                final String rawResponseContent = response != null ? response.content() : "empty response";
                LOGGER.warn("LLM turn did not produce a valid tool call: {}",
                        LlmSanitizerHelper.maskSensitiveForDisplay(rawResponseContent, context.getSessionData()));
                if (response != null && response.tokenUsage() != null)
                {
                    final TokenUsage tu = response.tokenUsage();
                    LOGGER.info("📊 Tokens: {} in ({} cached) → {} out (total: {}) | Turn {}",
                            tu.inputTokenCount(), tu.cachedTokenCount(), tu.outputTokenCount(), tu.totalTokenCount(), turn);
                }

                if (invalidResponseCount == 0)
                {
                    invalidResponseCount++;
                    conversation.add(ChatMessage.assistant(response != null && response.content() != null ? response.content() : ""));
                    conversation.add(ChatMessage.user("Your response did not contain a valid tool call. If the step's goal is complete, invoke 'complete_step'. If the target is missing or blocked on screen, invoke 'fail_step'. Otherwise, invoke the next browser tool."));
                    continue;
                }
                else
                {
                    throw new InvalidAgentResponseException(
                            "Agent turn did not produce a valid tool call after warning",
                            LlmSanitizerHelper.maskSensitiveForDisplay(
                                    response != null ? response.content() : "", context.getSessionData()),
                            turn,
                            invalidResponseCount + 1
                    );
                }
            }

            final List<ToolCall> sanitizedCalls = new ArrayList<>();
            final List<Action> proposedActions = new ArrayList<>();
            if (step != null)
            {
                final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
                final SessionData sessionData = context.getSessionData();
                final SanitizationContext stepSanitizationCtx = createStepSanitizationContext(context, step, sessionData);
                for (final ToolCall call : proposedCalls)
                {
                    if (!"complete_step".equals(call.toolName()) && !"fail_step".equals(call.toolName()) && !"screenshot".equals(call.toolName()) && !"browser_take_screenshot".equals(call.toolName()) && !isDiscoveryTool(call.toolName()))
                    {
                        final ToolCall sanitizedCall = sanitizer.sanitizeToolCall(call, sessionData, stepSanitizationCtx);
                        sanitizedCalls.add(sanitizedCall);
                        Action mappedAction = mapToolCallToAction(call);
                        if ((mappedAction.getReasoning() == null || mappedAction.getReasoning().isBlank()) && thought != null && !thought.isBlank())
                        {
                            mappedAction = mappedAction.withReasoning(thought.trim());
                        }
                        final Action canonicalAction = sessionData != null
                            ? sanitizer.sanitize(mappedAction, sessionData, stepSanitizationCtx)
                            : mappedAction;
                        proposedActions.add(canonicalAction);
                    }
                }
                if (thought != null && !thought.isBlank())
                {
                    final String sanitizedThought = sessionData != null
                        ? sanitizer.sanitizeText(thought.trim(), sessionData, stepSanitizationCtx)
                        : thought.trim();
                    if (!step.getReasonings().contains(sanitizedThought))
                    {
                        step.addReasoning(sanitizedThought);
                    }
                    if (!proposedActions.isEmpty()
                            || (response != null && response.hasThinking())
                            || step.getReasoning() == null
                            || step.getReasoning().isBlank())
                    {
                        step.setReasoning(sanitizedThought);
                    }
                }
            }

            InteractiveConsoleListener interactiveListener = null;
            final AiSession activeSession = (AiSession) context.getTransientData().get(ExecutionContext.KEY_SESSION);
            if (activeSession != null && activeSession.getEventBus() != null)
            {
                for (final ExecutionListener listener : activeSession.getEventBus().getListeners())
                {
                    if (listener instanceof InteractiveConsoleListener icl && icl.isInteractive())
                    {
                        interactiveListener = icl;
                        break;
                    }
                }
            }

            final boolean requireConfirmationOnce = Boolean.TRUE.equals(context.getTransientData().remove("KEY_REQUIRE_CONFIRMATION_ONCE"));
            final boolean hasProposedActions = !proposedActions.isEmpty() || !sanitizedCalls.isEmpty();
            if ((hasProposedActions || requireConfirmationOnce) && interactiveListener != null && !interactiveListener.isAutoRun())
            {
                final List<Action> origActions = step != null && step.getActions() != null
                        ? new ArrayList<>(step.getActions())
                        : new ArrayList<>();
                final List<ToolCall> origCalls = step != null && step.getToolCalls() != null
                        ? new ArrayList<>(step.getToolCalls())
                        : new ArrayList<>();
                if (step != null)
                {
                    step.setToolCalls(sanitizedCalls);
                    step.setActions(proposedActions);
                    if (step.hasSubSteps())
                    {
                        partitionToolCallsAndActions(step.getSubSteps(), executedCalls, executedActions, sanitizedCalls, proposedActions, true);
                    }
                }
                String userAction = null;
                final long pauseStart = System.currentTimeMillis();
                try
                {
                    userAction = interactiveListener.pauseBeforeActionExecution(context, step);
                }
                finally
                {
                    final long pauseDuration = Math.max(0L, System.currentTimeMillis() - pauseStart);
                    totalPauseDurationMs += pauseDuration;
                    if (step != null && userAction != null && !("EDIT".equalsIgnoreCase(userAction) || "UPDATE_STEP".equalsIgnoreCase(userAction) || "SAVE_STEP".equalsIgnoreCase(userAction)))
                    {
                        step.setActions(new ArrayList<>(executedActions));
                        step.setToolCalls(new ArrayList<>(executedCalls));
                        if (step.hasSubSteps())
                        {
                            partitionToolCallsAndActions(step.getSubSteps(), executedCalls, executedActions, false);
                        }
                    }
                }
                if ("REWIND".equalsIgnoreCase(userAction))
                {
                    LOGGER.info("   ⏪ Execution rewound to previous step; yielding current step execution");
                    return;
                }
                final boolean isRescheduled = "RESCHEDULE".equalsIgnoreCase(userAction)
                    || Boolean.TRUE.equals(context.getTransientData().remove("KEY_STEP_RESCHEDULED"));
                if (isRescheduled)
                {
                    LOGGER.info("   🔄 Step rescheduled due to newly inserted step; yielding execution to run newly inserted step first");
                    finishLoop(context, executedCalls, "Rescheduled");
                    return;
                }
                if ("SKIP".equalsIgnoreCase(userAction) || (step != null && step.getStatus() == PlaybookStepStatus.SKIPPED))
                {
                    if (step != null && step.getParent() != null)
                    {
                        final String safeParentInstruction = LlmSanitizerHelper.maskSensitiveForDisplay(
                                step.getParent().getInstruction(), context.getSessionData());
                        LOGGER.warn("   ⏭️ Skipping sub-step execution per user request: \"{}\" (Parent include: \"{}\", includeFile={})",
                            safeInstruction, safeParentInstruction, step.getSourceFile());
                    }
                    else
                    {
                        LOGGER.info("   ⏭️ Skipping step execution per user request: \"{}\"", safeInstruction);
                    }
                    if (activeSession != null && activeSession.getEventBus() != null && step != null)
                    {
                        activeSession.getEventBus().dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SKIPPED));
                    }
                    finishLoop(context, executedCalls, "Skipped by user");
                    return;
                }
                if ("ABORT".equalsIgnoreCase(userAction))
                {
                    throw new ConclusiveFailureException("Step execution aborted by user in interactive console.");
                }
                final boolean isExplicitRun = "RUN".equalsIgnoreCase(userAction) || "AUTO".equalsIgnoreCase(userAction) || "CONTINUE".equalsIgnoreCase(userAction) || "RUN_ALL".equalsIgnoreCase(userAction);
                final boolean bindingsEdited = Boolean.TRUE.equals(context.getTransientData().remove("KEY_BINDINGS_EDITED"));
                final boolean isEdit = "EDIT".equalsIgnoreCase(userAction) || "UPDATE_STEP".equalsIgnoreCase(userAction) || "SAVE_STEP".equalsIgnoreCase(userAction);
                if ((isEdit || bindingsEdited) && !isExplicitRun)
                {
                    LOGGER.info("   ✏️ Prompt or test data updated during interactive pause — re-evaluating instruction and re-querying LLM");
                    final String updatedRaw = (step != null && step.getRawInstruction() != null)
                        ? step.getRawInstruction()
                        : (step != null ? step.getInstruction() : null);
                    final String updatedInstruction = (context.getSessionData() != null && updatedRaw != null)
                        ? context.getSessionData().resolveNonSensitiveVariables(updatedRaw)
                        : updatedRaw;
                    final String preparedInstruction = ExecuteActionsStep.prepareInstruction(updatedInstruction);
                    final String editRawInstruction = (updatedRaw != null && updatedRaw.contains("${"))
                        ? updatedRaw
                        : updatedInstruction;
                    final String editPreparedInstruction = (updatedRaw != null && updatedRaw.contains("${"))
                        ? ExecuteActionsStep.prepareInstruction(updatedRaw)
                        : preparedInstruction;
                    context.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", editRawInstruction);
                    context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, editPreparedInstruction);
                    instruction = preparedInstruction;
                    safeInstruction = LlmSanitizerHelper.maskSensitiveForDisplay(instruction, context.getSessionData());
                    rawInstruction = editRawInstruction;

                    if (step != null)
                    {
                        step.setInstruction(editRawInstruction);
                        step.setStatus(PlaybookStepStatus.RUNNING);
                        step.setFailed(false);
                        step.setFailureReason(null);
                        step.setRecordedStatus(null);
                        step.setScreenshotHash(null);
                        step.setNoReplay(true);
                        try
                        {
                            step.getActions().clear();
                        }
                        catch (final UnsupportedOperationException e)
                        {
                            step.setActions(new ArrayList<>());
                        }
                        try
                        {
                            step.getToolCalls().clear();
                        }
                        catch (final UnsupportedOperationException e)
                        {
                            step.setToolCalls(new ArrayList<>());
                        }
                    }
                    context.getTransientData().put(ExecutionContext.KEY_IS_HEALED_STEP, true);
                    context.getTransientData().put("KEY_CURRENT_STEP_NO_REPLAY", true);

                    lastProposedToolWasCompleteStep = false;
                    hasChallengedEmptyOptionalCompleteStep = false;
                    hasAutoEscalatedOnFailStep = false;
                    toolContext.setVariable(NavigationProvenanceInterceptor.KEY_BLOCKED_NAV_ATTEMPTS, 0);
                    hasActionToolFailed = false;
                    lastFailedActionTarget = null;
                    lastActionFailureMessage = null;
                    consecutiveIdenticalCalls = 0;
                    invalidResponseCount = 0;

                    // Prune trailing unfulfilled assistant tool calls message to maintain valid LLM provider conversation schema
                    if (!conversation.isEmpty())
                    {
                        final ChatMessage lastMsg = conversation.get(conversation.size() - 1);
                        if (lastMsg.role() == Role.ASSISTANT && lastMsg.toolCalls() != null && !lastMsg.toolCalls().isEmpty())
                        {
                            conversation.remove(conversation.size() - 1);
                        }
                    }

                    if (executor != null)
                    {
                        try
                        {
                            final boolean isFullPage = (step != null && step.isFullPageVisualStep())
                                || Boolean.TRUE.equals(context.getTransientData().get("KEY_IS_FULL_PAGE_SCREENSHOT"))
                                || activeContextLevel.isFullPageScreenshot();
                            final SutState freshState = executor.captureState(activeContextLevel, isFullPage);
                            context.getTransientData().put(ExecutionContext.KEY_LAST_STATE, freshState);
                            if (freshState.getAttachments() != null && !freshState.getAttachments().isEmpty())
                            {
                                attachments = freshState.getAttachments();
                            }
                        }
                        catch (final Exception e)
                        {
                            LOGGER.debug("Could not refresh SUT state upon step edit: {}", e.getMessage());
                        }
                    }

                    stepTemplateRefs = extractStepTemplateRefs(step, rawInstruction, instruction, displayMilestones, context.getSessionData());
                    final String editDisplayInstruction = editPreparedInstruction;
                    final List<String> editSensitiveRefs = extractVisibleSensitivePlaceholders(
                            editDisplayInstruction, displayMilestones, context.getSessionData());
                    final String editReminder = formatSensitivePlaceholderReminder(editSensitiveRefs);
                    final StringBuilder editMsg = new StringBuilder(editReminder);
                    editMsg.append("Updated Test Instruction:\n").append(editDisplayInstruction);
                    final StringBuilder refreshedVars = new StringBuilder();
                    appendActiveSessionVariablesSection(refreshedVars, context, step, context.getSessionData(), stepTemplateRefs);
                    if (refreshedVars.length() > 0)
                    {
                        editMsg.append("\n\n").append(refreshedVars);
                    }
                    conversation.add(ChatMessage.user(editMsg.toString(), attachments));

                    if (interactiveListener != null && step != null)
                    {
                        interactiveListener.pushCurrentState(context, step);
                    }

                    turn--;
                    continue turnLoop;
                }
            }

            if (isSingleShotAction)
            {
                for (final ToolCall singleShotCall : proposedCalls)
                {
                    logToolCall(singleShotCall, context.getSessionData());
                    final InterceptionVerdict verdict = this.interceptor.intercept(singleShotCall, toolContext);
                    final ToolCall rawEffectiveCall = verdict.getEffectiveCall(singleShotCall);
                    if (!verdict.isAllowed())
                    {
                        final ToolResult rejResult = verdict.rejectionResult();
                        final String feedback = (rejResult != null && rejResult.content() != null && !rejResult.content().isBlank())
                                ? rejResult.content()
                                : verdict.reason();
                        if (verdict.decision() == InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK)
                        {
                            LOGGER.info("⚖️ Guard requested retry with feedback for single-shot action '{}'; falling back to interactive agent loop",
                                    singleShotCall.toolName());
                            conversation.add(ChatMessage.assistant(response != null && response.content() != null ? response.content() : ""));
                            conversation.add(ChatMessage.user("Tool call '" + singleShotCall.toolName() + "' blocked by guard: " + feedback
                                    + "\nRetry the remaining unexecuted part of the step using the available tools."));
                            isSingleShotAction = false;
                            break;
                        }
                        throw new AssertionError("Policy violation: " + LlmSanitizerHelper.maskSensitiveForDisplay(feedback, context.getSessionData()));
                    }
                    final SanitizationContext singleShotSanCtx = createStepSanitizationContext(
                            context, step, context.getSessionData());
                    final Set<String> singleShotRefs = singleShotSanCtx != null && step != null
                            ? singleShotSanCtx.explicitStepVariables()
                            : stepTemplateRefs;
                    final ToolCall effectiveCall = ToolCallVariableResolver.normalizePlaceholders(
                            rawEffectiveCall, context.getSessionData(), singleShotRefs);
                    final Optional<AiTool> toolOpt = resolveTool(context, effectiveCall.toolName());
                    if (toolOpt.isPresent())
                    {
                        final ToolResult result;
                        try
                        {
                            final ToolCall executableCall = ToolCallVariableResolver.resolveVariables(effectiveCall, context.getSessionData());
                            result = toolOpt.get().execute(executableCall, toolContext);
                        }
                        catch (final UnresolvableVariableException e)
                        {
                            handleSingleShotUnresolvableVariable(e, effectiveCall, executedCalls, conversation, response);
                            isSingleShotAction = false;
                            break;
                        }
                        catch (final AssertionError e)
                        {
                            throw sanitizeBaseAssertionError(e, context.getSessionData());
                        }
                        catch (final Exception e)
                        {
                            throw new ConclusiveFailureException(
                                    "Action execution failed: " + LlmSanitizerHelper.maskSensitiveForDisplay(e.getMessage(), context.getSessionData()), e);
                        }
                        if (result != null && result.status() == ToolResult.Status.ERROR)
                        {
                            if (result.content().startsWith("AssertionError"))
                            {
                                throw new AssertionError(LlmSanitizerHelper.maskSensitiveForDisplay(result.content(), context.getSessionData()));
                            }
                            throw new ConclusiveFailureException(
                                    "Action execution failed: " + LlmSanitizerHelper.maskSensitiveForDisplay(result.content(), context.getSessionData()));
                        }
                        ToolCall callToRecord = effectiveCall;
                        if (result != null && result.content() != null && !result.content().isBlank())
                        {
                            try
                            {
                                final JsonNode resJson = MAPPER.readTree(result.content());
                                final ObjectNode updatedArgs = effectiveCall.arguments() instanceof ObjectNode on
                                        ? on.deepCopy()
                                        : MAPPER.createObjectNode();
                                boolean updated = false;
                                if (resJson.hasNonNull("domFeatureVector"))
                                {
                                    updatedArgs.set("domFeatureVector", resJson.path("domFeatureVector"));
                                    updated = true;
                                }
                                if (resJson.path("frame").isTextual() && !resJson.path("frame").asText().isBlank())
                                {
                                    updatedArgs.put("frame", resJson.path("frame").asText().trim());
                                    updated = true;
                                }
                                if (resJson.hasNonNull("target") && resJson.path("target").asText().startsWith("coord:"))
                                {
                                    updatedArgs.put("target", resJson.path("target").asText());
                                    if (resJson.hasNonNull("x"))
                                    {
                                        updatedArgs.put("x", resJson.path("x").asInt());
                                    }
                                    if (resJson.hasNonNull("y"))
                                    {
                                        updatedArgs.put("y", resJson.path("y").asInt());
                                    }
                                    updatedArgs.remove("selector");
                                    updated = true;
                                }
                                if (updated)
                                {
                                    callToRecord = new ToolCall(effectiveCall.callId(), effectiveCall.toolName(), updatedArgs);
                                }
                            }
                            catch (final Exception ignored)
                            {
                            }
                        }
                        final int actionIdx = countNonControlCalls(executedCalls);
                        executedCalls.add(callToRecord);
                        if (!"complete_step".equals(effectiveCall.toolName()) && !"screenshot".equals(effectiveCall.toolName()) && !"browser_take_screenshot".equals(effectiveCall.toolName()))
                        {
                            dispatchActionExecutedEvent(context, callToRecord, thought, actionIdx);
                        }
                    }
                    else if (executor != null)
                    {
                        final ToolCall executableCall;
                        try
                        {
                            executableCall = ToolCallVariableResolver.resolveVariables(effectiveCall, context.getSessionData());
                        }
                        catch (final UnresolvableVariableException e)
                        {
                            handleSingleShotUnresolvableVariable(e, effectiveCall, executedCalls, conversation, response);
                            isSingleShotAction = false;
                            break;
                        }

                        Action mappedAction = mapToolCallToAction(executableCall);
                        if ((mappedAction.getReasoning() == null || mappedAction.getReasoning().isBlank()) && thought != null && !thought.isBlank())
                        {
                            mappedAction = mappedAction.withReasoning(thought.trim());
                        }
                        try
                        {
                            executor.execute(mappedAction);
                        }
                        catch (final AssertionError e)
                        {
                            throw sanitizeBaseAssertionError(e, context.getSessionData());
                        }
                        catch (final Exception e)
                        {
                            throw new ConclusiveFailureException(
                                    "Action execution failed: " + LlmSanitizerHelper.maskSensitiveForDisplay(e.getMessage(), context.getSessionData()), e);
                        }
                        final int actionIdx = countNonControlCalls(executedCalls);
                        executedCalls.add(effectiveCall);
                        dispatchActionExecutedEvent(context, effectiveCall, thought, actionIdx);
                    }
                    else
                    {
                        throw new IllegalArgumentException("Unknown tool: " + effectiveCall.toolName());
                    }
                }
                if (!isSingleShotAction)
                {
                    continue turnLoop;
                }
                final String summary = "Actions completed";
                context.getTransientData().put(KEY_TOOL_LOOP_SUMMARY, summary);
                finishLoop(context, executedCalls, summary);
                LOGGER.info("🎯 Single-shot action goal accomplished (Executed Calls: {})", executedCalls.size());
                LOGGER.info(TURN_DIVIDER);
                break;
            }

            // Cohesive batch execution (form inputs and/or assertions) vs single action handling
            final List<ToolCall> callsToExecute = new ArrayList<>();
            final ToolCall coProposedComplete;

            final boolean allCohesiveBatch = isCohesiveBatch(proposedCalls);
            if (allCohesiveBatch)
            {
                final ToolCall last = proposedCalls.get(proposedCalls.size() - 1);
                if ("complete_step".equals(last.toolName()))
                {
                    coProposedComplete = last;
                    callsToExecute.addAll(proposedCalls.subList(0, proposedCalls.size() - 1));
                }
                else
                {
                    coProposedComplete = null;
                    callsToExecute.addAll(proposedCalls);
                }
            }
            else
            {
                final ToolCall firstProposed = proposedCalls.get(0);
                final ToolCall proposedCall = ("complete_step".equals(firstProposed.toolName())
                        && proposedCalls.size() > 1
                        && "fail_step".equals(proposedCalls.get(1).toolName()))
                        ? proposedCalls.get(1)
                        : firstProposed;
                callsToExecute.add(proposedCall);
                coProposedComplete = (!"fail_step".equals(proposedCall.toolName())
                        && proposedCalls.size() > 1
                        && "complete_step".equals(proposedCalls.get(1).toolName()))
                        ? proposedCalls.get(1)
                        : null;
                if (proposedCalls.size() > 1 && coProposedComplete == null)
                {
                    LOGGER.warn("⚠️ Model proposed {} tool calls in turn #{}. Executing first call '{}' and discarding remaining {} calls to prevent stale DOM errors.",
                            proposedCalls.size(), turn, proposedCall.toolName(), proposedCalls.size() - 1);
                }
            }

            // Append assistant response to multi-turn conversation
            conversation.add(ChatMessage.assistant(
                    response.content() != null ? response.content() : "",
                    callsToExecute
            ));

            ToolCall lastEffectiveCall = null;
            ToolResult lastResult = null;
            boolean batchInterrupted = false;
            int executedInBatchCount = 0;
            boolean turnHadMutatingAction = false;

            for (final ToolCall currentCall : callsToExecute)
            {
                executedInBatchCount++;
                logToolCall(currentCall, context.getSessionData());

                // Stop Criterion 3: Thrashing / Stagnation Breaker (3 consecutive identical calls, including complete_step)
                if (currentCall.toolName().equals(lastToolName) && currentCall.arguments().equals(lastArguments))
                {
                    consecutiveIdenticalCalls++;
                    if (consecutiveIdenticalCalls >= 3)
                    {
                        throw new AgentThrashingException(
                                currentCall.toolName(),
                                redactSensitiveArgsForLog(currentCall.arguments()),
                                consecutiveIdenticalCalls);
                    }
                }
                else
                {
                    lastToolName = currentCall.toolName();
                    lastArguments = currentCall.arguments();
                    consecutiveIdenticalCalls = 1;
                }

                // If complete_step called -> Stop Criterion 1: Goal Accomplished
                if ("complete_step".equals(currentCall.toolName()))
                {
                    if (hasUnresolvedAssertion)
                    {
                        final String safeAssertionMsg = LlmSanitizerHelper.maskSensitiveForDisplay(
                                lastAssertionFailureMessage, context.getSessionData());
                        if (!lastProposedToolWasCompleteStep)
                        {
                            lastProposedToolWasCompleteStep = true;
                            final String rejectMsg = "Cannot complete step yet: A pending assertion failed: "
                                    + safeAssertionMsg
                                    + ". You must successfully verify the assertion or find the correct element before calling complete_step.";
                            LOGGER.warn("Rejecting complete_step: pending assertion failed: {}", safeAssertionMsg);
                            conversation.add(ChatMessage.tool(currentCall.callId(), currentCall.toolName(), rejectMsg));
                            continue turnLoop;
                        }
                        throw new ConclusiveFailureException("Cannot complete step: Pending assertion failed: "
                                + safeAssertionMsg);
                    }

                    if (!isVisual && isInteractiveActionInstruction(rawInstruction, instruction, step)
                            && hasActionToolFailed)
                    {
                        final String safeActionMsg = LlmSanitizerHelper.maskSensitiveForDisplay(
                                lastActionFailureMessage, context.getSessionData());
                        throw new ConclusiveFailureException("Cannot complete step: Action instruction '" + safeInstruction
                                + "' failed: " + safeActionMsg);
                    }

                    if (isOptional && !isVisual && executedActions.isEmpty())
                    {
                        if (!hasChallengedEmptyOptionalCompleteStep)
                        {
                            hasChallengedEmptyOptionalCompleteStep = true;
                            lastProposedToolWasCompleteStep = true;
                            final String milestonesNote = (displayMilestones != null && !displayMilestones.isEmpty())
                                    ? " Pending milestones: " + displayMilestones + "."
                                    : "";
                            final String rejectMsg = "Cannot complete step yet: no action or assertion has been executed for this step."
                                    + milestonesNote + " "
                                    + "If the target element is missing, unavailable, or cannot be verified, you MUST invoke 'fail_step' "
                                    + "(do NOT call 'complete_step' to skip an optional or missing target—the runner handles (optional) soft failures). "
                                    + "Only invoke 'complete_step' again if this instruction contains an explicit conditional clause whose condition evaluated to false with no else branch.";
                            LOGGER.warn("Rejecting premature complete_step on optional step '{}' with 0 executed actions.", safeInstruction);
                            if (effectiveMaxTokens > 0 && stepCumulativeTokens > effectiveMaxTokens)
                            {
                                throw new TokenBudgetExceededException(
                                        TokenBudgetExceededException.BudgetType.TOTAL,
                                        stepCumulativeTokens,
                                        effectiveMaxTokens
                                );
                            }
                            conversation.add(ChatMessage.tool(currentCall.callId(), currentCall.toolName(), rejectMsg));
                            continue turnLoop;
                        }
                        LOGGER.info("Accepting confirmed complete_step on optional step '{}' with 0 executed actions (explicit conditional skip).",
                                safeInstruction);
                    }

                    if (displayMilestones != null && !displayMilestones.isEmpty() && executedCalls.size() < displayMilestones.size())
                    {
                        if (!lastProposedToolWasCompleteStep)
                        {
                            lastProposedToolWasCompleteStep = true;
                            final String rejectMsg = "Cannot complete step yet: this compound instruction has "
                                    + displayMilestones.size() + " milestones: " + displayMilestones
                                    + ", but only " + executedCalls.size() + " tool call(s) have been executed so far. "
                                    + "Please execute tool calls to complete the remaining milestones before calling complete_step. "
                                    + "(If all milestones have genuinely been achieved already, invoke complete_step again to confirm.)";
                            LOGGER.warn("Rejecting premature complete_step: compound instruction has {} milestones but only {} tool calls executed.",
                                    milestones.size(), executedCalls.size());
                            if (effectiveMaxTokens > 0 && stepCumulativeTokens > effectiveMaxTokens)
                            {
                                throw new TokenBudgetExceededException(
                                        TokenBudgetExceededException.BudgetType.TOTAL,
                                        stepCumulativeTokens,
                                        effectiveMaxTokens
                                );
                            }
                            conversation.add(ChatMessage.tool(currentCall.callId(), currentCall.toolName(), rejectMsg));
                            continue turnLoop;
                        }
                        LOGGER.info("Accepting confirmed complete_step despite executed calls ({}) < milestones ({})",
                                executedCalls.size(), milestones.size());
                    }

                    final String summary = currentCall.arguments() != null && currentCall.arguments().hasNonNull("summary") && !currentCall.arguments().path("summary").asText().isBlank()
                            ? currentCall.arguments().path("summary").asText().trim()
                            : null;
                    if (summary != null)
                    {
                        context.getTransientData().put(KEY_TOOL_LOOP_SUMMARY, summary);
                    }
                    finishLoop(context, executedCalls, summary);
                    final String safeSummary = summary != null
                            ? LlmSanitizerHelper.maskSensitiveForDisplay(summary, context.getSessionData())
                            : "Goal completed";
                    LOGGER.info("🎯 Goal Accomplished: {} (Turns: {}, Executed Calls: {})", safeSummary, turn, executedCalls.size());
                    if (response != null && response.tokenUsage() != null)
                    {
                        final TokenUsage tu = response.tokenUsage();
                        LOGGER.info("📊 Tokens: {} in ({} cached) → {} out (total: {}) | Turn {}",
                                tu.inputTokenCount(), tu.cachedTokenCount(), tu.outputTokenCount(), tu.totalTokenCount(), turn);
                    }
                    LOGGER.info(TURN_DIVIDER);
                    break turnLoop;
                }

                // If fail_step called -> Stop Criterion: Clean QA Failure (with 1-time RICH auto-escalation below RICH)
                if ("fail_step".equals(currentCall.toolName()))
                {
                    lastProposedToolWasCompleteStep = false;
                    final boolean belowRichDom = activeContextLevel != ContextLevel.RICH
                            && activeContextLevel != ContextLevel.VISUAL_RICH;
                    if (!hasAutoEscalatedOnFailStep
                            && executor != null
                            && !isVisualAssertion
                            && belowRichDom
                            && executedCalls.isEmpty()
                            && !hasActionToolFailed
                            && !hasUnresolvedAssertion)
                    {
                        hasAutoEscalatedOnFailStep = true;
                        activeContextLevel = activeContextLevel.includesScreenshot()
                                ? ContextLevel.VISUAL_RICH
                                : ContextLevel.RICH;
                        context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, activeContextLevel);
                        final String escalateJson = "{\"status\":\"ESCALATED\",\"contextLevel\":\""
                                + activeContextLevel.name()
                                + "\",\"message\":\"Escalated DOM context to "
                                + activeContextLevel.name()
                                + " because partial DOM filtering may omit non-semantic elements. Inspect the full DOM attached next; if the target is still missing or blocked, invoke fail_step again.\"}";
                        lastEffectiveCall = currentCall;
                        lastResult = new ToolResult(
                                currentCall.callId(),
                                ToolResult.Status.SUCCESS,
                                escalateJson,
                                Map.of("requestedContextLevel", activeContextLevel.name()),
                                Collections.emptyMap());
                        conversation.add(ChatMessage.tool(currentCall.callId(), currentCall.toolName(), escalateJson));
                        logToolResult(currentCall.toolName(), escalateJson);
                        LOGGER.info("🔍 fail_step proposed below RICH with 0 prior tools; auto-escalating context to {} for verification turn",
                                activeContextLevel);
                        break;
                    }

                    final String rawReason = extractFailStepReason(currentCall.arguments(), thought);
                    final SessionData sessionData = context.getSessionData();
                    final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
                    final SanitizationContext stepSanitizationCtx = createStepSanitizationContext(context, step, sessionData);
                    final String sanitizedReason = sessionData != null
                            ? sanitizer.sanitizeText(rawReason, sessionData, stepSanitizationCtx)
                            : rawReason;

                    if (step != null)
                    {
                        step.setReasoning(sanitizedReason);
                        if (!step.getReasonings().contains(sanitizedReason))
                        {
                            step.addReasoning(sanitizedReason);
                        }
                    }
                    finalizeStepExecution(context, executedCalls, sanitizedReason);

                    // Ensure a failure screenshot is captured when failing on a text-only DOM turn (including optional/bug steps)
                    if (!activeContextLevel.includesScreenshot() && executor != null)
                    {
                        try
                        {
                            final SutState failureVisualState = executor.captureState(ContextLevel.VISUAL, false);
                            if (failureVisualState != null)
                            {
                                context.getTransientData().put(ExecutionContext.KEY_LAST_STATE, failureVisualState);
                                final AiSession failSession = (AiSession) context.getTransientData().get(ExecutionContext.KEY_SESSION);
                                if (failSession != null
                                        && failSession.getEventBus() != null
                                        && failureVisualState.getAttachments() != null
                                        && !failureVisualState.getAttachments().isEmpty())
                                {
                                    failSession.getEventBus().dispatch(new StateCapturedEvent(failureVisualState));
                                }
                            }
                        }
                        catch (final Exception ignored)
                        {
                        }
                    }

                    LOGGER.error("🛑 Step failed via fail_step: {}", sanitizedReason);
                    if (isAssertionStepContext(step, instruction, rawInstruction, hasUnresolvedAssertion, hasActionToolFailed))
                    {
                        throw new AssertionError("Step failed: " + sanitizedReason);
                    }
                    throw new ConclusiveFailureException("Step failed: " + sanitizedReason);
                }

                lastProposedToolWasCompleteStep = false;

                // Pre-invocation Guard (Quality Judge & Journey Fidelity)
                final InterceptionVerdict verdict = this.interceptor.intercept(currentCall, toolContext);
                final ToolCall rawEffectiveCall = verdict.getEffectiveCall(currentCall);
                final ToolCall effectiveCall;
                final ToolResult result;
                if (!verdict.isAllowed())
                {
                    effectiveCall = rawEffectiveCall;
                    lastEffectiveCall = effectiveCall;
                    if (verdict.decision() == InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK)
                    {
                        result = verdict.rejectionResult() != null
                                ? verdict.rejectionResult()
                                : ToolResult.error(currentCall.callId(), verdict.reason());
                        LOGGER.warn("⚠️ Guard advised retry with feedback for tool {}: {}",
                                currentCall.toolName(),
                                LlmSanitizerHelper.maskSensitiveForDisplay(result.content(), context.getSessionData()));
                    }
                    else
                    {
                        final ToolResult rejResult = verdict.rejectionResult();
                        final String rejContent = rejResult != null ? rejResult.content() : verdict.reason();
                        final String safeRejContent = LlmSanitizerHelper.maskSensitiveForDisplay(rejContent, context.getSessionData());
                        LOGGER.error("❌ Guard rejected tool call {} due to policy violation: {}",
                                currentCall.toolName(), safeRejContent);
                        throw new AssertionError("Policy violation: " + safeRejContent);
                    }
                }
                else
                {
                    final SanitizationContext turnSanCtx = createStepSanitizationContext(
                            context, step, context.getSessionData());
                    final Set<String> turnRefs = turnSanCtx != null && step != null
                            ? turnSanCtx.explicitStepVariables()
                            : stepTemplateRefs;
                    effectiveCall = ToolCallVariableResolver.normalizePlaceholders(
                            rawEffectiveCall, context.getSessionData(), turnRefs);
                    lastEffectiveCall = effectiveCall;
                    if (isVisualAssertion && !hasInteractive && ("scroll".equals(effectiveCall.toolName()) || "browser_scroll".equals(effectiveCall.toolName())))
                    {
                        visualScrollCount++;
                        if (visualScrollCount > 3)
                        {
                            throw new ConclusiveFailureException(String.format(
                                    "Visual verification exceeded maximum scroll repositioning attempts (%d). Target visual condition could not be brought into view.",
                                    visualScrollCount - 1));
                        }
                    }

                    // Execute the tool
                    ToolResult toolExecResult;
                    try
                    {
                        final AiTool tool = resolveTool(context, effectiveCall.toolName())
                                .orElseThrow(() -> new IllegalArgumentException("Unknown tool: " + effectiveCall.toolName()));
                        final ToolCall executableCall = ToolCallVariableResolver.resolveVariables(effectiveCall, context.getSessionData());
                        toolExecResult = tool.execute(executableCall, toolContext);
                    }
                    catch (final AssertionError e)
                    {
                        final boolean isMissingElement = isElementNotFoundFailure(e);
                        final String safeMsg = LlmSanitizerHelper.maskSensitiveForDisplay(e.getMessage(), context.getSessionData());
                        if (isAssertionTool(effectiveCall.toolName()))
                        {
                            if (isMissingElement && !domAttachedToCurrentTurn)
                            {
                                LOGGER.warn("⚠️ Assertion tool '{}' failed with missing element on omitted-DOM turn. Converting to tool error for JIT DOM recovery: {}",
                                        effectiveCall.toolName(), safeMsg);
                                toolExecResult = ToolResult.error(effectiveCall.callId(),
                                        "Target element not found: " + safeMsg + ". Prior DOM snapshot was omitted; refreshing ground-truth DOM for inspection.");
                                if (activeContextLevel.escalate() != null)
                                {
                                    activeContextLevel = activeContextLevel.escalate();
                                    context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, activeContextLevel);
                                    LOGGER.warn("⚠️ Tool execution failed; escalating active context depth to: {}", activeContextLevel);
                                }
                            }
                            else
                            {
                                // Stop Criterion 2: Immediate fail on real defects or when DOM was present!
                                LOGGER.error("❌ Stop Criterion 2 triggered: Assertion failure: {}", safeMsg);
                                recordAssertionFailureAndDispatch(effectiveCall, thought, step, context, executedCalls, executedActions);
                                throw sanitizeBaseAssertionError(e, context.getSessionData());
                            }
                        }
                        else
                        {
                            LOGGER.warn("Tool execution failed in '{}': {}", effectiveCall.toolName(), safeMsg);
                            toolExecResult = ToolResult.error(effectiveCall.callId(), "Tool failed with error: " + safeMsg);
                            if (activeContextLevel.escalate() != null)
                            {
                                activeContextLevel = activeContextLevel.escalate();
                                context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, activeContextLevel);
                                LOGGER.warn("⚠️ Tool execution failed; escalating active context depth to: {}", activeContextLevel);
                            }
                        }
                    }
                    catch (final JavascriptException | InvalidSelectorException | InvalidElementStateException e)
                    {
                        final String safeMsg = LlmSanitizerHelper.maskSensitiveForDisplay(e.getMessage(), context.getSessionData());
                        LOGGER.warn("Tool syntax error in '{}': {}", effectiveCall.toolName(), safeMsg);
                        toolExecResult = ToolResult.error(effectiveCall.callId(), "Tool failed with syntax error: " + safeMsg);
                        if (activeContextLevel.escalate() != null)
                        {
                            activeContextLevel = activeContextLevel.escalate();
                            context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, activeContextLevel);
                            LOGGER.warn("⚠️ Tool syntax error; escalating active context depth to: {}", activeContextLevel);
                        }
                    }
                    catch (final NoSuchFrameException | NoSuchWindowException e)
                    {
                        final String safeMsg = LlmSanitizerHelper.maskSensitiveForDisplay(e.getMessage(), context.getSessionData());
                        if (hasFatalSessionCause(e))
                        {
                            LOGGER.error("💀 Stop Criterion 6 triggered: Fatal environment failure: {}", safeMsg);
                            throw new ConclusiveFailureException("Fatal environment failure: " + safeMsg, e);
                        }

                        if (e instanceof NoSuchWindowException)
                        {
                            if (WebDriverRunner.hasWebDriverStarted() && !recoverOpenWindow(WebDriverRunner.getWebDriver()))
                            {
                                LOGGER.error("💀 Stop Criterion 6 triggered: Fatal environment failure (no remaining open browser windows): {}", safeMsg);
                                throw new ConclusiveFailureException("Fatal environment failure: " + safeMsg, e);
                            }
                            LOGGER.warn("Tool window/tab error in '{}': {}", effectiveCall.toolName(), safeMsg);
                            toolExecResult = ToolResult.error(effectiveCall.callId(),
                                    "Window/tab error: " + safeMsg + ". The target window or tab is no longer available; re-inspect the active page state before retrying.");
                        }
                        else
                        {
                            LOGGER.warn("Tool frame error in '{}': {}", effectiveCall.toolName(), safeMsg);
                            toolExecResult = ToolResult.error(effectiveCall.callId(),
                                    "Frame error: " + safeMsg + ". Ensure frameSelector targets an actual <iframe> or <frame> element (not a wrapper container like <div> or <span>), or omit frameSelector if the element is in the main document.");
                        }

                        if (activeContextLevel.escalate() != null)
                        {
                            activeContextLevel = activeContextLevel.escalate();
                            context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, activeContextLevel);
                            LOGGER.warn("⚠️ Tool frame/window error; escalating active context depth to: {}", activeContextLevel);
                        }
                    }
                    catch (final WebDriverException e)
                    {
                        // Stop Criterion 6: Fatal Environment Failure
                        final String safeMsg = LlmSanitizerHelper.maskSensitiveForDisplay(e.getMessage(), context.getSessionData());
                        LOGGER.error("💀 Stop Criterion 6 triggered: Fatal environment failure: {}", safeMsg);
                        throw new ConclusiveFailureException("Fatal environment failure: " + safeMsg, e);
                    }
                    catch (final Throwable e)
                    {
                        if (e instanceof VirtualMachineError vme)
                        {
                            throw vme;
                        }
                        if (e instanceof ConclusiveFailureException cfe)
                        {
                            throw cfe;
                        }
                        if (e instanceof TokenBudgetExceededException tbe)
                        {
                            throw tbe;
                        }

                        final Throwable root = ExceptionUtils.getRootCause(e);
                        final Throwable effectiveRoot = root != null ? root : e;
                        if (effectiveRoot instanceof VirtualMachineError vme)
                        {
                            throw vme;
                        }

                        if (effectiveRoot instanceof AssertionError ae)
                        {
                            final boolean isMissingElement = isElementNotFoundFailure(ae);
                            final String safeMsg = LlmSanitizerHelper.maskSensitiveForDisplay(ae.getMessage(), context.getSessionData());
                            if (isAssertionTool(effectiveCall.toolName()))
                            {
                                if (isMissingElement && !domAttachedToCurrentTurn)
                                {
                                    LOGGER.warn("⚠️ Assertion tool '{}' failed with root missing element on omitted-DOM turn. Converting to tool error for JIT DOM recovery: {}",
                                            effectiveCall.toolName(), safeMsg);
                                    toolExecResult = ToolResult.error(effectiveCall.callId(),
                                            "Target element not found: " + safeMsg + ". Prior DOM snapshot was omitted; refreshing ground-truth DOM for inspection.");
                                    if (activeContextLevel.escalate() != null)
                                    {
                                        activeContextLevel = activeContextLevel.escalate();
                                        context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, activeContextLevel);
                                        LOGGER.warn("⚠️ Tool execution failed; escalating active context depth to: {}", activeContextLevel);
                                    }
                                }
                                else
                                {
                                    LOGGER.error("❌ Stop Criterion 2 triggered: Root assertion failure: {}", safeMsg);
                                    recordAssertionFailureAndDispatch(effectiveCall, thought, step, context, executedCalls, executedActions);
                                    throw sanitizeBaseAssertionError(ae, context.getSessionData());
                                }
                            }
                            else
                            {
                                LOGGER.warn("Tool execution failed in '{}': {}", effectiveCall.toolName(), safeMsg);
                                toolExecResult = ToolResult.error(effectiveCall.callId(), "Tool failed with error: " + safeMsg);
                                if (activeContextLevel.escalate() != null)
                                {
                                    activeContextLevel = activeContextLevel.escalate();
                                    context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, activeContextLevel);
                                    LOGGER.warn("⚠️ Tool execution failed; escalating active context depth to: {}", activeContextLevel);
                                }
                            }
                        }
                        else
                        {
                            final String errorMsg = formatThrowableError(e, effectiveRoot);
                            final String safeErrorMsg = LlmSanitizerHelper.maskSensitiveForDisplay(errorMsg, context.getSessionData());
                            if (!Objects.equals(safeErrorMsg, errorMsg))
                            {
                                LOGGER.warn("Unexpected exception executing tool '{}': {}", effectiveCall.toolName(), safeErrorMsg);
                            }
                            else
                            {
                                LOGGER.warn("Unexpected exception executing tool '{}': {}", effectiveCall.toolName(), safeErrorMsg, e);
                            }
                            toolExecResult = ToolResult.error(effectiveCall.callId(), "Tool error: " + safeErrorMsg);
                        }
                    }
                    result = toolExecResult;
                }

                lastResult = result;

                if (isMutatingTool(effectiveCall.toolName()))
                {
                    turnHadMutatingAction = true;
                    final String callSelector = effectiveCall.arguments() != null
                            ? (effectiveCall.arguments().hasNonNull("selector") && !effectiveCall.arguments().path("selector").asText().isBlank()
                                    ? effectiveCall.arguments().path("selector").asText()
                                    : (effectiveCall.arguments().hasNonNull("text") && !effectiveCall.arguments().path("text").asText().isBlank()
                                            ? effectiveCall.arguments().path("text").asText()
                                            : (effectiveCall.arguments().hasNonNull("target") && !effectiveCall.arguments().path("target").asText().isBlank()
                                                    ? effectiveCall.arguments().path("target").asText()
                                                    : null)))
                            : null;
                    if (result != null && result.status() == ToolResult.Status.SUCCESS)
                    {
                        if (lastFailedActionTarget == null || matchesTarget(instruction, lastFailedActionTarget, callSelector))
                        {
                            hasActionToolFailed = false;
                            lastActionFailureMessage = null;
                            lastFailedActionTarget = null;
                        }
                        else
                        {
                            LOGGER.warn("Mutating tool '{}' on '{}' succeeded, but cannot satisfy step targeting '{}'",
                                    effectiveCall.toolName(), callSelector, lastFailedActionTarget);
                        }
                    }
                    else
                    {
                        hasActionToolFailed = true;
                        lastActionFailureMessage = result != null ? result.content() : "Action failed";
                        if (callSelector != null && !callSelector.isBlank())
                        {
                            lastFailedActionTarget = callSelector.trim();
                        }
                    }
                }

                if (isAssertionTool(effectiveCall.toolName()))
                {
                    if (result != null && result.status() == ToolResult.Status.SUCCESS)
                    {
                        hasUnresolvedAssertion = false;
                        lastAssertionFailureMessage = null;
                    }
                    else
                    {
                        hasUnresolvedAssertion = true;
                        lastAssertionFailureMessage = result != null ? result.content() : "Assertion failed";
                    }
                }

                if (result != null && result.variables().containsKey("requestedContextLevel"))
                {
                    final String reqLevel = (String) result.variables().get("requestedContextLevel");
                    try
                    {
                        final ContextLevel targetLevel = ContextLevel.valueOf(reqLevel);
                        if (isVisualAssertion && !hasInteractive && !targetLevel.includesScreenshot())
                        {
                            LOGGER.warn("⚠️ Refusing context level escalation to '{}' for pure visual assertion step", targetLevel);
                        }
                        else
                        {
                            activeContextLevel = targetLevel;
                            context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, activeContextLevel);
                            LOGGER.info("🔄 Active context level updated to '{}' via tool request", activeContextLevel);
                        }
                    }
                    catch (final Exception ignored)
                    {
                    }
                }

                if (result != null && result.status() == ToolResult.Status.SUCCESS)
                {
                    ToolCall callToRecord = effectiveCall;
                    if (result.content() != null && !result.content().isBlank())
                    {
                        try
                        {
                            final JsonNode resJson = MAPPER.readTree(result.content());
                            final ObjectNode updatedArgs = effectiveCall.arguments() instanceof ObjectNode on
                                    ? on.deepCopy()
                                    : MAPPER.createObjectNode();
                            boolean updated = false;
                            if (resJson.hasNonNull("domFeatureVector"))
                            {
                                updatedArgs.set("domFeatureVector", resJson.path("domFeatureVector"));
                                updated = true;
                            }
                            if (resJson.hasNonNull("target"))
                            {
                                final String resolvedTarget = resJson.path("target").asText();
                                final String origSelector = updatedArgs.path("selector").asText("");
                                final String origTarget = updatedArgs.path("target").asText("");
                                final boolean wasMarker = origSelector.startsWith("marker:")
                                        || origSelector.startsWith("badge:")
                                        || origTarget.startsWith("marker:")
                                        || origTarget.startsWith("badge:");
                                if (resolvedTarget.startsWith("coord:"))
                                {
                                    updatedArgs.put("target", resolvedTarget);
                                    if (resJson.hasNonNull("x"))
                                    {
                                        updatedArgs.put("x", resJson.path("x").asInt());
                                    }
                                    if (resJson.hasNonNull("y"))
                                    {
                                        updatedArgs.put("y", resJson.path("y").asInt());
                                    }
                                    if (resJson.hasNonNull("selector"))
                                    {
                                        updatedArgs.put("selector", resJson.path("selector").asText());
                                    }
                                    else
                                    {
                                        updatedArgs.remove("selector");
                                    }
                                    updated = true;
                                }
                                else if (wasMarker && !resolvedTarget.startsWith("marker:") && !resolvedTarget.startsWith("badge:"))
                                {
                                    updatedArgs.put("target", resolvedTarget);
                                    updatedArgs.put("selector", resolvedTarget);
                                    updated = true;
                                }
                            }
                            if (resJson.path("frame").isTextual() && !resJson.path("frame").asText().isBlank())
                            {
                                updatedArgs.put("frame", resJson.path("frame").asText().trim());
                                updated = true;
                            }
                            if (updated)
                            {
                                callToRecord = new ToolCall(effectiveCall.callId(), effectiveCall.toolName(), updatedArgs);
                            }
                        }
                        catch (final Exception ignored)
                        {
                        }
                    }
                    executedCalls.add(callToRecord);
                    if ("navigate".equals(effectiveCall.toolName()) || "browser_navigate".equals(effectiveCall.toolName()))
                    {
                        previousElementSignatures.clear();
                    }
                    if (!"complete_step".equals(effectiveCall.toolName()) && !"fail_step".equals(effectiveCall.toolName()) && !"screenshot".equals(effectiveCall.toolName()) && !"browser_take_screenshot".equals(effectiveCall.toolName()) && !isDiscoveryTool(effectiveCall.toolName()))
                    {
                        final List<Action> existingStepActions = step != null ? step.getActions() : null;
                        final int actionIdx = executedActions.size();
                        final boolean healedStep = isHealedStep(context);
                        final Action canonicalAction = buildCanonicalAction(callToRecord, thought, context, healedStep, existingStepActions, actionIdx);
                        executedActions.add(canonicalAction);
                        if (step != null)
                        {
                            step.setToolCalls(new ArrayList<>(executedCalls));
                            step.setActions(new ArrayList<>(executedActions));
                            if (step.hasSubSteps())
                            {
                                partitionToolCallsAndActions(step.getSubSteps(), executedCalls, executedActions, false);
                            }
                        }
                        final AiSession session = (AiSession) context.getTransientData().get(ExecutionContext.KEY_SESSION);
                        if (session != null && session.getEventBus() != null)
                        {
                            final Action resolvedAction = buildResolvedAction(callToRecord, canonicalAction, context, healedStep, existingStepActions, actionIdx);
                            session.getEventBus().dispatch(new ActionExecutedEvent(canonicalAction, resolvedAction, true, null, healedStep));
                        }
                    }
                    if ("screenshot".equals(effectiveCall.toolName()) || "browser_take_screenshot".equals(effectiveCall.toolName()))
                    {
                        final Object base64Obj = result.variables().get("screenshotBase64");
                        if (base64Obj != null)
                        {
                            final String base64 = String.valueOf(base64Obj);
                            final String rawBase64 = base64.startsWith("data:") ? base64.substring(base64.indexOf(',') + 1) : base64;
                            final List<SutAttachment> newAttachments = List.of(new SutAttachment("image/png", "screenshot", rawBase64));
                            pendingVisualAttachments = newAttachments;
                            activeContextLevel = activeContextLevel == ContextLevel.RICH ? ContextLevel.VISUAL_RICH : ContextLevel.VISUAL_LEAN;
                            context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, activeContextLevel);

                            final AiSession session = (AiSession) context.getTransientData().get(ExecutionContext.KEY_SESSION);
                            if (session != null && session.getEventBus() != null)
                            {
                                final SutState screenshotState = new BrowserSutState("Screenshot", newAttachments, "screenshot");
                                session.getEventBus().dispatch(new StateCapturedEvent(screenshotState));
                            }
                        }
                    }
                    else if ("inspect_visual".equals(effectiveCall.toolName()) || "browser_inspect_visual".equals(effectiveCall.toolName()))
                    {
                        final Object base64Obj = result.variables().get("cropBase64");
                        if (base64Obj != null)
                        {
                            final String base64 = String.valueOf(base64Obj);
                            final String rawBase64 = base64.startsWith("data:") ? base64.substring(base64.indexOf(',') + 1) : base64;
                            final String selector = String.valueOf(result.variables().getOrDefault("cropSelector", "element"));
                            final Object widthObj = result.variables().get("cropWidth");
                            final Object heightObj = result.variables().get("cropHeight");
                            final List<SutAttachment> cropAttachments = List.of(new SutAttachment("image/png", "crop_" + selector, rawBase64));
                            pendingVisualAttachments = cropAttachments;
                            activeContextLevel = activeContextLevel == ContextLevel.RICH ? ContextLevel.VISUAL_RICH : ContextLevel.VISUAL_LEAN;
                            context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, activeContextLevel);

                            final StringBuilder note = new StringBuilder();
                            note.append("Visual crop of element `").append(selector).append("`");
                            if (widthObj != null && heightObj != null)
                            {
                                note.append(" (dimensions: ").append(widthObj).append("x").append(heightObj).append("px)");
                            }
                            note.append(" is attached to this turn. Inspect the visual content to determine target coordinates or verify visual state. ");
                            note.append("To click inside this element, use `click` with `selector`: \"")
                                    .append(selector)
                                    .append("\" and relative `x`, `y` coordinates within the element.");
                            pendingVisualNote = note.toString();

                            final AiSession session = (AiSession) context.getTransientData().get(ExecutionContext.KEY_SESSION);
                            if (session != null && session.getEventBus() != null)
                            {
                                final SutState cropState = new BrowserSutState("Visual Crop: " + selector, cropAttachments, "crop");
                                session.getEventBus().dispatch(new StateCapturedEvent(cropState));
                            }
                        }
                    }
                    else if ("mark_elements".equals(effectiveCall.toolName()) || "browser_mark_elements".equals(effectiveCall.toolName()))
                    {
                        final Object base64Obj = result.variables().get("screenshotBase64");
                        if (base64Obj != null)
                        {
                            final String base64 = String.valueOf(base64Obj);
                            final String rawBase64 = base64.startsWith("data:") ? base64.substring(base64.indexOf(',') + 1) : base64;
                            final int markedCount = result.variables().containsKey("markedCount")
                                    ? ((Number) result.variables().get("markedCount")).intValue()
                                    : 0;
                            final List<SutAttachment> markAttachments = List.of(new SutAttachment("image/png", "marked_screenshot", rawBase64));
                            pendingVisualAttachments = markAttachments;
                            activeContextLevel = activeContextLevel == ContextLevel.RICH ? ContextLevel.VISUAL_RICH : ContextLevel.VISUAL_LEAN;
                            context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, activeContextLevel);

                            final PlaybookStep currentPbStep = (PlaybookStep) context.getTransientData().get(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP);
                            if (currentPbStep != null)
                            {
                                currentPbStep.setMarker(true);
                            }

                            pendingVisualNote = "Visual markers [1.." + markedCount + "] are active on screen. "
                                    + "A marked screenshot is attached. Target the intended element using its marker index (e.g. click(target: \"marker:3\")).";

                            final AiSession session = (AiSession) context.getTransientData().get(ExecutionContext.KEY_SESSION);
                            if (session != null && session.getEventBus() != null)
                            {
                                final SutState markedState = new BrowserSutState("Visual Markers (" + markedCount + " elements marked)", markAttachments, "screenshot");
                                session.getEventBus().dispatch(new StateCapturedEvent(markedState));
                            }
                        }
                    }
                }

                // Check if tool result content signals an assertion failure
                if (result != null && result.status() == ToolResult.Status.ERROR && result.content().startsWith("AssertionError"))
                {
                    throw new AssertionError(LlmSanitizerHelper.maskSensitiveForDisplay(result.content(), context.getSessionData()));
                }

                if (isAssertionTool(effectiveCall.toolName()))
                {
                    if (result != null && result.status() == ToolResult.Status.SUCCESS)
                    {
                        hasUnresolvedAssertion = false;
                        lastAssertionFailureMessage = null;
                    }
                    else
                    {
                        hasUnresolvedAssertion = true;
                        lastAssertionFailureMessage = result != null ? result.content() : "Assertion failed";
                    }
                }

                // Task 3.3: Append structured ToolResult JSON directly to role: "TOOL"
                String toolContent = result != null ? result.content() : "{\"status\":\"SUCCESS\"}";
                final SessionData sessionData = context.getSessionData();
                final Map<String, String> sensitiveMap = sessionData != null ? sessionData.getRawSensitiveData() : null;
                if (sensitiveMap != null && !sensitiveMap.isEmpty())
                {
                    toolContent = LlmSanitizerHelper.maskJsonOrTextContent(toolContent, sensitiveMap);
                }
                if (result == null || result.status() != ToolResult.Status.SUCCESS)
                {
                    final String alert = generatePassiveDiagnosticAlert(
                        BrowserToolProvider.getNetworkTrafficMonitor(),
                        BrowserToolProvider.getConsoleLogMonitor()
                    );
                    if (alert != null)
                    {
                        final String sanitizedAlert = (sensitiveMap != null && !sensitiveMap.isEmpty())
                            ? LlmSanitizerHelper.maskSensitiveValues(alert, sensitiveMap)
                            : alert;
                        toolContent = toolContent + "\n\n" + sanitizedAlert;
                    }
                }
                conversation.add(ChatMessage.tool(effectiveCall.callId(), effectiveCall.toolName(), toolContent));
                logToolResult(effectiveCall.toolName(), toolContent);

                if (result == null || result.status() != ToolResult.Status.SUCCESS)
                {
                    batchInterrupted = true;
                    break;
                }
                if (isPageNavigatingAction(effectiveCall.toolName()))
                {
                    break;
                }
            }

            if (batchInterrupted || executedInBatchCount < callsToExecute.size())
            {
                for (int i = executedInBatchCount; i < callsToExecute.size(); i++)
                {
                    final ToolCall skippedCall = callsToExecute.get(i);
                    conversation.add(ChatMessage.tool(
                            skippedCall.callId(),
                            skippedCall.toolName(),
                            "{\"status\":\"SKIPPED\",\"error\":\"Batch execution interrupted by prior tool failure or transition\"}"
                    ));
                }
            }

            // 1-Turn Atomic Step Completion
            if (lastResult != null && lastResult.status() == ToolResult.Status.SUCCESS && !batchInterrupted)
            {
                // Case 1: Co-proposed complete_step alongside an action/assertion that succeeded
                if (coProposedComplete != null)
                {
                    final boolean hasRemaining = milestones != null && !milestones.isEmpty() && executedCalls.size() < milestones.size();
                    final boolean blockEmptyOptionalCoProposed = isOptional && !isVisual && executedActions.isEmpty();
                    if (blockEmptyOptionalCoProposed)
                    {
                        LOGGER.warn("Deferring co-proposed complete_step on optional step '{}' because 0 non-discovery actions have been executed.", safeInstruction);
                    }
                    if (!hasRemaining && !blockEmptyOptionalCoProposed)
                    {
                        final String summary = coProposedComplete.arguments() != null && coProposedComplete.arguments().hasNonNull("summary") && !coProposedComplete.arguments().path("summary").asText().isBlank()
                                ? coProposedComplete.arguments().path("summary").asText().trim()
                                : null;
                        if (summary != null)
                        {
                            context.getTransientData().put(KEY_TOOL_LOOP_SUMMARY, summary);
                        }
                        finishLoop(context, executedCalls, summary);
                        final String safeSummary = summary != null
                                ? LlmSanitizerHelper.maskSensitiveForDisplay(summary, context.getSessionData())
                                : "Goal completed";
                        LOGGER.info("🎯 Goal Accomplished via co-proposed complete_step: {} (Turn: #{}, Executed Calls: {})", safeSummary, turn, executedCalls.size());
                        if (response != null && response.tokenUsage() != null)
                        {
                            final TokenUsage tu = response.tokenUsage();
                            LOGGER.info("📊 Tokens: {} in ({} cached) → {} out (total: {}) | Turn {}",
                                    tu.inputTokenCount(), tu.cachedTokenCount(), tu.outputTokenCount(), tu.totalTokenCount(), turn);
                        }
                        LOGGER.info(TURN_DIVIDER);
                        break turnLoop;
                    }
                }
                // Case 2: Successful include tool execution immediately fulfills the inclusion/branching step
                else if (lastEffectiveCall != null && "include".equals(lastEffectiveCall.toolName()))
                {
                    final String incPath = lastEffectiveCall.arguments() != null && lastEffectiveCall.arguments().hasNonNull("path")
                            ? lastEffectiveCall.arguments().path("path").asText()
                            : "playbook";
                    final String summary = "Included playbook: " + incPath;
                    context.getTransientData().put(KEY_TOOL_LOOP_SUMMARY, summary);
                    finishLoop(context, executedCalls, summary);
                    LOGGER.info("🎯 Goal Accomplished via include tool: {} (Turn: #{}, Executed Calls: {})", summary, turn, executedCalls.size());
                    if (response != null && response.tokenUsage() != null)
                    {
                        final TokenUsage tu = response.tokenUsage();
                        LOGGER.info("📊 Tokens: {} in ({} cached) → {} out (total: {}) | Turn {}",
                                tu.inputTokenCount(), tu.cachedTokenCount(), tu.outputTokenCount(), tu.totalTokenCount(), turn);
                    }
                    LOGGER.info(TURN_DIVIDER);
                    break turnLoop;
                }
            }

            // Submit fresh ground-truth DOM from SUT for the next turn
            final boolean hasRemainingMilestones = milestones != null && !milestones.isEmpty() && executedCalls.size() < milestones.size();
            final boolean lastToolFailed = lastResult == null || lastResult.status() != ToolResult.Status.SUCCESS;
            final boolean requestedContextEscalation = lastResult != null && lastResult.variables().containsKey("requestedContextLevel");
            final boolean requireDomForNextTurn = hasRemainingMilestones
                    || lastToolFailed
                    || requestedContextEscalation;

            // Update URL and Title in transient data without full DOM re-dump
            if (lastEffectiveCall != null && isMutatingTool(lastEffectiveCall.toolName()))
            {
                if (!requireDomForNextTurn)
                {
                    DomQuiescenceWatcher.waitForDomQuiet();
                }
                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                if (driver != null)
                {
                    try
                    {
                        final SutState updatedState = new BrowserSutState("URL: " + BrowserToolProvider.getSafeUrl(driver) + "\nTitle: " + BrowserToolProvider.getSafeTitle(driver), Collections.emptyList(), "DOM_LIGHT");
                        context.getTransientData().put(ExecutionContext.KEY_LAST_STATE, updatedState);
                    }
                    catch (final Exception ignored)
                    {
                    }
                }
            }

            if (consecutiveIdenticalCalls == 2 && lastEffectiveCall != null)
            {
                final String warn = buildThrashingWarningMessage(lastEffectiveCall);
                conversation.add(ChatMessage.user(warn));
                LOGGER.warn(warn);
            }

            if (isVisualAssertion && !hasInteractive && visualScrollCount == 3)
            {
                final String warn = "WARNING: Maximum scroll repositioning attempts reached for this visual verification step. Do NOT call 'scroll' again. Visually inspect the current viewport to evaluate the condition and invoke 'complete_step'.";
                conversation.add(ChatMessage.user(warn));
                LOGGER.warn(warn);
            }

            if (response != null && response.tokenUsage() != null)
            {
                final TokenUsage tu = response.tokenUsage();
                LOGGER.info("📊 Tokens: {} in ({} cached) → {} out (total: {}) | Turn {}",
                        tu.inputTokenCount(), tu.cachedTokenCount(), tu.outputTokenCount(), tu.totalTokenCount(), turn);
            }

            if (effectiveMaxTokens > 0 && stepCumulativeTokens > effectiveMaxTokens)
            {
                throw new TokenBudgetExceededException(
                        TokenBudgetExceededException.BudgetType.TOTAL,
                        stepCumulativeTokens,
                        effectiveMaxTokens
                );
            }

            // Always prune expired DOM snapshots from prior turn(s) to minimize token context
            pruneExpiredDomFromConversation(conversation);
            attachments = Collections.emptyList();

            if (requireDomForNextTurn)
            {
                final WebDriver currentDriver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                final boolean alertOpen = BrowserToolProvider.isAlertPresent(currentDriver);
                if (!alertOpen)
                {
                    if (currentDriver != null)
                    {
                        BrowserToolProvider.ensureValidWindowFocus(currentDriver);
                    }
                    DomQuiescenceWatcher.waitForDomQuiet();
                }
                if (executor != null)
                {
                    try
                    {
                        if (currentDriver != null && !alertOpen)
                        {
                            BrowserToolProvider.ensureValidWindowFocus(currentDriver);
                            try
                            {
                                final String currentHandle = currentDriver.getWindowHandle();
                                final String currentUrl = BrowserToolProvider.getSafeUrl(currentDriver);
                                final boolean urlChanged = lastSeenUrl != null && currentUrl != null && !currentUrl.equals(lastSeenUrl);
                                final boolean windowChanged = lastSeenWindowHandle != null && currentHandle != null && !currentHandle.equals(lastSeenWindowHandle);
                                if (urlChanged || windowChanged)
                                {
                                    previousElementSignatures.clear();
                                }
                                lastSeenUrl = currentUrl;
                                lastSeenWindowHandle = currentHandle;
                            }
                            catch (final Exception ignored)
                            {
                            }
                        }

                        final boolean isFullPage = (step != null && step.isFullPageVisualStep())
                                || Boolean.TRUE.equals(context.getTransientData().get("KEY_IS_FULL_PAGE_SCREENSHOT"))
                                || activeContextLevel.isFullPageScreenshot();
                        final SutState freshState = executor.captureState(activeContextLevel, isFullPage);
                        context.getTransientData().put(ExecutionContext.KEY_LAST_STATE, freshState);
                        final Object statsObj = context.getTransientData().get("KEY_CURRENT_STEP_STATS");
                        if (statsObj instanceof final StepStats stats)
                        {
                            stats.addContextLevel(activeContextLevel.name());
                        }
                        if (step != null)
                        {
                            step.setContextLevel(activeContextLevel.name());
                        }

                        final List<SutAttachment> freshAttachments = (pendingVisualAttachments != null && !pendingVisualAttachments.isEmpty())
                                ? pendingVisualAttachments
                                : (freshState.getAttachments() != null ? freshState.getAttachments() : Collections.emptyList());
                        pendingVisualAttachments = null;

                        final String textContent = freshState.getTextContent();
                        if (requestedContextEscalation || (textContent != null && !textContent.isBlank()) || !freshAttachments.isEmpty())
                        {
                            final StringBuilder turnPrompt = new StringBuilder();
                            if (textContent != null && !textContent.isBlank())
                            {
                                final String annotatedDom = alertOpen ? textContent : annotateNewElements(textContent, previousElementSignatures);
                                if (!alertOpen)
                                {
                                    previousElementSignatures = extractElementSignatures(textContent);
                                }
                                turnPrompt.append("### Current Page State & Interactive Elements:\n")
                                        .append(annotatedDom);
                            }
                            else
                            {
                                turnPrompt.append("### Current Page State:\n[DOM empty or omitted]");
                            }

                            if (pendingVisualNote != null)
                            {
                                turnPrompt.append("\n\n### Visual Inspection:\n").append(pendingVisualNote);
                                pendingVisualNote = null;
                            }

                            if (displayMilestones != null && !displayMilestones.isEmpty())
                            {
                                turnPrompt.append("\n\n### Compound Milestones To Complete:\n");
                                for (int i = 0; i < displayMilestones.size(); i++)
                                {
                                    turnPrompt.append(i + 1).append(". ").append(displayMilestones.get(i)).append("\n");
                                }
                            }
                            else if (!executedCalls.isEmpty())
                            {
                                final String stepText = instruction != null && !instruction.isBlank() ? instruction : rawInstruction;
                                final boolean isVerify = stepText != null && VERIFICATION_PREFIX_PATTERN.matcher(stepText.trim()).find();
                                if (isVerify)
                                {
                                    turnPrompt.append("\n\nNote: If this is a verification step, invoke an assertion tool to verify expected content, and ensure any opened modal or dropdown is closed to restore initial page state before completing. Otherwise, invoke 'complete_step' if the step goal has been achieved.");
                                }
                                else
                                {
                                    turnPrompt.append("\n\nNote: If the step's requested action or goal has been executed and confirmed on screen, invoke 'complete_step' rather than repeating interactions.");
                                }
                            }
                            conversation.add(ChatMessage.user(turnPrompt.toString(), freshAttachments));
                            attachments = freshAttachments;
                            domAttachedToCurrentTurn = true;
                        }
                    }
                    catch (final Exception e)
                    {
                        LOGGER.debug("Could not capture fresh SUT state for next turn: {}", e.getMessage());
                    }
                }
            }
            else
            {
                final WebDriver currentDriver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                if (currentDriver != null || executor != null || pendingVisualNote != null)
                {
                    try
                    {
                        final StringBuilder turnPrompt = new StringBuilder();
                        if (currentDriver != null)
                        {
                            final String currentUrl = BrowserToolProvider.getSafeUrl(currentDriver);
                            final String currentTitle = BrowserToolProvider.getSafeTitle(currentDriver);
                            try
                            {
                                final String currentHandle = currentDriver.getWindowHandle();
                                final boolean urlChanged = lastSeenUrl != null && currentUrl != null && !currentUrl.equals(lastSeenUrl);
                                final boolean windowChanged = lastSeenWindowHandle != null && currentHandle != null && !currentHandle.equals(lastSeenWindowHandle);
                                if (urlChanged || windowChanged)
                                {
                                    previousElementSignatures.clear();
                                }
                                lastSeenUrl = currentUrl;
                                lastSeenWindowHandle = currentHandle;
                            }
                            catch (final Exception ignored)
                            {
                            }

                            turnPrompt.append("### Current Page:\n")
                                    .append("URL: ").append(currentUrl).append("\n")
                                    .append("Title: ").append(currentTitle).append("\n\n");
                        }
                        if (pendingVisualNote != null)
                        {
                            turnPrompt.append("### Visual Inspection:\n").append(pendingVisualNote).append("\n\n");
                            pendingVisualNote = null;
                        }

                        List<SutAttachment> nextAttachments = pendingVisualAttachments != null ? pendingVisualAttachments : null;
                        pendingVisualAttachments = null;

                        final boolean isVisualStep = isVisual
                                || isVisualAssertion
                                || (activeContextLevel != null && activeContextLevel.includesScreenshot())
                                || Boolean.TRUE.equals(context.getTransientData().get("KEY_IS_FULL_PAGE_SCREENSHOT"));

                        final boolean shouldCaptureVisualState = isVisualStep || turnHadMutatingAction;

                        if (shouldCaptureVisualState && (nextAttachments == null || nextAttachments.isEmpty()) && executor != null)
                        {
                            try
                            {
                                final boolean isFullPage = (step != null && step.isFullPageVisualStep())
                                        || Boolean.TRUE.equals(context.getTransientData().get("KEY_IS_FULL_PAGE_SCREENSHOT"))
                                        || (activeContextLevel != null && activeContextLevel.isFullPageScreenshot());
                                final SutState visualState = executor.captureState(ContextLevel.VISUAL, isFullPage);
                                context.getTransientData().put(ExecutionContext.KEY_LAST_STATE, visualState);
                                if (visualState != null && visualState.getAttachments() != null && !visualState.getAttachments().isEmpty())
                                {
                                    nextAttachments = visualState.getAttachments();
                                }
                            }
                            catch (final Exception e)
                            {
                                LOGGER.debug("Could not capture visual state for next turn observation: {}", e.getMessage());
                            }
                        }

                        if (nextAttachments == null)
                        {
                            nextAttachments = Collections.emptyList();
                        }

                        if (milestones != null && !milestones.isEmpty())
                        {
                            if (turnHadMutatingAction)
                            {
                                turnPrompt.append("Note: An action has been executed. Attached is the current viewport screenshot (prior DOM snapshot omitted to minimize context). ");
                            }
                            else
                            {
                                turnPrompt.append("Note: Page visual state is unchanged after discovery/inspection tool execution (viewport screenshot omitted). ");
                            }
                            turnPrompt.append("This step contains multiple actions or milestones. Continue executing the remaining actions/milestones requested in the instruction. Do not invoke 'complete_step' until all requested actions and commanded verifications in this step have been fulfilled. For assertion milestones, invoke the commanded assertion tool directly (do not retry prior actions if text is absent). If you need DOM element selectors or structure to continue interacting or asserting, invoke 'request_context' or 'query_dom'. Do not perform uncommanded assertions or anticipate subsequent steps.");
                        }
                        else
                        {
                            if (turnHadMutatingAction)
                            {
                                turnPrompt.append("Note: The requested action has been executed. Attached is the current viewport screenshot (prior DOM snapshot omitted to minimize context). ");
                            }
                            else
                            {
                                turnPrompt.append("Note: Page visual state is unchanged after discovery/inspection tool execution (viewport screenshot omitted). ");
                            }
                            turnPrompt.append("If this was an action instruction and all actions/fields requested in the instruction have been executed, invoke 'complete_step' now without performing uncommanded assertions or anticipating subsequent steps. If the instruction explicitly requested additional fields or actions that have not yet been executed, continue executing the remaining actions. If the step explicitly requires verification, use an assertion tool before calling 'complete_step', and ensure any opened modal or dropdown is closed to restore initial page state before completing. If you need DOM element selectors or structure to continue interacting or asserting, invoke 'request_context' or 'query_dom'.");
                        }

                        conversation.add(ChatMessage.user(turnPrompt.toString(), nextAttachments));
                        attachments = nextAttachments;
                        domAttachedToCurrentTurn = false;
                    }
                    catch (final Exception ignored)
                    {
                    }
                }
            }
        }
    }
    finally
    {
        HoverStateManager.clear();
        finalizeStepExecution(context, executedCalls, null);
    }
    }

    static void pruneExpiredDomFromConversation(final List<ChatMessage> conversation)
    {
        if (conversation == null || conversation.size() <= 1)
        {
            return;
        }

        final String domSectionHeader = "### Current Page State & Interactive Elements:\n";
        final String replacement = "### Current Page State & Interactive Elements:\n"
                + "[Initial page state omitted after Turn 1 — use browser tools for current page state]\n\n";

        final Map<String, ToolCall> toolCallsById = indexToolCallsById(conversation);
        final int lastSuccessfulMutationIndex = findLastSuccessfulMutationIndex(conversation, toolCallsById);

        for (int i = 1; i < conversation.size(); i++)
        {
            final ChatMessage msg = conversation.get(i);
            if (msg == null || msg.content() == null)
            {
                continue;
            }

            if (msg.role() == Role.USER)
            {
                final String content = msg.content();
                final int domIdx = content.indexOf(domSectionHeader);
                final boolean isUnprunedDom = domIdx != -1 && !content.contains("[Initial page state omitted");

                if (isUnprunedDom)
                {
                    final int nextSectionIdx = content.indexOf("\n\n### ", domIdx + domSectionHeader.length());
                    final String prefix = content.substring(0, domIdx);
                    final String suffix = (nextSectionIdx != -1) ? content.substring(nextSectionIdx) : "";
                    final String prunedContent = prefix + replacement + suffix;
                    final int prunedChars = content.length() - prunedContent.length();

                    conversation.set(i, ChatMessage.user(prunedContent, Collections.emptyList()));
                    LOGGER.debug("✂️ Pruned expired DOM from message index {} (saved ~{} chars / ~{} tokens)",
                            i, prunedChars, prunedChars / 4);
                }
                else if (msg.attachments() != null && !msg.attachments().isEmpty())
                {
                    conversation.set(i, ChatMessage.user(content, Collections.emptyList()));
                }
            }
            else if (msg.role() == Role.TOOL
                    && i < lastSuccessfulMutationIndex
                    && msg.content().length() > INSPECT_TOOL_PRUNE_THRESHOLD_CHARS
                    && isInspectToolMessage(msg, toolCallsById)
                    && isSuccessfulToolMessageContent(msg.content()))
            {
                final String prunedInspectContent = buildPrunedInspectMessageContent(msg, toolCallsById);
                if (prunedInspectContent != null)
                {
                    final int prunedChars = msg.content().length() - prunedInspectContent.length();
                    conversation.set(i, ChatMessage.tool(msg.toolCallId(), msg.toolName(), prunedInspectContent));
                    LOGGER.debug("✂️ Pruned post-mutation inspect output from message index {} (saved ~{} chars / ~{} tokens)",
                            i, prunedChars, prunedChars / 4);
                }
            }
        }
    }

    private static Map<String, ToolCall> indexToolCallsById(final List<ChatMessage> conversation)
    {
        final Map<String, ToolCall> callsById = new LinkedHashMap<>();
        for (final ChatMessage msg : conversation)
        {
            if (msg != null && msg.role() == Role.ASSISTANT && msg.hasToolCalls())
            {
                for (final ToolCall tc : msg.toolCalls())
                {
                    if (tc != null && tc.callId() != null && !tc.callId().isBlank())
                    {
                        callsById.put(tc.callId(), tc);
                    }
                }
            }
        }
        return callsById;
    }

    private static int findLastSuccessfulMutationIndex(
            final List<ChatMessage> conversation,
            final Map<String, ToolCall> toolCallsById)
    {
        int lastIdx = -1;
        for (int i = 1; i < conversation.size(); i++)
        {
            final ChatMessage msg = conversation.get(i);
            if (msg == null || msg.role() != Role.TOOL)
            {
                continue;
            }
            final String toolName = resolveToolNameForMessage(msg, toolCallsById);
            if (isMutatingTool(toolName) && isSuccessfulToolMessageContent(msg.content()))
            {
                lastIdx = i;
            }
        }
        return lastIdx;
    }

    private static String resolveToolNameForMessage(
            final ChatMessage msg,
            final Map<String, ToolCall> toolCallsById)
    {
        if (msg.toolName() != null && !msg.toolName().isBlank())
        {
            return msg.toolName();
        }
        if (msg.toolCallId() != null)
        {
            final ToolCall tc = toolCallsById.get(msg.toolCallId());
            if (tc != null)
            {
                return tc.toolName();
            }
        }
        return null;
    }

    private static String normalizeInspectActionName(final String name)
    {
        if (name == null)
        {
            return "";
        }
        if (name.startsWith("browser_"))
        {
            return name.substring("browser_".length());
        }
        if (name.startsWith("mock_"))
        {
            return name.substring("mock_".length());
        }
        return name;
    }

    private static JsonNode parseJsonPrefix(final String content)
    {
        if (content == null)
        {
            return null;
        }
        final String trimmed = content.trim();
        if (!trimmed.startsWith("{"))
        {
            return null;
        }
        final int alertBoundary = trimmed.indexOf("\n\n");
        final String jsonCandidate = alertBoundary != -1 ? trimmed.substring(0, alertBoundary) : trimmed;
        try
        {
            return MAPPER.readTree(jsonCandidate);
        }
        catch (final Exception ignored)
        {
            return null;
        }
    }

    private static boolean isInspectToolMessage(
            final ChatMessage msg,
            final Map<String, ToolCall> toolCallsById)
    {
        final String cleanName = normalizeInspectActionName(resolveToolNameForMessage(msg, toolCallsById));
        if ("inspect".equals(cleanName))
        {
            return true;
        }
        final JsonNode parsed = parseJsonPrefix(msg.content());
        return parsed != null && "inspect".equals(parsed.path("action").asText(""));
    }

    private static boolean isSuccessfulToolMessageContent(final String content)
    {
        if (content == null || content.isBlank())
        {
            return false;
        }
        final String trimmed = content.trim();
        final String lowerTrimmed = trimmed.toLowerCase(Locale.ROOT);
        if (trimmed.startsWith("Tool failed")
                || trimmed.startsWith("Tool error:")
                || trimmed.startsWith("Target element not found:")
                || trimmed.startsWith("Policy violation:")
                || trimmed.startsWith("Cannot complete step")
                || trimmed.startsWith("AssertionError")
                || lowerTrimmed.startsWith("error:")
                || lowerTrimmed.startsWith("failed:"))
        {
            return false;
        }
        final JsonNode parsed = parseJsonPrefix(trimmed);
        if (parsed != null)
        {
            final String status = parsed.path("status").asText("");
            if ("ERROR".equalsIgnoreCase(status)
                    || "SKIPPED".equalsIgnoreCase(status)
                    || "REJECTED".equalsIgnoreCase(status))
            {
                return false;
            }
        }
        return true;
    }

    private static String buildPrunedInspectMessageContent(
            final ChatMessage msg,
            final Map<String, ToolCall> toolCallsById)
    {
        String selector = "";
        String tagName = "";
        final JsonNode parsed = parseJsonPrefix(msg.content());
        if (parsed != null)
        {
            if (parsed.path("pruned").asBoolean(false))
            {
                return null;
            }
            selector = parsed.path("selector").asText("");
            tagName = parsed.path("tagName").asText("");
        }
        if (selector.isBlank() && msg.toolCallId() != null)
        {
            final ToolCall tc = toolCallsById.get(msg.toolCallId());
            if (tc != null && tc.arguments() != null)
            {
                selector = tc.arguments().path("selector").asText("");
            }
        }
        if (selector.isBlank())
        {
            selector = "element";
        }

        final ObjectNode prunedNode = MAPPER.createObjectNode();
        prunedNode.put("status", "SUCCESS");
        prunedNode.put("action", "inspect");
        prunedNode.put("selector", selector);
        if (!tagName.isBlank())
        {
            prunedNode.put("tagName", tagName);
        }
        prunedNode.put("pruned", true);
        prunedNode.put("note", "[Previous inspect(\"" + selector + "\") output pruned after page mutation]");
        return prunedNode.toString();
    }

    static void pruneExpiredDomFromConversation(final List<ChatMessage> conversation, final boolean hasFreshDomIncoming)
    {
        pruneExpiredDomFromConversation(conversation);
    }

    private void finishLoop(final ExecutionContext context, final List<ToolCall> executedCalls, final String summary)
    {
        finalizeStepExecution(context, executedCalls, summary,
                !"Skipped by user".equals(summary) && !"Rescheduled".equals(summary));
    }

    private void finalizeStepExecution(final ExecutionContext context, final List<ToolCall> executedCalls, final String summary)
    {
        finalizeStepExecution(context, executedCalls, summary, false);
    }

    private void finalizeStepExecution(
            final ExecutionContext context,
            final List<ToolCall> executedCalls,
            final String summary,
            final boolean recordTargets)
    {
        if (Boolean.TRUE.equals(context.getTransientData().put("KEY_STEP_EXECUTION_FINALIZED", Boolean.TRUE)))
        {
            return;
        }
        if (summary != null)
        {
            context.getTransientData().put(KEY_TOOL_LOOP_SUMMARY, summary);
        }
        final Object stepObj = context.getTransientData().get(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP);
        final PlaybookStep currentStep = stepObj instanceof final PlaybookStep ps ? ps : null;
        if (currentStep != null)
        {
            final SessionData sessionData = context.getSessionData();
            final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
            final SanitizationContext stepSanitizationCtx = createStepSanitizationContext(context, currentStep, sessionData);

            if (summary != null && !summary.isBlank())
            {
                final String cleanSummary = summary.trim();
                final String sanitizedSummary = sessionData != null
                    ? sanitizer.sanitizeText(cleanSummary, sessionData, stepSanitizationCtx)
                    : cleanSummary;
                currentStep.setReasoning(sanitizedSummary);
                if (!currentStep.getReasonings().contains(sanitizedSummary))
                {
                    currentStep.addReasoning(sanitizedSummary);
                }
            }
            else if (currentStep.getReasoning() != null && sessionData != null)
            {
                currentStep.setReasoning(sanitizer.sanitizeText(currentStep.getReasoning(), sessionData, stepSanitizationCtx));
            }

            final List<ToolCall> sanitizedCalls = new ArrayList<>();
            for (final ToolCall call : executedCalls)
            {
                if (!"complete_step".equals(call.toolName()) && !"fail_step".equals(call.toolName()) && !"screenshot".equals(call.toolName()) && !"browser_take_screenshot".equals(call.toolName()) && !isDiscoveryTool(call.toolName()))
                {
                    sanitizedCalls.add(sanitizer.sanitizeToolCall(call, sessionData, stepSanitizationCtx));
                }
            }
            currentStep.setToolCalls(sanitizedCalls);

            final List<Action> existingActions = currentStep.getActions();
            final List<Action> actions = new ArrayList<>();
            final boolean healedStep = isHealedStep(context);
            boolean stepVectorRefreshed = false;
            int actIdx = 0;
            for (final ToolCall call : executedCalls)
            {
                if (!"complete_step".equals(call.toolName()) && !"fail_step".equals(call.toolName()) && !"screenshot".equals(call.toolName()) && !"browser_take_screenshot".equals(call.toolName()) && !isDiscoveryTool(call.toolName()))
                {
                    Action mapped = mapToolCallToAction(call);
                    final Action existing = (existingActions != null && actIdx < existingActions.size()) ? existingActions.get(actIdx) : null;
                    if (existing != null && existing.getReasoning() != null && !existing.getReasoning().isBlank())
                    {
                        mapped = mapped.withReasoning(existing.getReasoning());
                    }
                    else if ((mapped.getReasoning() == null || mapped.getReasoning().isBlank()) && currentStep.getReasoning() != null && !currentStep.getReasoning().isBlank() && (executedCalls.size() <= 1 || (existingActions != null && existingActions.stream().noneMatch(a -> a.getReasoning() != null && !a.getReasoning().isBlank()))))
                    {
                        mapped = mapped.withReasoning(currentStep.getReasoning());
                    }
                    final Action sanitizedAction = sanitizer.sanitize(mapped, sessionData, stepSanitizationCtx);
                    applyHealedMetadata(sanitizedAction, healedStep, context, existingActions, actIdx);
                    actIdx++;
                    actions.add(sanitizedAction);
                    if (sanitizedAction.getDomFeatureVector() != null
                        && (currentStep.getDomFeatureVector() == null || (healedStep && !stepVectorRefreshed)))
                    {
                        currentStep.setDomFeatureVector(sanitizedAction.getDomFeatureVector());
                        stepVectorRefreshed = true;
                    }
                }
            }
            currentStep.setActions(actions);

            if (currentStep.getStartTimeMs() != null)
            {
                final long elapsed = Math.max(1, System.currentTimeMillis() - currentStep.getStartTimeMs());
                if (currentStep.getDurationMs() == null || currentStep.getDurationMs() <= 0)
                {
                    currentStep.setDurationMs(elapsed);
                }
            }

            if (currentStep.hasSubSteps())
            {
                final List<PlaybookStep> children = currentStep.getSubSteps();
                partitionToolCallsAndActions(children, currentStep.getToolCalls(), currentStep.getActions(), false);
                for (final PlaybookStep child : children)
                {
                    if (child.getParent() == null)
                    {
                        child.setParent(currentStep);
                    }
                    if (child.getReasoning() != null && sessionData != null)
                    {
                        final SanitizationContext childCtx = SanitizationContext.forStep(child, sessionData);
                        child.setReasoning(sanitizer.sanitizeText(child.getReasoning(), sessionData, childCtx));
                    }
                    if (child.getStatus() == null || child.getStatus() == PlaybookStepStatus.PENDING)
                    {
                        child.setStatus(currentStep.getStatus() != null ? currentStep.getStatus() : PlaybookStepStatus.SUCCESS);
                    }
                }

                final Long parentDuration = currentStep.getDurationMs();
                if (parentDuration != null && parentDuration > 0 && !children.isEmpty())
                {
                    final long childDuration = Math.max(1, parentDuration / children.size());
                    for (final PlaybookStep child : children)
                    {
                        if (child.getDurationMs() == null || child.getDurationMs() <= 0)
                        {
                            child.setDurationMs(childDuration);
                        }
                    }
                }
            }
        }

        if (recordTargets
                && (currentStep == null || (!currentStep.isFailed() && currentStep.getStatus() != PlaybookStepStatus.SKIPPED)))
        {
            final String stepInstr = currentStep != null
                    ? (currentStep.getRawInstruction() != null && !currentStep.getRawInstruction().isBlank()
                            ? currentStep.getRawInstruction()
                            : currentStep.getInstruction())
                    : Objects.toString(context.getTransientData().get(ExecutionContext.KEY_CURRENT_INSTRUCTION), "");
            final List<ToolCall> callsForMemory = currentStep != null ? currentStep.getToolCalls() : executedCalls;
            final List<Action> recordedActions = currentStep != null ? currentStep.getActions() : Collections.emptyList();
            recordObservedStepTargets(context, stepInstr, callsForMemory, recordedActions);
        }

        context.getTransientData().remove(ExecutionContext.KEY_INTERNAL_MILESTONES);
        context.getTransientData().remove(ExecutionContext.KEY_PRE_HEALING_TARGETS);
        context.getTransientData().put(KEY_EXECUTED_TOOL_CALLS, Collections.unmodifiableList(executedCalls));
    }

    /**
     * Resolves a tool by name using the effective registry for the active context.
     *
     * @param context the current execution context
     * @param toolName the requested tool name
     * @return matching {@link AiTool} if registered
     */
    private Optional<AiTool> resolveTool(final ExecutionContext context, final String toolName)
    {
        return resolveEffectiveToolRegistry(context).getTool(toolName);
    }

    /**
     * Returns an overlay {@link ToolRegistry} combining a caller-supplied context
     * {@code KEY_TOOL_REGISTRY} override with the step's base registry when applicable.
     *
     * @param context the current execution context
     * @return effective tool registry for lookup and definition advertising
     */
    private ToolRegistry resolveEffectiveToolRegistry(final ExecutionContext context)
    {
        if (this.defaultToolRegistry
                && context != null
                && context.getTransientData().get("KEY_TOOL_REGISTRY") instanceof final ToolRegistry ctxRegistry)
        {
            return new OverlayToolRegistry(this.toolRegistry, ctxRegistry);
        }
        return this.toolRegistry;
    }

    /**
     * Read-only overlay registry prioritizing context-scoped custom/override tools while
     * preserving built-in tools from the base registry.
     */
    private static final class OverlayToolRegistry extends ToolRegistry
    {
        private final ToolRegistry base;
        private final ToolRegistry override;

        private OverlayToolRegistry(final ToolRegistry base, final ToolRegistry override)
        {
            this.base = base;
            this.override = override;
        }

        @Override
        public Optional<AiTool> getTool(final String toolName)
        {
            final Optional<AiTool> customTool = this.override.getTool(toolName);
            return customTool.isPresent() ? customTool : this.base.getTool(toolName);
        }

        @Override
        public boolean hasTool(final String toolName)
        {
            return getTool(toolName).isPresent();
        }

        @Override
        public Collection<AiTool> getAllTools()
        {
            final Map<String, AiTool> merged = new LinkedHashMap<>();
            for (final AiTool tool : this.base.getAllTools())
            {
                if (tool != null && tool.getDefinition() != null)
                {
                    merged.put(tool.getDefinition().name(), tool);
                }
            }
            for (final AiTool tool : this.override.getAllTools())
            {
                if (tool != null && tool.getDefinition() != null)
                {
                    merged.put(tool.getDefinition().name(), tool);
                }
            }
            return Collections.unmodifiableCollection(new ArrayList<>(merged.values()));
        }

        @Override
        public List<ToolDefinition> getDefinitions()
        {
            final Map<String, ToolDefinition> merged = new LinkedHashMap<>();
            for (final ToolDefinition def : this.base.getDefinitions())
            {
                if (def != null)
                {
                    merged.put(def.name(), def);
                }
            }
            for (final ToolDefinition def : this.override.getDefinitions())
            {
                if (def != null)
                {
                    merged.put(def.name(), def);
                }
            }
            return Collections.unmodifiableList(new ArrayList<>(merged.values()));
        }
    }

    /**
     * Returns whether the current step in {@link ExecutionContext} was escalated to online healing.
     *
     * @param context the execution context
     * @return true if the step is marked as healed
     */
    private static boolean isHealedStep(final ExecutionContext context)
    {
        return context != null && Boolean.TRUE.equals(context.getTransientData().get(ExecutionContext.KEY_IS_HEALED_STEP));
    }

    /**
     * Counts non-control, non-discovery tool calls already recorded in the given list.
     *
     * @param calls the recorded tool call list
     * @return count of actionable executed tool calls
     */
    private static int countNonControlCalls(final List<ToolCall> calls)
    {
        if (calls == null || calls.isEmpty())
        {
            return 0;
        }
        int count = 0;
        for (final ToolCall tc : calls)
        {
            if (tc != null
                && !"complete_step".equals(tc.toolName())
                && !"fail_step".equals(tc.toolName())
                && !"screenshot".equals(tc.toolName())
                && !"browser_take_screenshot".equals(tc.toolName())
                && !isDiscoveryTool(tc.toolName()))
            {
                count++;
            }
        }
        return count;
    }

    /**
     * Maps, sanitizes, marks healing metadata, and dispatches an {@link ActionExecutedEvent}
     * for single-shot tool or executor calls.
     *
     * @param context the current execution context
     * @param sourceCall the recorded/canonical tool call
     * @param thought optional model reasoning text
     * @param actionIndex 0-based index of the action within the step
     */
    private void dispatchActionExecutedEvent(
            final ExecutionContext context,
            final ToolCall sourceCall,
            final String thought,
            final int actionIndex)
    {
        final AiSession session = (AiSession) context.getTransientData().get(ExecutionContext.KEY_SESSION);
        if (session == null || session.getEventBus() == null)
        {
            return;
        }
        final Object stepObj = context.getTransientData().get(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP);
        final List<Action> existingActions = stepObj instanceof final PlaybookStep ps ? ps.getActions() : null;
        final boolean healedStep = isHealedStep(context);
        final Action canonicalAction = buildCanonicalAction(sourceCall, thought, context, healedStep, existingActions, actionIndex);
        final Action resolvedAction = buildResolvedAction(sourceCall, canonicalAction, context, healedStep, existingActions, actionIndex);
        session.getEventBus().dispatch(new ActionExecutedEvent(canonicalAction, resolvedAction, true, null, healedStep));
    }

    /**
     * Maps and sanitizes a {@link ToolCall} into a canonical {@link Action} and applies healing metadata.
     */
    private Action buildCanonicalAction(
            final ToolCall sourceCall,
            final String thought,
            final ExecutionContext context,
            final boolean healedStep,
            final List<Action> existingActions,
            final int actionIndex)
    {
        Action mappedAction = mapToolCallToAction(sourceCall);
        if ((mappedAction.getReasoning() == null || mappedAction.getReasoning().isBlank()) && thought != null && !thought.isBlank())
        {
            mappedAction = mappedAction.withReasoning(thought.trim());
        }
        final SessionData sessionData = context.getSessionData();
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
        final Object stepObj = context.getTransientData().get(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP);
        final PlaybookStep activeStep = stepObj instanceof final PlaybookStep ps ? ps : null;
        final SanitizationContext stepSanitizationCtx = createStepSanitizationContext(context, activeStep, sessionData);
        final Action canonicalAction = sessionData != null
            ? sanitizer.sanitize(mappedAction, sessionData, stepSanitizationCtx)
            : mappedAction;
        applyHealedMetadata(canonicalAction, healedStep, context, existingActions, actionIndex);
        return canonicalAction;
    }

    /**
     * Builds the runtime-resolved {@link Action} for {@link ActionExecutedEvent} telemetry,
     * expanding non-sensitive variables while keeping sensitive placeholders and literals masked.
     */
    private Action buildResolvedAction(
            final ToolCall sourceCall,
            final Action canonicalAction,
            final ExecutionContext context,
            final boolean healedStep,
            final List<Action> existingActions,
            final int actionIndex)
    {
        final SessionData sessionData = context.getSessionData();
        final ToolCall resolvedCall;
        if (sessionData != null)
        {
            try
            {
                resolvedCall = ToolCallVariableResolver.resolveNonSensitiveVariables(sourceCall, sessionData);
            }
            catch (final UnresolvableVariableException e)
            {
                return canonicalAction;
            }
        }
        else
        {
            resolvedCall = sourceCall;
        }

        Action resolvedAction = mapToolCallToAction(resolvedCall);
        if ((resolvedAction.getReasoning() == null || resolvedAction.getReasoning().isBlank())
            && canonicalAction != null
            && canonicalAction.getReasoning() != null
            && !canonicalAction.getReasoning().isBlank())
        {
            resolvedAction = resolvedAction.withReasoning(canonicalAction.getReasoning());
        }
        if (sessionData != null)
        {
            final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
            final Object stepObj = context.getTransientData().get(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP);
            final PlaybookStep activeStep = stepObj instanceof final PlaybookStep ps ? ps : null;
            final SanitizationContext stepSanitizationCtx = createStepSanitizationContext(context, activeStep, sessionData);
            resolvedAction = sanitizer.sanitizeSecretsOnly(resolvedAction, sessionData, stepSanitizationCtx);
        }
        applyHealedMetadata(resolvedAction, healedStep, context, existingActions, actionIndex);
        return resolvedAction;
    }

    /**
     * Marks an {@link Action} as healed and populates its pre-healing original/expected target when applicable.
     */
    private static void applyHealedMetadata(
            final Action action,
            final boolean healedStep,
            final ExecutionContext context,
            final List<Action> existingActions,
            final int actionIndex)
    {
        if (action == null || !healedStep)
        {
            return;
        }
        action.setHealed(true);
        final String originalTarget = resolveHealedOriginalTarget(context, existingActions, actionIndex);
        if (originalTarget != null && !originalTarget.isBlank())
        {
            action.setExpectedTarget(originalTarget);
            action.setOriginalTarget(originalTarget);
        }
    }

    /**
     * Resolves the original pre-healing target selector for the given action index from captured
     * pre-healing context targets or prior step actions, returning {@code null} when absent or out of bounds.
     */
    private static String resolveHealedOriginalTarget(
            final ExecutionContext context,
            final List<Action> existingActions,
            final int actionIndex)
    {
        if (context != null)
        {
            final Object preTargetsObj = context.getTransientData().get(ExecutionContext.KEY_PRE_HEALING_TARGETS);
            if (preTargetsObj instanceof final List<?> preTargets)
            {
                if (actionIndex >= 0 && actionIndex < preTargets.size())
                {
                    final Object candidate = preTargets.get(actionIndex);
                    if (candidate instanceof final String targetStr && !targetStr.isBlank())
                    {
                        return targetStr;
                    }
                }
                return null;
            }
        }
        if (existingActions != null && actionIndex >= 0 && actionIndex < existingActions.size())
        {
            final Action existing = existingActions.get(actionIndex);
            if (existing != null)
            {
                if (existing.getExpectedTarget() != null && !existing.getExpectedTarget().isBlank())
                {
                    return existing.getExpectedTarget();
                }
                if (existing.getOriginalTarget() != null && !existing.getOriginalTarget().isBlank())
                {
                    return existing.getOriginalTarget();
                }
                if (existing.getTarget() != null && !existing.getTarget().isBlank())
                {
                    return existing.getTarget();
                }
            }
        }
        return null;
    }

    /**
     * Partitions executed tool calls and actions across child sub-steps of a compound step.
     * When call count matches sub-steps 1:1, each child receives its direct call.
     * When counts differ (e.g. conditional branches skipped or multi-action sub-steps),
     * calls are matched sequentially to children based on instruction keywords,
     * ensuring no child receives a cloned duplicate of the entire parent call list.
     *
     * @param subSteps the sub-steps to assign calls to
     * @param toolCalls the executed tool calls
     * @param actions the executed actions
     */
    public static void partitionToolCallsAndActions(
            final List<PlaybookStep> subSteps,
            final List<ToolCall> toolCalls,
            final List<Action> actions)
    {
        partitionToolCallsAndActions(subSteps, toolCalls, actions, false);
    }

    /**
     * Partitions executed or live tool calls and actions across child sub-steps of a compound step.
     * When isLiveTurn is true, the active sub-step corresponding to the proposed action receives
     * RUNNING status, while prior sub-steps receive SUCCESS and upcoming sub-steps remain PENDING.
     *
     * @param subSteps the sub-steps to assign calls to
     * @param toolCalls the executed tool calls
     * @param actions the executed actions
     * @param isLiveTurn true if partitioning during an active live turn, false if completing
     */
    public static void partitionToolCallsAndActions(
            final List<PlaybookStep> subSteps,
            final List<ToolCall> toolCalls,
            final List<Action> actions,
            final boolean isLiveTurn)
    {
        partitionToolCallsAndActions(
            subSteps,
            isLiveTurn ? Collections.emptyList() : toolCalls,
            isLiveTurn ? Collections.emptyList() : actions,
            isLiveTurn ? toolCalls : Collections.emptyList(),
            isLiveTurn ? actions : Collections.emptyList(),
            isLiveTurn);
    }

    /**
     * Partitions executed and proposed tool calls and actions across child sub-steps of a compound step.
     * When isLiveTurn is true, a sub-step is marked SUCCESS only if its assigned actions/calls were already
     * executed. The first sub-step with pending proposed actions is marked RUNNING, and upcoming sub-steps
     * remain PENDING.
     *
     * @param subSteps the sub-steps to assign calls to
     * @param executedCalls already executed tool calls
     * @param executedActions already executed actions
     * @param proposedCalls proposed tool calls waiting for execution
     * @param proposedActions proposed actions waiting for execution
     * @param isLiveTurn true if partitioning during an active live turn, false if completing
     */
    public static void partitionToolCallsAndActions(
            final List<PlaybookStep> subSteps,
            final List<ToolCall> executedCalls,
            final List<Action> executedActions,
            final List<ToolCall> proposedCalls,
            final List<Action> proposedActions,
            final boolean isLiveTurn)
    {
        if (subSteps == null || subSteps.isEmpty())
        {
            return;
        }

        final List<ToolCall> safeExecCalls = executedCalls != null ? executedCalls : Collections.emptyList();
        final List<Action> safeExecActions = executedActions != null ? executedActions : Collections.emptyList();
        final List<ToolCall> safePropCalls = proposedCalls != null ? proposedCalls : Collections.emptyList();
        final List<Action> safePropActions = proposedActions != null ? proposedActions : Collections.emptyList();

        final List<ToolCall> totalCalls = new ArrayList<>(safeExecCalls);
        totalCalls.addAll(safePropCalls);
        final List<Action> totalActions = new ArrayList<>(safeExecActions);
        totalActions.addAll(safePropActions);

        final int numChildren = subSteps.size();

        if (totalCalls.isEmpty() && !totalActions.isEmpty())
        {
            if (totalActions.size() == numChildren)
            {
                for (int i = 0; i < numChildren; i++)
                {
                    final PlaybookStep child = subSteps.get(i);
                    final Action act = totalActions.get(i);
                    if (act != null)
                    {
                        act.setSubStepIndex(i);
                        act.setSubStepInstruction(child.getInstruction());
                        child.setActions(List.of(act));
                    }
                    else
                    {
                        child.setActions(Collections.emptyList());
                    }
                }
                applySubStepStatuses(subSteps, safeExecCalls, safeExecActions, safePropCalls, safePropActions, isLiveTurn);
                return;
            }

            final List<List<Action>> partitionedActions = new ArrayList<>();
            for (int i = 0; i < numChildren; i++)
            {
                partitionedActions.add(new ArrayList<>());
            }
            int subIdx = 0;
            for (int a = 0; a < totalActions.size(); a++)
            {
                final Action act = totalActions.get(a);
                final String actType = act != null && act.getType() != null ? act.getType() : "";
                int matchedIdx = -1;
                for (int i = subIdx; i < numChildren; i++)
                {
                    if (matchesSubStep(subSteps.get(i), actType))
                    {
                        matchedIdx = i;
                        break;
                    }
                }
                final int targetIdx = matchedIdx >= 0 ? matchedIdx : Math.min(Math.max(0, subIdx), numChildren - 1);
                if (act != null)
                {
                    act.setSubStepIndex(targetIdx);
                    act.setSubStepInstruction(subSteps.get(targetIdx).getInstruction());
                    partitionedActions.get(targetIdx).add(act);
                }
                if (matchedIdx >= 0)
                {
                    subIdx = matchedIdx + 1;
                }
                else if (subIdx < numChildren - 1)
                {
                    subIdx++;
                }
            }
            for (int i = 0; i < numChildren; i++)
            {
                final PlaybookStep child = subSteps.get(i);
                child.setActions(partitionedActions.get(i));
            }
            applySubStepStatuses(subSteps, safeExecCalls, safeExecActions, safePropCalls, safePropActions, isLiveTurn);
            return;
        }

        if (totalCalls.size() == numChildren)
        {
            for (int i = 0; i < numChildren; i++)
            {
                final PlaybookStep child = subSteps.get(i);
                child.setToolCalls(List.of(totalCalls.get(i)));
                if (i < totalActions.size())
                {
                    final Action act = totalActions.get(i);
                    if (act != null)
                    {
                        act.setSubStepIndex(i);
                        act.setSubStepInstruction(child.getInstruction());
                        child.setActions(List.of(act));
                    }
                    else
                    {
                        child.setActions(Collections.emptyList());
                    }
                }
                else
                {
                    child.setActions(Collections.emptyList());
                }
            }
            applySubStepStatuses(subSteps, safeExecCalls, safeExecActions, safePropCalls, safePropActions, isLiveTurn);
            return;
        }

        final List<List<ToolCall>> partitionedCalls = new ArrayList<>();
        final List<List<Action>> partitionedActions = new ArrayList<>();
        for (int i = 0; i < numChildren; i++)
        {
            partitionedCalls.add(new ArrayList<>());
            partitionedActions.add(new ArrayList<>());
        }

        int subIdx = 0;
        final int maxIter = Math.max(totalCalls.size(), totalActions.size());
        for (int c = 0; c < maxIter; c++)
        {
            final ToolCall call = c < totalCalls.size() ? totalCalls.get(c) : null;
            final Action act = c < totalActions.size() ? totalActions.get(c) : null;
            final String toolName = call != null && call.toolName() != null
                ? call.toolName()
                : (act != null && act.getType() != null ? act.getType() : "");

            int matchedIdx = -1;
            for (int i = subIdx; i < numChildren; i++)
            {
                if (matchesSubStep(subSteps.get(i), toolName))
                {
                    matchedIdx = i;
                    break;
                }
            }

            final int targetIdx = matchedIdx >= 0 ? matchedIdx : Math.min(Math.max(0, subIdx), numChildren - 1);
            if (call != null)
            {
                partitionedCalls.get(targetIdx).add(call);
            }
            if (act != null)
            {
                act.setSubStepIndex(targetIdx);
                act.setSubStepInstruction(subSteps.get(targetIdx).getInstruction());
                partitionedActions.get(targetIdx).add(act);
            }

            if (matchedIdx >= 0)
            {
                subIdx = matchedIdx + 1;
            }
            else if (subIdx < numChildren - 1)
            {
                subIdx++;
            }
        }

        for (int i = 0; i < numChildren; i++)
        {
            final PlaybookStep child = subSteps.get(i);
            child.setToolCalls(partitionedCalls.get(i));
            child.setActions(partitionedActions.get(i));
        }
        applySubStepStatuses(subSteps, safeExecCalls, safeExecActions, safePropCalls, safePropActions, isLiveTurn);
    }

    private static void applySubStepStatuses(
            final List<PlaybookStep> subSteps,
            final List<ToolCall> executedCalls,
            final List<Action> executedActions,
            final List<ToolCall> proposedCalls,
            final List<Action> proposedActions,
            final boolean isLiveTurn)
    {
        if (subSteps == null || subSteps.isEmpty())
        {
            return;
        }
        final int numChildren = subSteps.size();
        if (!isLiveTurn)
        {
            for (int i = 0; i < numChildren; i++)
            {
                final PlaybookStep child = subSteps.get(i);
                if (child.getStatus() == PlaybookStepStatus.FAILED)
                {
                    continue;
                }
                final boolean hasContent = (child.getToolCalls() != null && !child.getToolCalls().isEmpty())
                        || (child.getActions() != null && !child.getActions().isEmpty());
                if (hasContent)
                {
                    child.setStatus(PlaybookStepStatus.SUCCESS);
                }
            }
            return;
        }

        // Identify which sub-steps have unexecuted proposed calls/actions vs already executed calls/actions
        int firstProposedIdx = -1;
        for (int i = 0; i < numChildren; i++)
        {
            final PlaybookStep child = subSteps.get(i);
            final boolean hasProposed = (child.getToolCalls() != null && child.getToolCalls().stream().anyMatch(proposedCalls::contains))
                    || (child.getActions() != null && child.getActions().stream().anyMatch(proposedActions::contains));
            if (hasProposed)
            {
                firstProposedIdx = i;
                break;
            }
        }

        for (int i = 0; i < numChildren; i++)
        {
            final PlaybookStep child = subSteps.get(i);
            if (child.getStatus() == PlaybookStepStatus.FAILED)
            {
                continue;
            }
            final boolean hasProposed = (child.getToolCalls() != null && child.getToolCalls().stream().anyMatch(proposedCalls::contains))
                    || (child.getActions() != null && child.getActions().stream().anyMatch(proposedActions::contains));
            final boolean hasExecuted = (child.getToolCalls() != null && child.getToolCalls().stream().anyMatch(executedCalls::contains))
                    || (child.getActions() != null && child.getActions().stream().anyMatch(executedActions::contains));

            if (!hasProposed && hasExecuted)
            {
                // Fully completed in a prior turn/action
                child.setStatus(PlaybookStepStatus.SUCCESS);
            }
            else if (i == firstProposedIdx)
            {
                // Currently active sub-step waiting for approval/execution
                child.setStatus(PlaybookStepStatus.RUNNING);
            }
            else
            {
                // Either upcoming proposed sub-step or not reached yet
                child.setStatus(PlaybookStepStatus.PENDING);
            }
        }
    }

    static boolean matchesSubStep(final PlaybookStep subStep, final String rawToolName)
    {
        if (subStep == null || subStep.getInstruction() == null || rawToolName == null)
        {
            return false;
        }

        final String toolName = rawToolName.toLowerCase().replace("browser_", "").trim();
        String inst = subStep.getInstruction().toLowerCase().trim();

        if (inst.startsWith("when ") && inst.contains(","))
        {
            final int commaIdx = inst.indexOf(',');
            inst = inst.substring(commaIdx + 1).trim();
        }

        if (toolName.contains("store"))
        {
            return inst.contains("capture") || inst.contains("store") || inst.contains("save");
        }
        if (toolName.contains("hover"))
        {
            return inst.contains("hover") || inst.contains("mouse");
        }
        if (toolName.contains("check"))
        {
            return inst.contains("check") || inst.contains("uncheck") || inst.contains("tick");
        }
        if (toolName.contains("select"))
        {
            return inst.contains("select") || inst.contains("choose");
        }
        if (toolName.contains("click"))
        {
            return inst.contains("click") || inst.contains("press") || inst.contains("choose") || inst.matches(".*\\badd\\b.*") || inst.contains("submit")
                || (inst.contains("open") && !inst.contains("http") && !inst.contains("url") && !inst.contains("page") && !inst.contains("browser") && !inst.contains("site"))
                || inst.contains("close") || inst.contains("toggle") || inst.contains("expand");
        }
        if (toolName.contains("type") || toolName.contains("fill") || toolName.contains("clear"))
        {
            return inst.contains("type") || inst.contains("enter") || inst.contains("fill") || inst.contains("write")
                    || inst.contains("clear") || inst.contains("empty") || inst.contains("reset");
        }
        if (toolName.contains("assert") || toolName.contains("verify"))
        {
            return inst.contains("verify") || inst.contains("assert") || inst.contains("ensure");
        }
        if (toolName.contains("navigate") || toolName.contains("open"))
        {
            return inst.contains("open") || inst.contains("navigate") || inst.contains("go to");
        }

        return false;
    }

    private static boolean isFormInputAction(final String toolName)
    {
        if (toolName == null)
        {
            return false;
        }
        final String clean = toolName.startsWith("browser_") ? toolName.substring("browser_".length()) : toolName;
        return "fill".equals(clean)
                || "fill_form".equals(clean)
                || "type".equals(clean)
                || "select".equals(clean)
                || "check".equals(clean)
                || "clear".equals(clean);
    }

    private static boolean isPageNavigatingAction(final String toolName)
    {
        if (toolName == null)
        {
            return false;
        }
        final String clean = toolName.startsWith("browser_") ? toolName.substring("browser_".length()) : toolName;
        return "navigate".equals(clean)
                || "back".equals(clean)
                || "forward".equals(clean)
                || "refresh".equals(clean)
                || "click".equals(clean);
    }

    private static boolean isDiscoveryTool(final String toolName)
    {
        if (toolName == null)
        {
            return false;
        }
        final String clean = toolName.startsWith("browser_") ? toolName.substring("browser_".length()) : toolName;
        return "query_dom".equals(clean)
                || "inspect".equals(clean)
                || "inspect_visual".equals(clean)
                || "mark_elements".equals(clean)
                || "request_context".equals(clean);
    }

    private static boolean isStoreTool(final String toolName)
    {
        if (toolName == null)
        {
            return false;
        }
        final String clean = toolName.startsWith("browser_") ? toolName.substring("browser_".length()) : toolName;
        return "store".equalsIgnoreCase(clean.trim());
    }

    private static boolean isBatchableTool(final String toolName)
    {
        return isFormInputAction(toolName) || isAssertionTool(toolName);
    }

    private static boolean isCohesiveBatch(final List<ToolCall> proposedCalls)
    {
        if (proposedCalls == null || proposedCalls.size() <= 1)
        {
            return false;
        }
        final int limit = "complete_step".equals(proposedCalls.get(proposedCalls.size() - 1).toolName())
                ? proposedCalls.size() - 1
                : proposedCalls.size();
        if (limit <= 1)
        {
            return false;
        }

        int storePrefixCount = 0;
        while (storePrefixCount < limit && isStoreTool(proposedCalls.get(storePrefixCount).toolName()))
        {
            storePrefixCount++;
        }

        if (storePrefixCount == 0)
        {
            for (int i = 0; i < limit; i++)
            {
                if (!isBatchableTool(proposedCalls.get(i).toolName()))
                {
                    return false;
                }
            }
            return true;
        }

        final int remaining = limit - storePrefixCount;
        if (remaining == 0)
        {
            return true;
        }
        if (remaining == 1)
        {
            final String tailName = proposedCalls.get(storePrefixCount).toolName();
            return tailName != null
                    && !"complete_step".equals(tailName)
                    && !"fail_step".equals(tailName)
                    && !"include".equals(tailName)
                    && !isDiscoveryTool(tailName);
        }
        for (int i = storePrefixCount; i < limit; i++)
        {
            if (!isBatchableTool(proposedCalls.get(i).toolName()))
            {
                return false;
            }
        }
        return true;
    }

    private static boolean isCohesiveFormInputBatch(final List<ToolCall> proposedCalls)
    {
        return isCohesiveBatch(proposedCalls);
    }

    private static boolean hasPlaceholderGuard(final ToolInterceptor interceptor)
    {
        if (interceptor instanceof ToolCallPlaceholderGuard)
        {
            return true;
        }
        if (interceptor instanceof final CompositeToolInterceptor composite)
        {
            for (final ToolInterceptor child : composite.getInterceptors())
            {
                if (hasPlaceholderGuard(child))
                {
                    return true;
                }
            }
        }
        return false;
    }

    private SanitizationContext createStepSanitizationContext(
            final ExecutionContext context,
            final PlaybookStep step,
            final SessionData sessionData)
    {
        if (sessionData == null)
        {
            return null;
        }
        if (step != null)
        {
            return SanitizationContext.forStep(step, sessionData);
        }
        return SanitizationContext.forExecutionContext(context, sessionData, hasPlaceholderGuard(this.interceptor));
    }

    private void appendActiveSessionVariablesSection(
            final StringBuilder userPrompt,
            final ExecutionContext context,
            final PlaybookStep step,
            final SessionData activeSessionData,
            final Set<String> stepTemplateRefs)
    {
        if (activeSessionData == null)
        {
            return;
        }

        final Map<String, Object> nonSensitiveValues = new LinkedHashMap<>();
        final Set<String> sensitiveKeys = new LinkedHashSet<>();

        final boolean strictWhenStepAbsent = hasPlaceholderGuard(this.interceptor);
        final SanitizationContext stepCtx = step != null
            ? SanitizationContext.forStep(step, activeSessionData)
            : SanitizationContext.forExecutionContext(context, activeSessionData, strictWhenStepAbsent);

        final Set<String> candidateKeys = new LinkedHashSet<>(stepCtx.explicitStepVariables());
        if (stepTemplateRefs != null)
        {
            candidateKeys.addAll(stepTemplateRefs);
        }
        for (final String storedKey : stepCtx.storedVariables())
        {
            if (storedKey != null && !storedKey.startsWith("_") && !storedKey.startsWith("neodymium."))
            {
                candidateKeys.add(storedKey);
            }
        }
        if (step == null && !stepCtx.strictStepScoped())
        {
            for (final String guardedKey : activeSessionData.getGuardedDataMap().keySet())
            {
                if (guardedKey != null && !guardedKey.startsWith("_") && !guardedKey.startsWith("neodymium."))
                {
                    candidateKeys.add(guardedKey);
                }
            }
        }

        for (final String key : candidateKeys)
        {
            if (key == null || key.isBlank())
            {
                continue;
            }
            final DataEntry entry = activeSessionData.getEntry(key);
            if (entry == null)
            {
                continue;
            }
            if (SanitizationContext.embedsSensitiveData(entry, activeSessionData))
            {
                sensitiveKeys.add(key);
            }
            else
            {
                final Object rawVal = entry.value();
                final Object displayVal = rawVal instanceof final String str && str.contains("${")
                    ? activeSessionData.resolveAvailableNonSensitiveVariables(str)
                    : rawVal;
                nonSensitiveValues.put(key, displayVal);
            }
        }

        final List<String> eligibleKeys = new ArrayList<>(nonSensitiveValues.size() + sensitiveKeys.size());
        eligibleKeys.addAll(nonSensitiveValues.keySet());
        eligibleKeys.addAll(sensitiveKeys);
        if (eligibleKeys.isEmpty())
        {
            return;
        }

        userPrompt.append("### Active Session Variables:\n");
        Collections.sort(eligibleKeys);
        for (final String key : eligibleKeys)
        {
            if (sensitiveKeys.contains(key))
            {
                userPrompt.append("- ").append(key).append(": (sensitive — pass ${").append(key).append("} verbatim)\n");
            }
            else
            {
                userPrompt.append("- ").append(key).append(": \"").append(escapeSessionVariableValue(nonSensitiveValues.get(key))).append("\"\n");
            }
        }
        userPrompt.append("When referencing session variables in tool calls, use ${variableName} syntax (e.g. ${").append(eligibleKeys.get(0)).append("}).\n");

        if (stepTemplateRefs != null && !stepTemplateRefs.isEmpty())
        {
            final List<String> referencedVars = new ArrayList<>();
            boolean hasSensitiveRef = false;
            for (final String key : eligibleKeys)
            {
                if (stepTemplateRefs.contains(key))
                {
                    referencedVars.add(key);
                    if (sensitiveKeys.contains(key))
                    {
                        hasSensitiveRef = true;
                    }
                }
            }
            if (!referencedVars.isEmpty())
            {
                userPrompt.append("Current step references session variable(s): ");
                for (int i = 0; i < referencedVars.size(); i++)
                {
                    if (i > 0)
                    {
                        userPrompt.append(", ");
                    }
                    userPrompt.append("${").append(referencedVars.get(i)).append("}");
                }
                userPrompt.append(". Prefer using these exact ${variableName} placeholders in matching data/URL/quoted-text tool arguments (never in unquoted CSS/XPath tag or attribute names). For count assertions against a stored variable, pass compareToVariable: \"<variableName>\" in 'assert_count' instead of hardcoding its numeric value in 'count'.");
                if (hasSensitiveRef)
                {
                    userPrompt.append(" Pass sensitive ${variableName} placeholders verbatim with ${...} braces in tool arguments (never strip ${} or substitute placeholder text).");
                }
                userPrompt.append("\n");
            }
        }
        userPrompt.append("\n");
    }

    public static Action mapToolCallToAction(final ToolCall call)
    {
        return Action.fromToolCall(call);
    }

    List<ToolDefinition> filterTools(
        final boolean isVisual,
        final ExecutionContext context
    )
    {
        final List<ToolDefinition> defs = new ArrayList<>();
        final boolean hasInteractive = hasInteractiveMilestones(context);
        final boolean isVisualAssertion = isVisual && !hasInteractive;

        final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
        final boolean hasMultipleTabs;
        boolean alertPresent = false;
        if (driver != null)
        {
            Set<String> handles = null;
            try
            {
                handles = driver.getWindowHandles();
            }
            catch (final Exception ignored)
            {
            }
            hasMultipleTabs = handles != null && handles.size() > 1;
            alertPresent = BrowserToolProvider.isAlertPresent(driver);
        }
        else
        {
            hasMultipleTabs = false;
        }

        final String instruction = context != null
                ? (String) context.getTransientData().getOrDefault(ExecutionContext.KEY_CURRENT_INSTRUCTION, "")
                : "";
        final String rawInstruction = context != null
                ? (String) context.getTransientData().get("KEY_CURRENT_STEP_RAW_INSTRUCTION")
                : null;
        final Object stepObj = context != null
                ? context.getTransientData().get(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP)
                : null;
        final PlaybookStep step = stepObj instanceof final PlaybookStep ps ? ps : null;
        final String stepInstruction = step != null && step.getInstruction() != null ? step.getInstruction() : "";
        final StringBuilder combinedBuilder = new StringBuilder();
        if (instruction != null)
        {
            combinedBuilder.append(instruction).append(" ");
        }
        if (rawInstruction != null)
        {
            combinedBuilder.append(rawInstruction).append(" ");
        }
        combinedBuilder.append(stepInstruction);

        if (context != null)
        {
            @SuppressWarnings("unchecked")
            final List<String> milestones = (List<String>) context.getTransientData().get(ExecutionContext.KEY_INTERNAL_MILESTONES);
            if (milestones != null)
            {
                for (final String milestone : milestones)
                {
                    if (milestone != null)
                    {
                        combinedBuilder.append(" ").append(milestone);
                    }
                }
            }
        }
        final String effectiveInstructionText = combinedBuilder.toString().toLowerCase(Locale.ROOT);

        for (final ToolDefinition def : resolveEffectiveToolRegistry(context).getDefinitions())
        {
            final String name = def.name();
            final String clean = name.startsWith("browser_") ? name.substring("browser_".length()) : name;

            // Pure visual assertions omit mutating tools (except scroll for viewport repositioning)
            if (isVisualAssertion && !hasInteractive && isMutatingTool(name) && !"scroll".equals(clean))
            {
                continue;
            }

            // Pure visual assertions omit DOM querying/text matching tools, DOM context escalation, and fail_step
            // so Stage 1 stays strictly viewport-prep and Stage 2 (VerifyOperationStep) always runs visual diagnostics
            if (isVisualAssertion && !hasInteractive
                    && (isDomMatchingTool(name) || "request_context".equals(clean) || "fail_step".equals(clean)))
            {
                continue;
            }

            // Omit tab/window tools if only 1 tab exists
            if (!hasMultipleTabs && isTabOrWindowTool(clean))
            {
                continue;
            }

            // Omit alert tools if no alert is open
            if (!alertPresent && "handle_alert".equals(clean))
            {
                continue;
            }

            // Omit exotic specialized tools on standard steps unless demanded by instruction
            if (isExoticTool(clean) && !isExoticToolDemanded(clean, effectiveInstructionText))
            {
                continue;
            }

            defs.add(def);
        }
        return Collections.unmodifiableList(defs);
    }

    private static boolean isExoticToolDemanded(final String clean, final String instructionText)
    {
        return switch (clean)
        {
            case "clear_cookies" -> instructionText.contains("cookie") || instructionText.contains("cookies") || instructionText.contains("session");
            case "clear" -> instructionText.contains("clear");
            case "upload_file" -> instructionText.contains("upload") || instructionText.contains("file") || instructionText.contains("attach");
            case "drag", "drag_to" -> instructionText.contains("drag") || instructionText.contains("drop");
            case "execute_script" -> instructionText.contains("script") || instructionText.contains("javascript") || instructionText.contains("exec");
            default -> false;
        };
    }

    private static boolean isTabOrWindowTool(final String clean)
    {
        return "list_tabs".equals(clean)
                || "switch_tab".equals(clean)
                || "close_tab".equals(clean)
                || "switch_window".equals(clean);
    }

    private static boolean isExoticTool(final String clean)
    {
        return "upload_file".equals(clean)
                || "drag".equals(clean)
                || "drag_to".equals(clean)
                || "clear_cookies".equals(clean)
                || "clear".equals(clean)
                || "execute_script".equals(clean);
    }

    private static final Pattern VERIFICATION_PREFIX_PATTERN = Pattern.compile(
            "(?i)^(assert|verify|confirm|validate|ensure|check\\s+that)\\b");

    private static boolean isInteractiveActionInstruction(final String rawInstruction, final String instruction, final PlaybookStep step)
    {
        if (step != null && step.hasInteractiveSubSteps())
        {
            return true;
        }
        final String text = instruction != null && !instruction.isBlank() ? instruction : rawInstruction;
        if (text == null || text.isBlank())
        {
            return false;
        }
        final String trimmed = text.trim();
        if (VERIFICATION_PREFIX_PATTERN.matcher(trimmed).find())
        {
            return false;
        }
        return PlaybookStep.INTERACTIVE_ACTION_PATTERN.matcher(trimmed).find();
    }

    /**
     * Determines whether the current execution context represents an assertion/verification step
     * whose failures should surface as {@link AssertionError} rather than {@link ConclusiveFailureException}.
     *
     * @param step the active {@link PlaybookStep}, if present
     * @param instruction the resolved step instruction
     * @param rawInstruction the raw step instruction prior to tag stripping
     * @param hasUnresolvedAssertion whether an assertion tool previously failed in this step loop
     * @param hasActionToolFailed whether a mutating action tool previously failed in this step loop
     * @return {@code true} if the current step is an assertion/verification step
     */
    private static boolean isAssertionStepContext(
            final PlaybookStep step,
            final String instruction,
            final String rawInstruction,
            final boolean hasUnresolvedAssertion,
            final boolean hasActionToolFailed)
    {
        if (step != null && step.isAssertionStep())
        {
            return true;
        }
        if (instruction != null && VERIFICATION_PREFIX_PATTERN.matcher(instruction.trim()).find())
        {
            return true;
        }
        if (rawInstruction != null && VERIFICATION_PREFIX_PATTERN.matcher(rawInstruction.trim()).find())
        {
            return true;
        }
        return hasUnresolvedAssertion
                && !hasActionToolFailed
                && !isInteractiveActionInstruction(rawInstruction, instruction, step);
    }

    private static boolean matchesTarget(final String instruction, final String failedTarget, final String callSelector)
    {
        if (failedTarget == null || callSelector == null)
        {
            return true;
        }
        if (callSelector.startsWith("marker:") || callSelector.startsWith("coord:"))
        {
            return true;
        }
        if (failedTarget.equalsIgnoreCase(callSelector))
        {
            return true;
        }
        if (instruction != null && instruction.contains(failedTarget))
        {
            return callSelector.contains(failedTarget) || failedTarget.contains(callSelector);
        }
        return true;
    }

    private static boolean hasInteractiveMilestones(final ExecutionContext context)
    {
        if (context == null)
        {
            return false;
        }
        final Object stepObj = context.getTransientData().get(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP);
        if (stepObj instanceof final PlaybookStep step && step.hasInteractiveSubSteps())
        {
            return true;
        }
        @SuppressWarnings("unchecked")
        final List<String> milestones = (List<String>) context.getTransientData().get(ExecutionContext.KEY_INTERNAL_MILESTONES);
        if (milestones != null)
        {
            for (final String ms : milestones)
            {
                if (ms != null && PlaybookStep.INTERACTIVE_ACTION_PATTERN.matcher(ms).find())
                {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isMutatingTool(final String name)
    {
        if (name == null)
        {
            return false;
        }
        String clean = name;
        if (clean.startsWith("browser_"))
        {
            clean = clean.substring("browser_".length());
        }
        else if (clean.startsWith("mock_"))
        {
            clean = clean.substring("mock_".length());
        }
        return "click".equals(clean)
                || "hover".equals(clean)
                || "fill".equals(clean)
                || "fill_form".equals(clean)
                || "type".equals(clean)
                || "check".equals(clean)
                || "upload_file".equals(clean)
                || "handle_alert".equals(clean)
                || "switch_window".equals(clean)
                || "switch_tab".equals(clean)
                || "close_tab".equals(clean)
                || "select".equals(clean)
                || "clear".equals(clean)
                || "clear_cookies".equals(clean)
                || "back".equals(clean)
                || "forward".equals(clean)
                || "refresh".equals(clean)
                || "press_key".equals(clean)
                || "execute_script".equals(clean)
                || "drag".equals(clean)
                || "drag_to".equals(clean)
                || "scroll".equals(clean)
                || "navigate".equals(clean);
    }

    private static boolean isDomMatchingTool(final String name)
    {
        if (name == null)
        {
            return false;
        }
        final String clean = name.startsWith("browser_") ? name.substring("browser_".length()) : name;
        return "query_dom".equals(clean)
                || "assert_text".equals(clean)
                || "assert_count".equals(clean)
                || "assert_element_state".equals(clean)
                || "assert_attribute".equals(clean)
                || "inspect".equals(clean);
    }

    private record ParsedCallsResult(List<ToolCall> calls, boolean isSingleShotAction) {}

    private ToolCall parseToolCallFromCandidate(final JsonNode candidate)
    {
        if (candidate == null || !candidate.isObject())
        {
            return null;
        }

        String toolName = null;
        JsonNode candidateArgs = null;
        if (candidate.hasNonNull("name"))
        {
            toolName = normalizeToolName(candidate.path("name").asText());
        }
        else if (candidate.hasNonNull("tool"))
        {
            toolName = normalizeToolName(candidate.path("tool").asText());
        }
        else if (candidate.hasNonNull("toolName"))
        {
            toolName = normalizeToolName(candidate.path("toolName").asText());
        }
        else if (candidate.hasNonNull("action"))
        {
            final String rawAction = candidate.path("action").asText().trim();
            final String rawLocator = candidate.hasNonNull("locator") ? candidate.path("locator").asText().trim()
                    : (candidate.hasNonNull("target") ? candidate.path("target").asText().trim() : "");
            if ("ASSERT".equalsIgnoreCase(rawAction))
            {
                if ("url".equalsIgnoreCase(rawLocator) || "currentUrl".equalsIgnoreCase(rawLocator) || "pageUrl".equalsIgnoreCase(rawLocator))
                {
                    toolName = "assert_url";
                }
                else if ("title".equalsIgnoreCase(rawLocator) || "pageTitle".equalsIgnoreCase(rawLocator))
                {
                    toolName = "assert_title";
                }
                else
                {
                    toolName = normalizeToolName(rawAction);
                }
            }
            else
            {
                toolName = normalizeToolName(rawAction);
            }
        }
        else if (candidate.isObject())
        {
            final Iterator<String> it = candidate.fieldNames();
            while (it.hasNext())
            {
                final String field = it.next();
                if (isKnownToolOrAction(field))
                {
                    toolName = normalizeToolName(field);
                    candidateArgs = candidate.path(field);
                    break;
                }
            }
        }

        if (toolName != null && !toolName.isBlank())
        {
            final JsonNode rawArgs;
            if (candidateArgs != null && candidateArgs.isObject())
            {
                rawArgs = candidateArgs;
            }
            else if (candidate.hasNonNull("arguments"))
            {
                rawArgs = candidate.path("arguments");
            }
            else if (candidate.hasNonNull("parameters"))
            {
                rawArgs = candidate.path("parameters");
            }
            else if (candidate.hasNonNull("args"))
            {
                rawArgs = candidate.path("args");
            }
            else
            {
                final ObjectNode inlined = candidate.deepCopy();
                inlined.remove("name");
                inlined.remove("tool");
                inlined.remove("toolName");
                inlined.remove("thought");
                inlined.remove("reasoning");
                inlined.remove("tool_call");
                inlined.remove("action");
                rawArgs = inlined;
            }

            final JsonNode args;
            if (rawArgs instanceof ObjectNode)
            {
                final ObjectNode obj = ((ObjectNode) rawArgs).deepCopy();
                if (obj.hasNonNull("target") && !obj.hasNonNull("selector"))
                {
                    obj.put("selector", obj.path("target").asText());
                }
                if (obj.hasNonNull("locator") && !obj.hasNonNull("selector"))
                {
                    obj.put("selector", obj.path("locator").asText());
                }
                if (obj.hasNonNull("selector") && !obj.hasNonNull("target"))
                {
                    obj.put("target", obj.path("selector").asText());
                }
                if (obj.hasNonNull("locator") && !obj.hasNonNull("target"))
                {
                    obj.put("target", obj.path("locator").asText());
                }
                if (obj.hasNonNull("value") && !obj.path("value").asText().isBlank() && !obj.hasNonNull("text"))
                {
                    obj.put("text", obj.path("value").asText());
                }
                if (obj.hasNonNull("value") && !obj.path("value").asText().isBlank() && !obj.hasNonNull("expectedText"))
                {
                    obj.put("expectedText", obj.path("value").asText());
                }
                if (obj.hasNonNull("value") && !obj.path("value").asText().isBlank() && !obj.hasNonNull("url"))
                {
                    obj.put("url", obj.path("value").asText());
                }
                if ("assert_url".equals(toolName) || "browser_assert_url".equals(toolName))
                {
                    if (obj.hasNonNull("value") && !obj.path("value").asText().isBlank())
                    {
                        obj.put("expectedUrl", obj.path("value").asText());
                    }
                    else if (obj.hasNonNull("text") && !obj.path("text").asText().isBlank())
                    {
                        obj.put("expectedUrl", obj.path("text").asText());
                    }
                    else if (obj.hasNonNull("url") && !obj.path("url").asText().isBlank() && !"url".equalsIgnoreCase(obj.path("url").asText()))
                    {
                        obj.put("expectedUrl", obj.path("url").asText());
                    }
                }
                if ("assert_title".equals(toolName) || "browser_assert_title".equals(toolName))
                {
                    if (obj.hasNonNull("value") && !obj.path("value").asText().isBlank())
                    {
                        obj.put("expectedTitle", obj.path("value").asText());
                    }
                    else if (obj.hasNonNull("text") && !obj.path("text").asText().isBlank())
                    {
                        obj.put("expectedTitle", obj.path("text").asText());
                    }
                    else if (obj.hasNonNull("title") && !obj.path("title").asText().isBlank())
                    {
                        obj.put("expectedTitle", obj.path("title").asText());
                    }
                }
                final String targetStr = obj.hasNonNull("target") ? obj.path("target").asText()
                        : (obj.hasNonNull("locator") ? obj.path("locator").asText() : "");
                final ClickAction.CoordinateTarget coord = ClickAction.parseCoordinateTarget(targetStr);
                if (coord != null)
                {
                    obj.put("x", coord.x());
                    obj.put("y", coord.y());
                    if (coord.anchorSelector() != null && !coord.anchorSelector().isBlank())
                    {
                        obj.put("selector", coord.anchorSelector());
                    }
                }
                if (obj.hasNonNull("value") && !obj.path("value").asText().isBlank() && !obj.hasNonNull("filePath"))
                {
                    obj.put("filePath", obj.path("value").asText());
                }
                if (obj.hasNonNull("file") && !obj.hasNonNull("filePath"))
                {
                    obj.put("filePath", obj.path("file").asText());
                }
                if (obj.hasNonNull("path") && !obj.hasNonNull("filePath"))
                {
                    obj.put("filePath", obj.path("path").asText());
                }
                if (obj.hasNonNull("containerSelector") && !obj.hasNonNull("container"))
                {
                    obj.put("container", obj.path("containerSelector").asText());
                }
                if (obj.hasNonNull("scrollContainer") && !obj.hasNonNull("container"))
                {
                    obj.put("container", obj.path("scrollContainer").asText());
                }
                if ("browser_press_key".equals(toolName) || "press_key".equalsIgnoreCase(toolName) || "key_press".equalsIgnoreCase(toolName))
                {
                    if (obj.hasNonNull("value") && !obj.hasNonNull("key"))
                    {
                        obj.put("key", obj.path("value").asText());
                    }
                    if (obj.hasNonNull("keyName") && !obj.hasNonNull("key"))
                    {
                        obj.put("key", obj.path("keyName").asText());
                    }
                    if (obj.hasNonNull("key_name") && !obj.hasNonNull("key"))
                    {
                        obj.put("key", obj.path("key_name").asText());
                    }
                }
                if ("browser_handle_alert".equals(toolName) || "handle_alert".equalsIgnoreCase(toolName) || "alert".equalsIgnoreCase(toolName))
                {
                    if (obj.hasNonNull("target") && !obj.hasNonNull("promptText"))
                    {
                        final String tVal = obj.path("target").asText().trim();
                        if (!tVal.matches("(?i)^(accept|dismiss|ok|cancel|alert|confirm|prompt)$") && !tVal.isBlank())
                        {
                            obj.put("promptText", tVal);
                        }
                    }
                    if (obj.hasNonNull("locator") && !obj.hasNonNull("promptText"))
                    {
                        final String lVal = obj.path("locator").asText().trim();
                        if (!lVal.matches("(?i)^(accept|dismiss|ok|cancel|alert|confirm|prompt)$") && !lVal.isBlank())
                        {
                            obj.put("promptText", lVal);
                        }
                    }
                    if (obj.hasNonNull("value"))
                    {
                        final String val = obj.path("value").asText().trim();
                        if ("accept".equalsIgnoreCase(val) || "dismiss".equalsIgnoreCase(val) || "ok".equalsIgnoreCase(val) || "cancel".equalsIgnoreCase(val))
                        {
                            if (!obj.hasNonNull("action"))
                            {
                                obj.put("action", "cancel".equalsIgnoreCase(val) ? "dismiss" : val.toLowerCase());
                            }
                            obj.remove("text");
                        }
                        else if (!obj.hasNonNull("promptText") && !val.isBlank())
                        {
                            obj.put("promptText", val);
                        }
                    }
                    if (obj.hasNonNull("text"))
                    {
                        final String textVal = obj.path("text").asText().trim();
                        if ("accept".equalsIgnoreCase(textVal) || "dismiss".equalsIgnoreCase(textVal) || "ok".equalsIgnoreCase(textVal) || "cancel".equalsIgnoreCase(textVal))
                        {
                            if (!obj.hasNonNull("action"))
                            {
                                obj.put("action", "cancel".equalsIgnoreCase(textVal) ? "dismiss" : textVal.toLowerCase());
                            }
                            obj.remove("text");
                        }
                    }
                    if (obj.hasNonNull("prompt") && !obj.hasNonNull("promptText"))
                    {
                        obj.put("promptText", obj.path("prompt").asText());
                    }
                    if (obj.hasNonNull("text") && !obj.hasNonNull("promptText"))
                    {
                        final String textVal = obj.path("text").asText().trim();
                        if (!"accept".equalsIgnoreCase(textVal) && !"dismiss".equalsIgnoreCase(textVal) && !"ok".equalsIgnoreCase(textVal) && !"cancel".equalsIgnoreCase(textVal))
                        {
                            obj.put("promptText", textVal);
                        }
                    }
                }
                if ("browser_scroll".equals(toolName) || "scroll".equalsIgnoreCase(toolName))
                {
                    if (!obj.hasNonNull("container") && obj.hasNonNull("target") && !obj.path("target").asText().isBlank())
                    {
                        obj.put("container", obj.path("target").asText());
                    }
                    if (!obj.hasNonNull("direction") && obj.hasNonNull("value"))
                    {
                        final String val = obj.path("value").asText().trim().toLowerCase();
                        if (val.matches("^(down|up|top|bottom|left|right)$"))
                        {
                            obj.put("direction", val);
                        }
                    }
                    if (!obj.hasNonNull("yOffset") && obj.hasNonNull("value"))
                    {
                        final String val = obj.path("value").asText().trim();
                        if (val.matches("^-?\\d+$"))
                        {
                            try
                            {
                                obj.put("yOffset", Integer.parseInt(val));
                            }
                            catch (final Exception ignored)
                            {
                            }
                        }
                    }
                }
                if ("browser_drag".equals(toolName) || "drag".equalsIgnoreCase(toolName))
                {
                    if (obj.hasNonNull("target") && !obj.hasNonNull("selector"))
                    {
                        obj.put("selector", obj.path("target").asText());
                    }
                    if (obj.hasNonNull("source") && !obj.hasNonNull("selector"))
                    {
                        obj.put("selector", obj.path("source").asText());
                    }
                    if (obj.hasNonNull("offsetX") && !obj.hasNonNull("xOffset"))
                    {
                        obj.put("xOffset", obj.path("offsetX").asInt());
                    }
                    if (obj.hasNonNull("deltaX") && !obj.hasNonNull("xOffset"))
                    {
                        obj.put("xOffset", obj.path("deltaX").asInt());
                    }
                    if (obj.hasNonNull("offsetY") && !obj.hasNonNull("yOffset"))
                    {
                        obj.put("yOffset", obj.path("offsetY").asInt());
                    }
                    if (obj.hasNonNull("deltaY") && !obj.hasNonNull("yOffset"))
                    {
                        obj.put("yOffset", obj.path("deltaY").asInt());
                    }
                    if (obj.hasNonNull("value"))
                    {
                        final String val = obj.path("value").asText().trim();
                        if (val.contains(","))
                        {
                            final String[] parts = val.split(",");
                            try
                            {
                                if (!obj.hasNonNull("xOffset"))
                                {
                                    obj.put("xOffset", Integer.parseInt(parts[0].trim()));
                                }
                                if (!obj.hasNonNull("yOffset"))
                                {
                                    obj.put("yOffset", Integer.parseInt(parts[1].trim()));
                                }
                            }
                            catch (final Exception ignored)
                            {
                            }
                        }
                    }
                }
                if ("browser_drag_to".equals(toolName) || "drag_to".equalsIgnoreCase(toolName) || "drag_and_drop".equalsIgnoreCase(toolName))
                {
                    if (obj.hasNonNull("sourceSelector") && !obj.hasNonNull("source"))
                    {
                        obj.put("source", obj.path("sourceSelector").asText());
                    }
                    if (obj.hasNonNull("from") && !obj.hasNonNull("source"))
                    {
                        obj.put("source", obj.path("from").asText());
                    }
                    if (obj.hasNonNull("selector") && !obj.hasNonNull("source"))
                    {
                        obj.put("source", obj.path("selector").asText());
                    }
                    if (obj.hasNonNull("targetSelector") && !obj.hasNonNull("target"))
                    {
                        obj.put("target", obj.path("targetSelector").asText());
                    }
                    if (obj.hasNonNull("to") && !obj.hasNonNull("target"))
                    {
                        obj.put("target", obj.path("to").asText());
                    }
                    if (obj.hasNonNull("destination") && !obj.hasNonNull("target"))
                    {
                        obj.put("target", obj.path("destination").asText());
                    }
                    if (obj.hasNonNull("value") && !obj.hasNonNull("target"))
                    {
                        final String val = obj.path("value").asText().trim();
                        if (!val.isBlank())
                        {
                            obj.put("target", val);
                        }
                    }
                }
                if ("browser_navigate".equals(toolName) || "navigate".equalsIgnoreCase(toolName))
                {
                    if (!obj.hasNonNull("url") || obj.path("url").asText().isBlank())
                    {
                        if (obj.hasNonNull("target") && !obj.path("target").asText().isBlank())
                        {
                            obj.put("url", obj.path("target").asText());
                        }
                        else if (obj.hasNonNull("locator") && !obj.path("locator").asText().isBlank())
                        {
                            obj.put("url", obj.path("locator").asText());
                        }
                        else if (obj.hasNonNull("value") && !obj.path("value").asText().isBlank())
                        {
                            obj.put("url", obj.path("value").asText());
                        }
                    }
                }
                if ("browser_store".equals(toolName) || "store".equalsIgnoreCase(toolName))
                {
                    if (!obj.hasNonNull("variableName") || obj.path("variableName").asText().isBlank())
                    {
                        if (obj.hasNonNull("variable") && !obj.path("variable").asText().isBlank())
                        {
                            obj.put("variableName", obj.path("variable").asText().trim());
                        }
                        else if (obj.hasNonNull("name") && !obj.path("name").asText().isBlank())
                        {
                            obj.put("variableName", obj.path("name").asText().trim());
                        }
                        else if (obj.hasNonNull("key") && !obj.path("key").asText().isBlank())
                        {
                            obj.put("variableName", obj.path("key").asText().trim());
                        }
                        else if (obj.hasNonNull("value") && !obj.path("value").asText().isBlank())
                        {
                            final boolean hasSelector = (obj.hasNonNull("selector") && !obj.path("selector").asText().isBlank())
                                    || (obj.hasNonNull("locator") && !obj.path("locator").asText().isBlank())
                                    || (obj.hasNonNull("target") && !obj.path("target").asText().isBlank());
                            if (hasSelector)
                            {
                                obj.put("variableName", obj.path("value").asText().trim());
                                obj.remove("value");
                                obj.remove("text");
                            }
                        }
                    }
                }
                args = obj;
            }
            else
            {
                args = rawArgs;
            }
            return new ToolCall(UUID.randomUUID().toString(), toolName, args);
        }
        return null;
    }

    private ParsedCallsResult parseLlmToolCalls(final String content)
    {
        if (content == null || content.isBlank())
        {
            return null;
        }

        try
        {
            final String json = LlmResponseSanitizer.extractJson(content);
            if (json == null || json.isBlank())
            {
                return null;
            }

            final JsonNode root = MAPPER.readTree(json);

            // Handle legacy actions array: { "actions": [ { ... } ] }
            if (root.hasNonNull("actions") && root.path("actions").isArray() && root.path("actions").size() > 0)
            {
                final List<ToolCall> calls = new ArrayList<>();
                for (final JsonNode actNode : root.path("actions"))
                {
                    final ToolCall call = parseToolCallFromCandidate(actNode);
                    if (call != null)
                    {
                        calls.add(call);
                    }
                }
                if (!calls.isEmpty())
                {
                    return new ParsedCallsResult(calls, true);
                }
            }

            // Handle root with single "action" field
            if (root.hasNonNull("action"))
            {
                final ToolCall call = parseToolCallFromCandidate(root);
                if (call != null)
                {
                    return new ParsedCallsResult(List.of(call), true);
                }
            }

            // Handle root array: [ { ... } ]
            if (root.isArray() && root.size() > 0)
            {
                final List<ToolCall> calls = new ArrayList<>();
                for (final JsonNode elem : root)
                {
                    final ToolCall call = parseToolCallFromCandidate(elem);
                    if (call != null)
                    {
                        calls.add(call);
                    }
                }
                if (!calls.isEmpty())
                {
                    return new ParsedCallsResult(calls, false);
                }
            }

            if (root.hasNonNull("tool_calls") && root.path("tool_calls").isArray() && root.path("tool_calls").size() > 0)
            {
                final List<ToolCall> calls = new ArrayList<>();
                for (final JsonNode elem : root.path("tool_calls"))
                {
                    final ToolCall call = parseToolCallFromCandidate(elem);
                    if (call != null)
                    {
                        calls.add(call);
                    }
                }
                if (!calls.isEmpty())
                {
                    return new ParsedCallsResult(calls, false);
                }
            }

            if (root.hasNonNull("tool_call"))
            {
                final ToolCall call = parseToolCallFromCandidate(root.path("tool_call"));
                if (call != null)
                {
                    return new ParsedCallsResult(List.of(call), false);
                }
            }

            final ToolCall single = parseToolCallFromCandidate(root);
            if (single != null)
            {
                return new ParsedCallsResult(List.of(single), false);
            }
        }
        catch (final Exception e)
        {
            LOGGER.debug("Could not parse LLM output as structured tool call: {}", e.getMessage());
        }
        return null;
    }

    ToolCall parseLlmToolCall(final String content)
    {
        final ParsedCallsResult res = parseLlmToolCalls(content);
        return res != null && res.calls() != null && !res.calls().isEmpty() ? res.calls().get(0) : null;
    }

    private static String stripNamespacePrefix(final String toolName)
    {
        if (toolName == null)
        {
            return null;
        }
        final int colonIdx = toolName.indexOf(':');
        return colonIdx >= 0 ? toolName.substring(colonIdx + 1) : toolName;
    }

    private boolean isKnownToolOrAction(final String rawName)
    {
        if (rawName == null || rawName.isBlank())
        {
            return false;
        }
        final String name = stripNamespacePrefix(rawName.trim()).toLowerCase(Locale.ROOT);
        final String clean = name.startsWith("browser_") ? name.substring("browser_".length()) : name;
        final ToolRegistry effectiveRegistry = resolveEffectiveToolRegistry(ExecutionContext.getActiveContext());
        return "complete_step".equals(clean) || "fail_step".equals(clean) || "click".equals(clean)
                || "fill".equals(clean) || "fill_form".equals(clean) || "type".equals(clean)
                || "upload".equals(clean) || "upload_file".equals(clean)
                || "handle_alert".equals(clean) || "alert".equals(clean)
                || "switch_window".equals(clean) || "switch_tab".equals(clean)
                || "close_window".equals(clean) || "close_tab".equals(clean)
                || "list_tabs".equals(clean) || "tabs".equals(clean)
                || "navigate".equals(clean) || "hover".equals(clean)
                || "scroll".equals(clean) || "select".equals(clean) || "clear".equals(clean)
                || "clear_cookies".equals(clean) || "back".equals(clean) || "forward".equals(clean)
                || "refresh".equals(clean) || "wait".equals(clean) || "assert".equals(clean)
                || "assert_text".equals(clean) || "assert_title".equals(clean) || "assert_url".equals(clean)
                || "assert_count".equals(clean) || "assert_element_state".equals(clean) || "assert_state".equals(clean)
                || "assert_attribute".equals(clean) || "assert_attr".equals(clean)
                || "key_press".equals(clean) || "press_key".equals(clean)
                || "drag".equals(clean) || "drag_to".equals(clean) || "drag_and_drop".equals(clean)
                || "check".equals(clean) || "store".equals(clean) || "branch".equals(clean)
                || "include".equals(clean) || "java_method".equals(clean)
                || "screenshot".equals(clean) || "take_screenshot".equals(clean)
                || "inspect_visual".equals(clean) || "mark_elements".equals(clean) || "request_context".equals(clean)
                || "query_dom".equals(clean) || "inspect".equals(clean) || "execute_script".equals(clean)
                || effectiveRegistry.hasTool(name) || effectiveRegistry.hasTool(rawName.trim())
                || effectiveRegistry.hasTool(clean);
    }

    private static String normalizeToolName(final String rawName)
    {
        if (rawName == null)
        {
            return null;
        }
        final String name = stripNamespacePrefix(rawName.trim());
        final String lower = name.toLowerCase(Locale.ROOT);
        final String clean = lower.startsWith("browser_") ? lower.substring("browser_".length()) : lower;
        return switch (clean)
        {
            case "click" -> "click";
            case "check", "uncheck" -> "check";
            case "fill" -> "fill";
            case "fill_form" -> "fill_form";
            case "type" -> "type";
            case "upload", "upload_file" -> "upload_file";
            case "handle_alert", "alert" -> "handle_alert";
            case "switch_window", "switch_tab" -> "switch_tab";
            case "close_window", "close_tab" -> "close_tab";
            case "list_tabs", "tabs" -> "list_tabs";
            case "navigate", "open", "goto" -> "navigate";
            case "hover" -> "hover";
            case "scroll" -> "scroll";
            case "select" -> "select";
            case "clear" -> "clear";
            case "clear_cookies" -> "clear_cookies";
            case "back" -> "back";
            case "forward" -> "forward";
            case "refresh" -> "refresh";
            case "wait", "sleep" -> "wait";
            case "assert", "assert_text" -> "assert_text";
            case "assert_title" -> "assert_title";
            case "assert_url" -> "assert_url";
            case "assert_count" -> "assert_count";
            case "assert_element_state", "assert_state" -> "assert_element_state";
            case "assert_attribute", "assert_attr" -> "assert_attribute";
            case "drag" -> "drag";
            case "drag_to", "drag_and_drop" -> "drag_to";
            case "key_press", "press_key" -> "press_key";
            case "take_screenshot", "screenshot" -> "screenshot";
            case "inspect_visual" -> "inspect_visual";
            case "mark_elements", "mark" -> "mark_elements";
            case "request_context" -> "request_context";
            case "query_dom" -> "query_dom";
            case "inspect" -> "inspect";
            case "execute_script" -> "execute_script";
            case "store" -> "store";
            case "get_network_failures", "network_failures" -> "browser_get_network_failures";
            case "get_console_errors", "console_errors" -> "browser_get_console_errors";
            case "fail_step", "fail" -> "fail_step";
            case "none" -> "complete_step";
            default -> clean;
        };
    }

    private void recordAssertionFailureAndDispatch(
            final ToolCall effectiveCall,
            final String thought,
            final PlaybookStep step,
            final ExecutionContext context,
            final List<ToolCall> executedCalls,
            final List<Action> executedActions)
    {
        executedCalls.add(effectiveCall);
        final AiSession session = (AiSession) context.getTransientData().get(ExecutionContext.KEY_SESSION);
        if (session != null && session.getEventBus() != null)
        {
            Action mappedAction = mapToolCallToAction(effectiveCall);
            if ((mappedAction.getReasoning() == null || mappedAction.getReasoning().isBlank()) && thought != null && !thought.isBlank())
            {
                mappedAction = mappedAction.withReasoning(thought.trim());
            }
            final SessionData sessionData = context.getSessionData();
            final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
            final SanitizationContext stepSanitizationCtx = createStepSanitizationContext(context, step, sessionData);
            final Action canonicalAction = sessionData != null
                ? sanitizer.sanitize(mappedAction, sessionData, stepSanitizationCtx)
                : mappedAction;
            executedActions.add(canonicalAction);
            if (step != null)
            {
                step.setToolCalls(new ArrayList<>(executedCalls));
                step.setActions(new ArrayList<>(executedActions));
                if (step.hasSubSteps())
                {
                    partitionToolCallsAndActions(step.getSubSteps(), executedCalls, executedActions, false);
                }
            }
            session.getEventBus().dispatch(new ActionExecutedEvent(canonicalAction, false));
        }
    }

    private static void handleSingleShotUnresolvableVariable(
        final UnresolvableVariableException e,
        final ToolCall effectiveCall,
        final List<ToolCall> executedCalls,
        final List<ChatMessage> conversation,
        final LlmResponse response
    )
    {
        LOGGER.warn("⚠️ Unresolvable variable '{}' in single-shot action '{}'; falling back to interactive agent loop", e.getVariableName(), effectiveCall.toolName());
        final int executedBeforeFailure = executedCalls.size();
        final String executedSummary = executedBeforeFailure > 0
                ? executedCalls.stream().map(ToolCall::toolName).collect(Collectors.joining(", "))
                : "";
        final String priorInfo = executedBeforeFailure > 0
                ? executedBeforeFailure + " preceding action(s) (" + executedSummary + ") in this single-shot batch were already executed in the browser. Do not repeat them. "
                : "";
        final String feedbackMsg = priorInfo + "Action '" + effectiveCall.toolName()
                + "' execution failed: Unresolvable variable placeholder '${" + e.getVariableName()
                + "}'. Please resolve or store the variable first, or proceed using interactive tools.";
        conversation.add(ChatMessage.assistant(response != null && response.content() != null ? response.content() : ""));
        conversation.add(ChatMessage.user(feedbackMsg));
    }

    private static boolean isAssertionTool(final String toolName)
    {
        if (toolName == null)
        {
            return false;
        }
        final String name = stripNamespacePrefix(toolName.trim()).toLowerCase();
        return name.startsWith("assert") || name.startsWith("browser_assert");
    }

    /**
     * Checks whether the given throwable or any cause in its chain indicates a terminated or uncreated WebDriver session.
     *
     * @param throwable the throwable to inspect
     * @return {@code true} if a fatal session exception is present in the cause chain
     */
    private static boolean hasFatalSessionCause(final Throwable throwable)
    {
        Throwable current = throwable;
        int depth = 0;
        while (current != null && depth++ < 16)
        {
            if (current instanceof NoSuchSessionException || current instanceof SessionNotCreatedException)
            {
                return true;
            }
            final Throwable cause = current.getCause();
            if (cause == current)
            {
                break;
            }
            current = cause;
        }
        return false;
    }

    /**
     * Attempts to recover from a {@link NoSuchWindowException} by switching the active driver to the first still-open
     * browser window and resetting tracked frame state.
     *
     * @param driver the active WebDriver instance
     * @return {@code true} if the driver switched to an open window, {@code false} if no open windows remain or the session is dead
     */
    static boolean recoverOpenWindow(final WebDriver driver)
    {
        if (driver == null)
        {
            return false;
        }
        final Set<String> handles;
        try
        {
            handles = driver.getWindowHandles();
        }
        catch (final Exception e)
        {
            LOGGER.debug("Failed to inspect open window handles during NoSuchWindowException recovery: {}", e.getMessage());
            return false;
        }
        if (handles == null || handles.isEmpty())
        {
            return false;
        }
        for (final String handle : handles)
        {
            try
            {
                driver.switchTo().window(handle);
                try
                {
                    driver.switchTo().defaultContent();
                }
                catch (final UnhandledAlertException ignored)
                {
                    // Best effort: target window may have an open alert dialog
                }
                FrameContextManager.resetActiveFramePath();
                HoverStateManager.clear();
                return true;
            }
            catch (final NoSuchSessionException | SessionNotCreatedException e)
            {
                return false;
            }
            catch (final Exception ignored)
            {
                // Window handle may have closed concurrently; try next handle
            }
        }
        return false;
    }

    private static boolean isElementNotFoundFailure(final Throwable t)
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
        if (t.getCause() != null && isElementNotFoundFailure(t.getCause()))
        {
            return true;
        }
        final String msg = t.getMessage();
        if (msg != null)
        {
            final String lower = msg.toLowerCase(Locale.ROOT);
            if (lower.contains("target element not found in dom")
                    || lower.contains("no element exists matching this selector")
                    || lower.contains("element not found {"))
            {
                return true;
            }
            if (lower.startsWith("element not found") || lower.contains("nosuchelementexception"))
            {
                return true;
            }
        }
        return false;
    }

    private static String formatThrowableError(final Throwable cause, final Throwable root)
    {
        final String causeName = !cause.getClass().getSimpleName().isBlank()
                ? cause.getClass().getSimpleName()
                : cause.getClass().getName();
        final String causeMsg = cause.getMessage();
        final String causeDesc = causeName + (causeMsg != null && !causeMsg.isBlank() ? ": " + causeMsg : "");

        if (root == null || root == cause)
        {
            return causeDesc;
        }

        final String rootName = !root.getClass().getSimpleName().isBlank()
                ? root.getClass().getSimpleName()
                : root.getClass().getName();
        final String rootMsg = root.getMessage();
        final String rootDesc = rootName + (rootMsg != null && !rootMsg.isBlank() ? ": " + rootMsg : "");

        return causeDesc + " (Root cause: " + rootDesc + ")";
    }

    private static ToolRegistry createDefaultRegistry()
    {
        final ToolRegistry reg = new ToolRegistry();
        BrowserToolProvider.registerBrowserTools(reg);

        // Register built-in complete_step tool
        final ObjectNode completeSchema = MAPPER.createObjectNode();
        completeSchema.put("type", "object");
        completeSchema.putObject("properties")
                .putObject("summary")
                .put("type", "string")
                .put("description", "Summary of completed goal");
        reg.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition(
                    "complete_step",
                    "Signals that the goal for this step has been successfully achieved",
                    completeSchema
            );

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                return ToolResult.success(call.callId(), call.arguments().path("summary").asText("Completed"));
            }
        });

        // Register built-in fail_step tool
        final ObjectNode failSchema = MAPPER.createObjectNode();
        failSchema.put("type", "object");
        failSchema.putObject("properties")
                .putObject("reason")
                .put("type", "string")
                .put("description", "Clear QA explanation of why the step target is missing, unreachable, or blocked");
        failSchema.putArray("required").add("reason");
        reg.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition(
                    "fail_step",
                    "Signals that the step cannot be completed because the target element is missing, unreachable, or blocked by an error/challenge screen",
                    failSchema
            );

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                return ToolResult.error(call.callId(), call.arguments().path("reason").asText("Step failed"));
            }
        });

        return reg;
    }

    private static String extractFailStepReason(final JsonNode args, final String thought)
    {
        if (args != null)
        {
            for (final String key : List.of("reason", "message", "summary", "error", "value"))
            {
                if (args.hasNonNull(key) && !args.path(key).asText().isBlank())
                {
                    return args.path(key).asText().trim();
                }
            }
        }
        if (thought != null && !thought.isBlank())
        {
            return thought.trim();
        }
        return "Target element or expected page state is missing or blocked";
    }

    @SuppressWarnings("resource")
    private static AgentLoopLlmCaller createDefaultLlmCaller()
    {
        return (request, context) -> {
            final AiSession session = (AiSession) context.getTransientData().get(ExecutionContext.KEY_SESSION);
            if (session == null)
            {
                throw new IllegalStateException("No active AiSession found in ExecutionContext.");
            }
            final LlmCapability cap = request.attachments() != null && !request.attachments().isEmpty()
                    ? LlmCapability.VISION
                    : LlmCapability.TEXT_ONLY;
            final LlmProvider provider = session.getLlmRegistry().getProvider(cap);
            final String capName = cap.name();

            if (session.getEventBus() != null)
            {
                session.getEventBus().dispatch(new LlmRequestSentEvent(request, capName));
            }
            final long start = System.currentTimeMillis();
            final LlmResponse response = provider.chat(request);
            final long durationMs = System.currentTimeMillis() - start;
            if (session.getEventBus() != null)
            {
                session.getEventBus().dispatch(new LlmResponseReceivedEvent(request, response, durationMs, capName));
            }

            return response;
        };
    }

    private static void recordTurnMetrics(final ExecutionContext context, final LlmResponse response)
    {
        final Integer calls = (Integer) context.getTransientData().getOrDefault(ExecutionContext.KEY_TOTAL_LLM_CALLS, 0);
        context.getTransientData().put(ExecutionContext.KEY_TOTAL_LLM_CALLS, calls + 1);
        final Integer stdCalls = (Integer) context.getTransientData().getOrDefault(ExecutionContext.KEY_STANDARD_CALL_COUNT, 0);
        context.getTransientData().put(ExecutionContext.KEY_STANDARD_CALL_COUNT, stdCalls + 1);

        final TokenUsage newUsage = response != null ? response.tokenUsage() : null;
        if (newUsage != null)
        {
            final TokenUsage existing = (TokenUsage) context.getTransientData().get(ExecutionContext.KEY_STANDARD_TOKEN_USAGE);
            if (existing == null)
            {
                context.getTransientData().put(ExecutionContext.KEY_STANDARD_TOKEN_USAGE, newUsage);
            }
            else
            {
                context.getTransientData().put(ExecutionContext.KEY_STANDARD_TOKEN_USAGE, new TokenUsage(
                        existing.inputTokenCount() + newUsage.inputTokenCount(),
                        existing.outputTokenCount() + newUsage.outputTokenCount(),
                        existing.totalTokenCount() + newUsage.totalTokenCount(),
                        existing.cachedTokenCount() + newUsage.cachedTokenCount()));
            }

            final Object statsObj = context.getTransientData().get("KEY_CURRENT_STEP_STATS");
            if (statsObj instanceof final StepStats stats)
            {
                stats.addStandardCall(newUsage.inputTokenCount(), newUsage.outputTokenCount(), newUsage.cachedTokenCount());
            }
        }
    }

    private static long resolveDefaultTimeout()
    {
        try
        {
            return AiConfiguration.getInstance().getStepTimeoutSeconds();
        }
        catch (final Exception e)
        {
            return 60L;
        }
    }

    private static int resolveDefaultMaxTurns()
    {
        try
        {
            return AiConfiguration.getInstance().getStepMaxTurns();
        }
        catch (final Exception e)
        {
            return 15;
        }
    }

    private static int resolveDefaultMaxTokens()
    {
        try
        {
            return AiConfiguration.getInstance().getStepTokenBudget();
        }
        catch (final Exception e)
        {
            return 100_000;
        }
    }

    private static String prettyPrintJson(final JsonNode node)
    {
        if (node == null || node.isNull())
        {
            return "{}";
        }
        try
        {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(node);
        }
        catch (final Exception e)
        {
            return node.toString();
        }
    }

    private static String prettyPrintJson(final String rawJson)
    {
        if (rawJson == null || rawJson.isBlank())
        {
            return "{}";
        }
        try
        {
            final Object obj = MAPPER.readValue(rawJson, Object.class);
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(obj);
        }
        catch (final Exception e)
        {
            return rawJson;
        }
    }

    private static String indent(final String text, final String prefix)
    {
        if (text == null)
        {
            return "";
        }
        final String[] lines = text.split("\r?\n");
        final StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++)
        {
            sb.append(prefix).append(lines[i]);
            if (i < lines.length - 1)
            {
                sb.append("\n");
            }
        }
        return sb.toString();
    }

    private static String extractThought(final LlmResponse response)
    {
        if (response == null)
        {
            return null;
        }
        if (response.hasThinking())
        {
            return response.thinking().trim();
        }
        final String content = response.content();
        if (content == null || content.isBlank())
        {
            return null;
        }
        final String trimmed = content.trim();
        if (trimmed.startsWith("{") && trimmed.endsWith("}"))
        {
            try
            {
                final JsonNode node = MAPPER.readTree(trimmed);
                if (node.has("thought") && !node.path("thought").asText().isBlank())
                {
                    return node.path("thought").asText().trim();
                }
                if (node.has("reasoning") && !node.path("reasoning").asText().isBlank())
                {
                    return node.path("reasoning").asText().trim();
                }
                if (node.has("tool_call") || node.has("name") || node.has("actions"))
                {
                    if (node.has("actions") && node.path("actions").isArray() && !node.path("actions").isEmpty())
                    {
                        final JsonNode firstAction = node.path("actions").get(0);
                        if (firstAction.has("reasoning") && !firstAction.path("reasoning").asText().isBlank())
                        {
                            return firstAction.path("reasoning").asText().trim();
                        }
                    }
                    return null;
                }
            }
            catch (final Exception ignored)
            {
            }
        }
        return trimmed;
    }

    private static final Set<String> SENSITIVE_LOG_ARG_KEYS = Set.of(
            "password", "pass", "secret", "token", "apikey", "api_key", "authorization");

    private static final Pattern EMBEDDED_URL_CREDENTIALS_PATTERN = Pattern.compile(
            "(https?://)([^/?#\\s]+)@",
            Pattern.CASE_INSENSITIVE);

    private static void logToolCall(final ToolCall call, final SessionData sessionData)
    {
        final String toolName = call.toolName();
        final JsonNode args = call.arguments();
        if (args == null || args.isEmpty() || (args.isObject() && args.size() == 0))
        {
            LOGGER.info("🔧 Tool Call: {}()", toolName);
            return;
        }

        if (args.isObject() && args.size() == 1)
        {
            final String key = args.fieldNames().next();
            final JsonNode val = args.get(key);
            final String valStr = LlmSanitizerHelper.maskSensitiveForDisplay(formatToolCallArgForLog(key, val), sessionData);
            LOGGER.info("🔧 Tool Call: {}({}={})", toolName, key, valStr);
            return;
        }

        if (args.isObject() && args.size() <= 5)
        {
            LOGGER.info("🔧 Tool Call: {}", toolName);
            for (final Map.Entry<String, JsonNode> entry : args.properties())
            {
                final String valStr = LlmSanitizerHelper.maskSensitiveForDisplay(
                        formatToolCallArgForLog(entry.getKey(), entry.getValue()), sessionData);
                LOGGER.info("   • {}: {}", entry.getKey(), valStr);
            }
            return;
        }

        LOGGER.info("🔧 Tool Call: {}\n{}", toolName,
                indent(LlmSanitizerHelper.maskSensitiveForDisplay(prettyPrintJson(redactSensitiveArgsForLog(args)), sessionData), "   "));
    }

    /**
     * Builds a secret-safe thrashing warning message for two consecutive identical tool calls by masking
     * sensitive arguments and embedded URL {@code userInfo}.
     *
     * @param call the repeated tool call
     * @return formatted warning message safe for console logs and conversation history
     */
    static String buildThrashingWarningMessage(final ToolCall call)
    {
        final JsonNode redactedArgs = redactSensitiveArgsForLog(call.arguments());
        return "WARNING: Exact same tool call was executed twice in a row. Do NOT repeat tool '"
                + call.toolName() + "' with arguments " + redactedArgs
                + " again, or the step will terminate with a thrashing failure. Change your strategy or selector.";
    }

    /**
     * Formats a single tool-call argument value for console logging, masking sensitive keys,
     * nested sensitive values, and embedded URL {@code userInfo} unless the value is a
     * {@code ${...}} variable placeholder.
     *
     * @param key argument name
     * @param val argument JSON value
     * @return formatted, secret-safe string for logging
     */
    static String formatToolCallArgForLog(final String key, final JsonNode val)
    {
        if (val != null && val.isTextual())
        {
            final String text = val.asText();
            if (isSensitiveLogArgKey(key) && !text.isBlank() && !isPureVariablePlaceholder(text))
            {
                return "\"***\"";
            }
            return "\"" + redactEmbeddedUrlCredentials(text) + "\"";
        }
        if (isSensitiveLogArgKey(key) && val != null && !val.isNull() && !val.isContainerNode())
        {
            return "\"***\"";
        }
        if (val != null && (val.isObject() || val.isArray()))
        {
            return formatJsonValue(redactSensitiveArgsForLog(val));
        }
        return formatJsonValue(val);
    }

    /**
     * Recursively clones a JSON argument tree while masking sensitive string and primitive fields
     * and embedded URL {@code userInfo} credentials, keeping {@code ${...}} placeholders visible.
     *
     * @param args JSON arguments node
     * @return secret-safe JSON node for logging
     */
    static JsonNode redactSensitiveArgsForLog(final JsonNode args)
    {
        if (args == null)
        {
            return null;
        }
        if (args.isObject())
        {
            final ObjectNode copy = MAPPER.createObjectNode();
            for (final Map.Entry<String, JsonNode> entry : args.properties())
            {
                final String key = entry.getKey();
                final JsonNode value = entry.getValue();
                if (isSensitiveLogArgKey(key) && value != null && !value.isNull() && !value.isContainerNode()
                        && (!value.isTextual() || (!value.asText().isBlank() && !isPureVariablePlaceholder(value.asText()))))
                {
                    copy.put(key, "***");
                }
                else
                {
                    copy.set(key, redactSensitiveArgsForLog(value));
                }
            }
            return copy;
        }
        if (args.isArray())
        {
            final ArrayNode copy = MAPPER.createArrayNode();
            for (final JsonNode element : args)
            {
                copy.add(redactSensitiveArgsForLog(element));
            }
            return copy;
        }
        if (args.isTextual())
        {
            final String text = args.asText();
            final String redacted = redactEmbeddedUrlCredentials(text);
            return redacted.equals(text) ? args : MAPPER.getNodeFactory().textNode(redacted);
        }
        return args;
    }

    static String redactEmbeddedUrlCredentials(final String text)
    {
        if (text == null || !text.contains("://") || !text.contains("@") || isPureVariablePlaceholder(text))
        {
            return text;
        }
        final Matcher matcher = EMBEDDED_URL_CREDENTIALS_PATTERN.matcher(text);
        if (!matcher.find())
        {
            return text;
        }
        matcher.reset();
        final StringBuilder sb = new StringBuilder(text.length());
        while (matcher.find())
        {
            final String userInfo = matcher.group(2);
            final String replacement = containsOnlyPlaceholders(userInfo)
                    ? matcher.group(0)
                    : matcher.group(1) + "***@";
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private static boolean containsOnlyPlaceholders(final String userInfo)
    {
        final String withoutPlaceholders = userInfo.replaceAll("\\$\\{[^}]+}", "");
        return withoutPlaceholders.isEmpty() || ":".equals(withoutPlaceholders);
    }

    private static boolean isSensitiveLogArgKey(final String key)
    {
        return key != null && SENSITIVE_LOG_ARG_KEYS.contains(key.trim().toLowerCase(Locale.ROOT));
    }

    private static boolean isPureVariablePlaceholder(final String text)
    {
        final String trimmed = text.trim();
        return trimmed.startsWith("${") && trimmed.endsWith("}") && trimmed.indexOf('}') == trimmed.length() - 1;
    }

    private static String formatJsonValue(final JsonNode val)
    {
        if (val == null || val.isNull())
        {
            return "null";
        }
        if (val.isTextual())
        {
            return "\"" + val.asText() + "\"";
        }
        return val.toString();
    }

    private static void logToolResult(final String toolName, final String rawContent)
    {
        if (rawContent == null || rawContent.isBlank())
        {
            LOGGER.info("📥 Result [{}]: SUCCESS", toolName);
            return;
        }

        final String trimmed = rawContent.trim();
        if (trimmed.startsWith("{") && trimmed.endsWith("}"))
        {
            try
            {
                final JsonNode node = MAPPER.readTree(trimmed);
                final String status = node.path("status").asText("SUCCESS");
                final String icon = "SUCCESS".equalsIgnoreCase(status) ? "" : "❌ ";

                if (node.has("message"))
                {
                    LOGGER.info("📥 Result [{}]: {}{} - {}", toolName, icon, status, node.path("message").asText());
                    return;
                }
                if (node.has("error"))
                {
                    LOGGER.info("📥 Result [{}]: ❌ {} - {}", toolName, status, node.path("error").asText());
                    return;
                }
                if (node.has("matches") && node.path("matches").isArray())
                {
                    final JsonNode matches = node.path("matches");
                    final int count = matches.size();
                    if (count == 0)
                    {
                        LOGGER.info("📥 Result [{}]: {}{} - no matching elements found", toolName, icon, status);
                        return;
                    }
                    final StringBuilder sb = new StringBuilder();
                    sb.append(icon).append(status).append(" - found ").append(count).append(" match").append(count == 1 ? "" : "es").append(":");
                    for (int i = 0; i < Math.min(count, 5); i++)
                    {
                        final JsonNode m = matches.get(i);
                        final String sel = m.path("selector").asText("");
                        final String text = m.path("text").asText("");
                        final String snippet = text.length() > 60 ? text.substring(0, 57) + "..." : text;
                        sb.append("\n   • ").append(sel);
                        if (!snippet.isBlank())
                        {
                            sb.append(" (\"").append(snippet.replace("\n", " ").trim()).append("\")");
                        }
                    }
                    if (count > 5)
                    {
                        sb.append("\n   • ... and ").append(count - 5).append(" more");
                    }
                    LOGGER.info("📥 Result [{}]: {}", toolName, sb.toString());
                    return;
                }
                if (node.has("text"))
                {
                    final String text = node.path("text").asText();
                    final String targetInfo = node.has("target") ? " on '" + node.path("target").asText() + "'" : "";
                    if (!text.contains("\n") && text.length() < 120)
                    {
                        LOGGER.info("📥 Result [{}]: {}{} - text{}: \"{}\"", toolName, icon, status, targetInfo, text);
                    }
                    else
                    {
                        LOGGER.info("📥 Result [{}]: {}{} - text{}:\n{}", toolName, icon, status, targetInfo, indent(text, "   "));
                    }
                    return;
                }
                if (node.has("action"))
                {
                    final String act = node.path("action").asText();
                    if ("assert_text".equals(act) && node.has("target") && node.has("expected"))
                    {
                        final String tgt = node.path("target").asText();
                        final String exp = node.path("expected").asText();
                        LOGGER.info("📥 Result [{}]: {}{} - verified text \"{}\" on '{}'", toolName, icon, status, exp, tgt);
                        return;
                    }
                    if ("assert_element_state".equals(act) && node.has("target") && node.has("state"))
                    {
                        final String tgt = node.path("target").asText();
                        final String st = node.path("state").asText();
                        LOGGER.info("📥 Result [{}]: {}{} - verified element state '{}' on '{}'", toolName, icon, status, st, tgt);
                        return;
                    }
                    if ("assert_attribute".equals(act) && node.has("target") && node.has("attribute"))
                    {
                        final String tgt = node.path("target").asText();
                        final String attr = node.path("attribute").asText();
                        final String exp = node.has("expectedValue") ? "=\"" + node.path("expectedValue").asText() + "\"" : "";
                        LOGGER.info("📥 Result [{}]: {}{} - verified attribute '{}{}' on '{}'", toolName, icon, status, attr, exp, tgt);
                        return;
                    }
                    if ("navigate".equals(act) && node.has("url"))
                    {
                        final String url = node.path("url").asText();
                        LOGGER.info("📥 Result [{}]: {}{} - navigated to {}", toolName, icon, status, url);
                        return;
                    }
                    if ("screenshot".equals(act) && node.has("width") && node.has("height"))
                    {
                        final int w = node.path("width").asInt();
                        final int h = node.path("height").asInt();
                        final long bytes = node.path("sizeBytes").asLong(0);
                        final String sizeKb = bytes > 0 ? ", " + (bytes / 1024) + " KB" : "";
                        LOGGER.info("📥 Result [{}]: {}{} - captured screenshot ({}x{} px{})", toolName, icon, status, w, h, sizeKb);
                        return;
                    }
                    if ("scroll".equals(act))
                    {
                        final int x = node.path("x").asInt(0);
                        final int y = node.path("y").asInt(0);
                        LOGGER.info("📥 Result [{}]: {}{} - scrolled (x={}, y={})", toolName, icon, status, x, y);
                        return;
                    }
                    if ("click".equals(act) && node.has("target"))
                    {
                        LOGGER.info("📥 Result [{}]: {}{} - clicked '{}'", toolName, icon, status, node.path("target").asText());
                        return;
                    }
                    if ("type".equals(act) && node.has("target"))
                    {
                        final String val = node.has("value") ? " \"" + node.path("value").asText() + "\"" : "";
                        LOGGER.info("📥 Result [{}]: {}{} - typed{} into '{}'", toolName, icon, status, val, node.path("target").asText());
                        return;
                    }
                    if ("select".equals(act) && node.has("target"))
                    {
                        final String val = node.has("value") ? " \"" + node.path("value").asText() + "\"" : "";
                        LOGGER.info("📥 Result [{}]: {}{} - selected{} in '{}'", toolName, icon, status, val, node.path("target").asText());
                        return;
                    }
                    if ("check".equals(act) && node.has("target"))
                    {
                        final boolean chk = !node.has("checked") || node.path("checked").asBoolean(true);
                        LOGGER.info("📥 Result [{}]: {}{} - {} '{}'", toolName, icon, status, chk ? "checked" : "unchecked", node.path("target").asText());
                        return;
                    }
                    if ("hover".equals(act) && node.has("target"))
                    {
                        LOGGER.info("📥 Result [{}]: {}{} - hovered over '{}'", toolName, icon, status, node.path("target").asText());
                        return;
                    }
                    if ("press_key".equals(act) && node.has("key"))
                    {
                        LOGGER.info("📥 Result [{}]: {}{} - pressed key '{}'", toolName, icon, status, node.path("key").asText());
                        return;
                    }
                    if ("execute_script".equals(act))
                    {
                        final String scriptRes = node.path("result").asText("");
                        LOGGER.info("📥 Result [{}]: {}{} - executed script -> {}", toolName, icon, status, scriptRes);
                        return;
                    }
                    if (node.has("target"))
                    {
                        final String tgt = node.path("target").asText();
                        final String valInfo = node.has("value") ? " with value \"" + node.path("value").asText() + "\"" : "";
                        LOGGER.info("📥 Result [{}]: {}{} - {} on '{}'{}", toolName, icon, status, act, tgt, valInfo);
                        return;
                    }
                }
            }
            catch (final Exception ignored)
            {
            }
        }

        if (trimmed.startsWith("AssertionError"))
        {
            LOGGER.info("📥 Result [{}]: ❌ {}", toolName, trimmed);
            return;
        }

        if (!trimmed.contains("\n") && trimmed.length() < 120)
        {
            LOGGER.info("📥 Result [{}]: SUCCESS - {}", toolName, trimmed);
        }
        else
        {
            LOGGER.info("📥 Result [{}]:\n{}", toolName, indent(prettyPrintJson(trimmed), "   "));
        }
    }

    /**
     * Extracts normalized element signatures from a simplified DOM text string.
     *
     * @param textContent the raw simplified DOM text
     * @return set of unique normalized element signatures
     */
    static Set<String> extractElementSignatures(final String textContent)
    {
        if (textContent == null || textContent.isBlank())
        {
            return Collections.emptySet();
        }
        final Set<String> signatures = new HashSet<>();
        final String[] lines = textContent.split("\r?\n");
        for (final String line : lines)
        {
            final String trimmed = line.trim();
            if (isElementLine(trimmed))
            {
                signatures.add(computeElementSignature(trimmed));
            }
        }
        return signatures;
    }

    /**
     * Annotates newly appeared elements in the simplified DOM text with {@code *[NEW] }.
     *
     * @param textContent the current simplified DOM text
     * @param previousSignatures set of element signatures observed in prior turn(s)
     * @return annotated simplified DOM text
     */
    static String annotateNewElements(final String textContent, final Set<String> previousSignatures)
    {
        if (textContent == null || textContent.isBlank() || previousSignatures == null || previousSignatures.isEmpty())
        {
            return textContent;
        }
        final String[] lines = textContent.split("\r?\n", -1);
        final StringBuilder sb = new StringBuilder(textContent.length() + 256);
        for (int i = 0; i < lines.length; i++)
        {
            final String line = lines[i];
            final String trimmed = line.trim();
            if (isElementLine(trimmed) && !trimmed.startsWith("*[NEW] "))
            {
                final String sig = computeElementSignature(trimmed);
                if (!previousSignatures.contains(sig))
                {
                    final int tagIdx = line.indexOf('<');
                    if (tagIdx >= 0)
                    {
                        sb.append(line, 0, tagIdx).append("*[NEW] ").append(line.substring(tagIdx));
                    }
                    else
                    {
                        sb.append("*[NEW] ").append(line);
                    }
                }
                else
                {
                    sb.append(line);
                }
            }
            else
            {
                sb.append(line);
            }
            if (i < lines.length - 1)
            {
                sb.append("\n");
            }
        }
        return sb.toString();
    }

    /**
     * Determines whether a trimmed DOM text line represents an opening or leaf element node.
     *
     * @param trimmed the trimmed line
     * @return true if the line represents an opening or leaf element
     */
    private static boolean isElementLine(final String trimmed)
    {
        return trimmed != null
                && trimmed.startsWith("<")
                && !trimmed.startsWith("</")
                && !trimmed.startsWith("<!--")
                && !trimmed.startsWith("<!");
    }

    /**
     * Computes a normalized signature for an element line by stripping volatile attributes.
     *
     * @param line the element line
     * @return normalized signature
     */
    static String computeElementSignature(final String line)
    {
        if (line == null)
        {
            return "";
        }
        String sig = line.trim();
        if (sig.startsWith("*[NEW] "))
        {
            sig = sig.substring(7).trim();
        }
        sig = sig.replaceAll("\\s*data-ai=\"[^\"]*\"", "");
        sig = sig.replaceAll("\\s*frameId=\"[^\"]*\"", "");
        sig = sig.replaceAll("\\s+", " ");
        return sig;
    }

    /**
     * Safely escapes special characters in session variable values for single-line prompt rendering.
     *
     * @param value raw session variable value
     * @return safely escaped string representation
     */
    static String escapeSessionVariableValue(final Object value)
    {
        if (value == null)
        {
            return "";
        }
        final String str = String.valueOf(value);
        final StringBuilder sb = new StringBuilder(str.length() + 8);
        for (int i = 0; i < str.length(); i++)
        {
            final char c = str.charAt(i);
            switch (c)
            {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * Generates a passive diagnostic alert string if any server-side HTTP 5xx failures or
     * unhandled SEVERE JavaScript errors are present in the monitor buffers.
     *
     * @param netMonitor active network traffic monitor
     * @param consoleMonitor active console log monitor
     * @return concise diagnostic alert text, or null if buffers are clean or contain no severe errors
     */
    public static String generatePassiveDiagnosticAlert(
        final NetworkTrafficMonitor netMonitor,
        final ConsoleLogMonitor consoleMonitor)
    {
        final StringBuilder alert = new StringBuilder();

        if (netMonitor != null)
        {
            final List<NetworkFailure> serverFailures = netMonitor.getFailures("5xx", 5, false);
            if (!serverFailures.isEmpty())
            {
                final NetworkFailure first = serverFailures.get(0);
                alert.append("[Diagnostic Alert]: Detected ")
                     .append(serverFailures.size())
                     .append(" HTTP ")
                     .append(first.statusCode())
                     .append(" on endpoint '")
                     .append(first.url())
                     .append("'. Avoid retrying selectors if the SUT state did not update due to application failure.");
            }
        }

        if (consoleMonitor != null)
        {
            final List<ConsoleLogEntry> severeLogs = consoleMonitor.getLogs("SEVERE", 5, false);
            if (!severeLogs.isEmpty())
            {
                if (alert.length() > 0)
                {
                    alert.append("\n");
                }
                final ConsoleLogEntry first = severeLogs.get(0);
                alert.append("[Diagnostic Alert]: Detected unhandled JavaScript error: ")
                     .append(first.message())
                     .append(" in ")
                     .append(first.source())
                     .append(first.lineNumber() > 0 ? (":" + first.lineNumber()) : "")
                     .append(". SUT state may not have updated due to application crash.");
            }
        }

        return alert.length() > 0 ? alert.toString() : null;
    }

    /**
     * Masks plaintext sensitive values inside an exact {@link AssertionError} instance while preserving
     * concrete Selenide subclasses (such as {@link ElementNotFound}) intact for downstream type checks.
     *
     * @param error the caught assertion error
     * @param sessionData active session data carrying sensitive keys, or {@code null}
     * @return sanitized base {@link AssertionError} when masking modified the message, or the original error
     */
    private static AssertionError sanitizeBaseAssertionError(final AssertionError error, final SessionData sessionData)
    {
        if (error == null || error.getClass() != AssertionError.class)
        {
            return error;
        }
        final String original = error.getMessage();
        final String masked = LlmSanitizerHelper.maskSensitiveForDisplay(original, sessionData);
        if (masked == null || masked.equals(original))
        {
            return error;
        }
        final AssertionError sanitized = new AssertionError(masked);
        sanitized.setStackTrace(error.getStackTrace());
        return sanitized;
    }

    private static final int MAX_RECENT_STEP_TARGETS = 15;
    private static final int MAX_TARGETS_PER_STEP = 4;
    private static final int MAX_TARGET_INSTRUCTION_CHARS = 120;
    private static final int MAX_TARGET_SELECTOR_CHARS = 160;

    /**
     * Records up to {@value #MAX_TARGETS_PER_STEP} observed DOM selectors from a completed step into
     * {@link ExecutionContext#KEY_RECENT_STEP_TARGETS} for cross-step reference (e.g., negative visibility checks).
     *
     * @param context active execution context
     * @param stepInstruction instruction text of the completed step
     * @param executedCalls executed tool calls for the step (may be null/empty)
     * @param executedActions fallback executed actions for replay/mock flows (may be null/empty)
     */
    public static void recordObservedStepTargets(
            final ExecutionContext context,
            final String stepInstruction,
            final List<ToolCall> executedCalls,
            final List<Action> executedActions)
    {
        if (context == null)
        {
            return;
        }

        final Set<String> formattedTargets = new LinkedHashSet<>();
        final SessionData sessionData = context.getSessionData();

        final boolean hasExecutedCalls = executedCalls != null && !executedCalls.isEmpty();
        if (hasExecutedCalls)
        {
            for (final ToolCall call : executedCalls)
            {
                if (formattedTargets.size() >= MAX_TARGETS_PER_STEP)
                {
                    break;
                }
                final String entry = formatObservedToolTarget(call, sessionData);
                if (entry != null)
                {
                    formattedTargets.add(entry);
                }
            }
        }
        else if (executedActions != null)
        {
            for (final Action action : executedActions)
            {
                if (formattedTargets.size() >= MAX_TARGETS_PER_STEP)
                {
                    break;
                }
                final String entry = formatObservedActionTarget(action, sessionData);
                if (entry != null)
                {
                    formattedTargets.add(entry);
                }
            }
        }

        if (formattedTargets.isEmpty())
        {
            return;
        }

        final String rawInstr = stepInstruction != null ? stepInstruction : "";
        final String maskedInstr = LlmSanitizerHelper.maskSensitiveForDisplay(rawInstr, sessionData);
        final String compactInstr = compactAndTruncate(maskedInstr, MAX_TARGET_INSTRUCTION_CHARS);
        final String label = compactInstr.isEmpty() ? "prior step" : compactInstr;
        final String line = "- \"" + label + "\" -> " + String.join("; ", formattedTargets);

        synchronized (context.getTransientData())
        {
            @SuppressWarnings("unchecked")
            final List<String> existing = context.getTransientData().get(ExecutionContext.KEY_RECENT_STEP_TARGETS) instanceof final List<?> list
                    ? (List<String>) list
                    : null;
            final List<String> updated = existing != null ? new ArrayList<>(existing) : new ArrayList<>();
            if (!updated.isEmpty() && line.equals(updated.get(updated.size() - 1)))
            {
                return;
            }
            updated.add(line);
            while (updated.size() > MAX_RECENT_STEP_TARGETS)
            {
                updated.remove(0);
            }
            context.getTransientData().put(ExecutionContext.KEY_RECENT_STEP_TARGETS, Collections.unmodifiableList(updated));
        }
    }

    private static String formatObservedToolTarget(final ToolCall call, final SessionData sessionData)
    {
        if (call == null || call.toolName() == null || call.arguments() == null || !call.arguments().isObject())
        {
            return null;
        }
        final String rawName = call.toolName().trim().toLowerCase(Locale.ROOT);
        final String cleanName = rawName.startsWith("browser_") ? rawName.substring("browser_".length()) : rawName;
        if ("navigate".equals(cleanName)
                || "complete_step".equals(cleanName)
                || "fail_step".equals(cleanName)
                || "screenshot".equals(cleanName)
                || "take_screenshot".equals(cleanName)
                || "execute_script".equals(cleanName)
                || "store".equals(cleanName)
                || "include".equals(cleanName)
                || "switch_tab".equals(cleanName)
                || "close_tab".equals(cleanName)
                || "assert_url".equals(cleanName)
                || "assert_title".equals(cleanName)
                || "wait".equals(cleanName)
                || isDiscoveryTool(cleanName))
        {
            return null;
        }

        final String selector = extractTargetSelector(call.arguments());
        if (selector == null || selector.startsWith("coord:") || selector.startsWith("marker:"))
        {
            return null;
        }
        final String safeSelector = compactAndTruncate(
                LlmSanitizerHelper.maskSensitiveForDisplay(selector, sessionData),
                MAX_TARGET_SELECTOR_CHARS);
        if (safeSelector.isEmpty())
        {
            return null;
        }

        if ("assert_element_state".equals(cleanName) || "assert_state".equals(cleanName))
        {
            final String stateSummary = extractCompactAssertionState(call.arguments());
            if (!stateSummary.isEmpty())
            {
                return "assert_element_state(" + stateSummary + "): " + safeSelector;
            }
        }
        return cleanName + ": " + safeSelector;
    }

    private static String formatObservedActionTarget(final Action action, final SessionData sessionData)
    {
        if (action == null || action.getType() == null || action.getTarget() == null || action.getTarget().isBlank())
        {
            return null;
        }
        final String type = action.getType().trim();
        final String upperType = type.toUpperCase(Locale.ROOT);
        if ("NAVIGATE".equals(upperType)
                || "WAIT".equals(upperType)
                || "SCREENSHOT".equals(upperType)
                || "EXECUTE_SCRIPT".equals(upperType)
                || "STORE".equals(upperType)
                || "INCLUDE".equals(upperType)
                || "FILL_FORM".equals(upperType)
                || "ASSERT_URL".equals(upperType)
                || "ASSERT_TITLE".equals(upperType)
                || "SWITCH_TAB".equals(upperType)
                || "CLOSE_TAB".equals(upperType)
                || "QUERY_DOM".equals(upperType)
                || "INSPECT".equals(upperType)
                || "REQUEST_CONTEXT".equals(upperType)
                || "MARK_ELEMENTS".equals(upperType))
        {
            return null;
        }
        final String target = action.getTarget().trim();
        if (target.startsWith("coord:") || target.startsWith("marker:"))
        {
            return null;
        }
        final String safeTarget = compactAndTruncate(
                LlmSanitizerHelper.maskSensitiveForDisplay(target, sessionData),
                MAX_TARGET_SELECTOR_CHARS);
        if (safeTarget.isEmpty())
        {
            return null;
        }
        return type + ": " + safeTarget;
    }

    private static String extractTargetSelector(final JsonNode args)
    {
        for (final String field : List.of("selector", "target", "locator"))
        {
            if (args.hasNonNull(field))
            {
                final String val = args.path(field).asText().trim();
                if (!val.isEmpty())
                {
                    return val;
                }
            }
        }
        return null;
    }

    private static String extractCompactAssertionState(final JsonNode args)
    {
        final String raw;
        if (args.has("states") && args.path("states").isArray())
        {
            final List<String> items = new ArrayList<>();
            for (final JsonNode item : args.path("states"))
            {
                if (item.isTextual() && !item.asText().isBlank())
                {
                    items.add(item.asText().trim());
                }
            }
            raw = String.join(", ", items);
        }
        else if (args.hasNonNull("state") && !args.path("state").asText().isBlank())
        {
            raw = args.path("state").asText().trim();
        }
        else if (args.hasNonNull("expectedState") && !args.path("expectedState").asText().isBlank())
        {
            raw = args.path("expectedState").asText().trim();
        }
        else if (args.hasNonNull("value") && !args.path("value").asText().isBlank())
        {
            raw = args.path("value").asText().trim();
        }
        else
        {
            raw = "";
        }
        if (raw.isEmpty())
        {
            return "";
        }
        final boolean negated = args.path("negated").asBoolean(false) || args.path("not").asBoolean(false);
        return negated ? "not " + raw : raw;
    }

    private static String compactAndTruncate(final String value, final int maxLen)
    {
        if (value == null)
        {
            return "";
        }
        final String collapsed = value.replaceAll("\\s+", " ").trim();
        if (collapsed.length() <= maxLen)
        {
            return collapsed;
        }
        return collapsed.substring(0, maxLen) + "...";
    }

    private static String findHintTemplateInSubSteps(final List<PlaybookStep> subSteps)
    {
        return findHintTemplateInSubSteps(subSteps, Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    private static String findHintTemplateInSubSteps(final List<PlaybookStep> subSteps, final Set<PlaybookStep> visited)
    {
        if (subSteps == null)
        {
            return null;
        }
        for (final PlaybookStep sub : subSteps)
        {
            if (sub == null || !visited.add(sub))
            {
                continue;
            }
            final String subRaw = sub.getRawInstruction();
            if (subRaw != null && HINT_SELECTOR_PATTERN.matcher(subRaw).find())
            {
                return subRaw;
            }
            final String subInstr = sub.getInstruction();
            if (subInstr != null && HINT_SELECTOR_PATTERN.matcher(subInstr).find())
            {
                return subInstr;
            }
            if (sub.hasSubSteps())
            {
                final String nested = findHintTemplateInSubSteps(sub.getSubSteps(), visited);
                if (nested != null)
                {
                    return nested;
                }
            }
        }
        return null;
    }

    private static List<String> buildDisplayMilestones(final PlaybookStep step, final List<String> milestones)
    {
        if (milestones == null || milestones.isEmpty())
        {
            return milestones;
        }
        if (step == null || !step.hasSubSteps())
        {
            return milestones;
        }
        final List<PlaybookStep> nonBlankSubs = new ArrayList<>();
        for (final PlaybookStep sub : step.getSubSteps())
        {
            if (sub != null && sub.getInstruction() != null && !sub.getInstruction().isBlank())
            {
                nonBlankSubs.add(sub);
            }
        }
        final List<String> result = new ArrayList<>(milestones.size());
        for (int i = 0; i < milestones.size(); i++)
        {
            final String subRaw = i < nonBlankSubs.size() ? nonBlankSubs.get(i).getRawInstruction() : null;
            if (subRaw != null && subRaw.contains("${"))
            {
                result.add(subRaw.trim());
            }
            else
            {
                result.add(milestones.get(i));
            }
        }
        return Collections.unmodifiableList(result);
    }

    private static void addStepTextRefs(
            final PlaybookStep step,
            final Set<String> refsOut,
            final SessionData sessionData)
    {
        if (step.getRawInstruction() != null && !step.getRawInstruction().isBlank())
        {
            refsOut.addAll(sessionData.extractVariableNames(step.getRawInstruction()));
        }
        if (step.getInstruction() != null && !step.getInstruction().isBlank())
        {
            refsOut.addAll(sessionData.extractVariableNames(step.getInstruction()));
        }
    }

    private static void addDescendantTextRefs(
            final List<PlaybookStep> subSteps,
            final Set<String> refsOut,
            final SessionData sessionData,
            final Set<PlaybookStep> visited)
    {
        if (subSteps == null)
        {
            return;
        }
        for (final PlaybookStep sub : subSteps)
        {
            if (sub == null || !visited.add(sub))
            {
                continue;
            }
            addStepTextRefs(sub, refsOut, sessionData);
            if (sub.hasSubSteps())
            {
                addDescendantTextRefs(sub.getSubSteps(), refsOut, sessionData, visited);
            }
        }
    }

    private static Set<String> extractStepTemplateRefs(
            final PlaybookStep step,
            final String rawInstruction,
            final String instruction,
            final List<String> milestones,
            final SessionData sessionData)
    {
        if (sessionData == null)
        {
            return Collections.emptySet();
        }
        final Set<String> refs = new HashSet<>();
        if (step != null)
        {
            addStepTextRefs(step, refs, sessionData);

            final Set<PlaybookStep> visitedAncestors = Collections.newSetFromMap(new IdentityHashMap<>());
            visitedAncestors.add(step);
            PlaybookStep ancestor = step.getParent();
            while (ancestor != null && visitedAncestors.add(ancestor))
            {
                if (!SanitizationContext.isSyntheticSubstepsHeader(ancestor.getRawInstruction())
                    && !SanitizationContext.isSyntheticSubstepsHeader(ancestor.getInstruction()))
                {
                    addStepTextRefs(ancestor, refs, sessionData);
                }
                ancestor = ancestor.getParent();
            }

            if (step.hasSubSteps())
            {
                final Set<PlaybookStep> visitedSubs = Collections.newSetFromMap(new IdentityHashMap<>());
                visitedSubs.add(step);
                addDescendantTextRefs(step.getSubSteps(), refs, sessionData, visitedSubs);
            }
            if ((step.getRawInstruction() == null || step.getRawInstruction().isBlank())
                && (step.getInstruction() == null || step.getInstruction().isBlank()))
            {
                final String fallbackTemplate = rawInstruction != null && !rawInstruction.isBlank()
                        ? rawInstruction
                        : instruction;
                if (fallbackTemplate != null && !fallbackTemplate.isBlank())
                {
                    refs.addAll(sessionData.extractVariableNames(fallbackTemplate));
                }
            }
            if (!step.hasSubSteps() && milestones != null)
            {
                for (final String milestone : milestones)
                {
                    if (milestone != null && !milestone.isBlank())
                    {
                        refs.addAll(sessionData.extractVariableNames(milestone));
                    }
                }
            }
            return refs;
        }
        final String fallbackTemplate = rawInstruction != null && !rawInstruction.isBlank()
                ? rawInstruction
                : instruction;
        if (fallbackTemplate != null && !fallbackTemplate.isBlank())
        {
            refs.addAll(sessionData.extractVariableNames(fallbackTemplate));
        }
        if (milestones != null)
        {
            for (final String milestone : milestones)
            {
                if (milestone != null && !milestone.isBlank())
                {
                    refs.addAll(sessionData.extractVariableNames(milestone));
                }
            }
        }
        return refs;
    }

    private static List<String> extractVisibleSensitivePlaceholders(
            final String displayInstruction,
            final List<String> milestones,
            final SessionData sessionData)
    {
        if (sessionData == null)
        {
            return Collections.emptyList();
        }
        final Set<String> visibleRefs = new HashSet<>();
        if (displayInstruction != null && !displayInstruction.isBlank())
        {
            visibleRefs.addAll(sessionData.extractVariableNames(displayInstruction));
        }
        if (milestones != null)
        {
            for (final String milestone : milestones)
            {
                if (milestone != null && !milestone.isBlank())
                {
                    visibleRefs.addAll(sessionData.extractVariableNames(milestone));
                }
            }
        }
        if (visibleRefs.isEmpty())
        {
            return Collections.emptyList();
        }
        final List<String> sensitiveRefs = new ArrayList<>();
        for (final String key : visibleRefs)
        {
            final SessionData.DataEntry entry = sessionData.getEntry(key);
            if (entry != null && entry.sensitive())
            {
                sensitiveRefs.add(key);
            }
        }
        Collections.sort(sensitiveRefs);
        return sensitiveRefs;
    }

    private static String formatSensitivePlaceholderReminder(final List<String> sensitiveRefs)
    {
        if (sensitiveRefs == null || sensitiveRefs.isEmpty())
        {
            return "";
        }
        final StringBuilder sb = new StringBuilder("Sensitive placeholder(s) referenced in this step: ");
        for (int i = 0; i < sensitiveRefs.size(); i++)
        {
            if (i > 0)
            {
                sb.append(", ");
            }
            sb.append("${").append(sensitiveRefs.get(i)).append("}");
        }
        sb.append(" — pass these placeholders verbatim with ${...} braces in tool arguments (do not strip ${} or substitute placeholder text).\n\n");
        return sb.toString();
    }
}
