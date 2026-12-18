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
package org.neodymium.ai.tool.guard;

import com.codeborne.selenide.WebDriverRunner;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.action.LocatorCandidate;
import org.neodymium.ai.client.LlmCapability;
import org.neodymium.ai.client.LlmProvider;
import org.neodymium.ai.client.LlmRequest;
import org.neodymium.ai.client.LlmResponse;
import org.neodymium.ai.client.TokenUsage;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.event.llm.LlmRequestSentEvent;
import org.neodymium.ai.event.llm.LlmResponseReceivedEvent;
import org.neodymium.ai.executor.SutState;
import org.neodymium.ai.executor.TargetExecutor;
import org.neodymium.ai.executor.probe.LocatorProbeResult;
import org.neodymium.ai.executor.probe.ProbeElementSummary;
import org.neodymium.ai.executor.selenide.LocatorResolver;
import org.neodymium.ai.executor.selenide.SelenideLocatorProber;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.prompt.QualityJudgePrompt;
import org.neodymium.ai.prompt.QualityJudgePrompt.QualityJudgeResult;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolContext;
import org.neodymium.ai.util.LocatorImprover;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Quality Judge interceptor enforcing Journey Fidelity policies, fast-path unique locator gating,
 * and pre-action LLM Quality Judge deliberation before browser tools are dispatched to the browser.
 *
 * @author AI-generated: Gemini 3.7 Flash
 * @author Xceptance GmbH 2026
 */
public final class QualityJudgeToolInterceptor implements ToolInterceptor
{
    private static final Logger LOGGER = LoggerFactory.getLogger(QualityJudgeToolInterceptor.class);

    private static final ObjectMapper MAPPER = new ObjectMapper();


    private final AiConfiguration config;

    private final boolean enabled;

    /**
     * Constructs a default QualityJudgeToolInterceptor using global {@link AiConfiguration}
     * with active locator guarding enabled if configured in {@link AiConfiguration#isJudgeEnabled()}.
     */
    public QualityJudgeToolInterceptor()
    {
        this(true);
    }

    /**
     * Constructs a QualityJudgeToolInterceptor with explicit enablement.
     *
     * @param enabled whether locator quality judging is enabled
     */
    public QualityJudgeToolInterceptor(final boolean enabled)
    {
        this(AiConfiguration.getInstance(), enabled);
    }

    /**
     * Constructs a QualityJudgeToolInterceptor with explicit configuration.
     *
     * @param config configuration instance
     */
    public QualityJudgeToolInterceptor(final AiConfiguration config)
    {
        this(config, true);
    }

    /**
     * Constructs a QualityJudgeToolInterceptor with explicit configuration and enablement.
     *
     * @param config configuration instance
     * @param enabled whether locator quality judging is enabled
     */
    public QualityJudgeToolInterceptor(final AiConfiguration config, final boolean enabled)
    {
        this.config = config != null ? config : AiConfiguration.getInstance();
        this.enabled = enabled;
    }

    @Override
    public InterceptionVerdict intercept(final ToolCall call, final ToolContext context)
    {
        if (call == null)
        {
            return InterceptionVerdict.allow("Null tool call");
        }

        final ExecutionContext activeContext = ExecutionContext.getActiveContext();
        final String instruction = activeContext != null
                ? (String) activeContext.getTransientData().getOrDefault(ExecutionContext.KEY_CURRENT_INSTRUCTION, "")
                : "";

        // 1. Only inspect browser actions that interact with elements (exempt tools pass immediately)
        final String rawName = call.toolName();
        final String toolName = rawName.startsWith("browser_") ? rawName.substring("browser_".length()) : rawName;
        if ("screenshot".equals(toolName) || "scroll".equals(toolName)
                || "assert_count".equals(toolName) || "query_dom".equals(toolName)
                || "complete_step".equals(toolName) || "wait".equals(toolName)
                || "clear_cookies".equals(toolName) || "back".equals(toolName)
                || "forward".equals(toolName) || "refresh".equals(toolName)
                || "list_tabs".equals(toolName) || "switch_tab".equals(toolName)
                || "close_tab".equals(toolName) || "store".equals(toolName)
                || "request_context".equals(toolName) || "mark_elements".equals(toolName)
                || "unmark_elements".equals(toolName))
        {
            return InterceptionVerdict.allow("Tool " + rawName + " is exempt from locator quality judging");
        }

        // 2. If Quality Judge is disabled via instance flag, bypass locator deliberation
        if (!this.enabled)
        {
            return InterceptionVerdict.allow("Quality Judge disabled");
        }

        // 3. Extract target selector and candidate locators from call arguments
        final String selector = (call.arguments().hasNonNull("selector") && !call.arguments().path("selector").asText().isBlank()
                ? call.arguments().path("selector").asText("")
                : call.arguments().path("target").asText("")).trim();

        if (selector.startsWith("marker:") || selector.startsWith("coord:"))
        {
            return InterceptionVerdict.allow("Visual marker / coordinate locator is exempt from CSS quality judging");
        }

        List<LocatorCandidate> candidates = extractCandidates(call, context);

        // 4. Fast bypass: If candidates are empty and neither LLM judge nor locator improver is enabled in configuration, bypass DOM inspection
        if (candidates.isEmpty() && !this.config.isJudgeEnabled() && !this.config.isLocatorImproverEnabled())
        {
            return InterceptionVerdict.allow("Quality Judge and Locator Improver disabled; skipping DOM candidate inspection");
        }

        // 5. Inspect live DOM when WebDriver has started and selector is provided
        if (!selector.isEmpty() && WebDriverRunner.hasWebDriverStarted())
        {
            final WebDriver driver = WebDriverRunner.getWebDriver();
            List<WebElement> matchedElements = Collections.emptyList();
            try
            {
                matchedElements = driver.findElements(LocatorResolver.resolveLocator(selector));
            }
            catch (final Exception e)
            {
                LOGGER.debug("Quality Judge could not query DOM for selector '{}': {}", selector, e.getMessage());
            }

            final int score = LocatorImprover.scoreLocator(selector);
            final boolean isPositional = LocatorImprover.isPositional(selector);
            final boolean isOrdinal = LocatorImprover.isOrdinalInstruction(instruction);

            // Fast-path: single match and strong resilience score (>= 8) passes immediately in 0ms
            if (matchedElements.size() == 1 && score >= 8 && candidates.isEmpty())
            {
                LOGGER.debug("Quality Judge fast-path: decisive unique selector '{}' (score: {})", selector, score);
                return InterceptionVerdict.allow("Clean unique high-resilience selector (score: " + score + " >= 8)");
            }

            // Fast-path: single match and positional selector targeting an ordinal instruction passes immediately
            if (matchedElements.size() == 1 && isPositional && isOrdinal && candidates.isEmpty())
            {
                LOGGER.debug("Quality Judge fast-path: verified unique ordinal selector '{}' matching instruction", selector);
                return InterceptionVerdict.allow("Verified unique positional selector for ordinal instruction");
            }

            // If selector does not match any element in DOM and no candidates exist, defer to normal execution
            if (matchedElements.isEmpty() && candidates.isEmpty())
            {
                if (score < 4 && this.config.isJudgeRecommendMarkerEnabled())
                {
                    LOGGER.info("⚖️ Quality Judge flagged poor locator '{}' (score: {} < 4) with 0 DOM matches; recommending mark_elements", selector, score);
                    return InterceptionVerdict.retryWithFeedback(
                            call.callId(),
                            "Target element not found in DOM for selector '" + selector + "' (locator quality score: " + score + "/10). No stable text, ID, or semantic attributes exist in DOM.",
                            "Invoke tool 'mark_elements' to overlay high-contrast visual markers on screen and target the control visually via marker index (e.g. click(target: \"marker:N\"))."
                    );
                }
                return InterceptionVerdict.allow("Element not currently matched in DOM; proceeding to execution");
            }

            // If ambiguous (multiple elements) or volatile (score < 6), generate candidate alternatives.
            // Positional selectors matching unique elements for an ordinal instruction are intentional and preserved.
            if (candidates.isEmpty() && !matchedElements.isEmpty() && (matchedElements.size() > 1 || (score < 6 && !(isPositional && isOrdinal))))
            {
                candidates = new ArrayList<>();
                candidates.add(new LocatorCandidate(selector, determineStrategy(selector), (double) score / 10.0, "Original proposed selector"));
                if (this.config.isLocatorImproverEnabled())
                {
                    final List<String> generated = LocatorImprover.generateCandidates(matchedElements.get(0));
                    for (final String gen : generated)
                    {
                        if (!gen.equals(selector))
                        {
                            final int genScore = LocatorImprover.scoreLocator(gen);
                            candidates.add(new LocatorCandidate(gen, determineStrategy(gen), (double) genScore / 10.0, "Generated DOM attribute candidate"));
                        }
                    }
                }
            }
        }

        if (candidates.isEmpty())
        {
            return InterceptionVerdict.allow("No candidate locators provided for scoring");
        }

        // 6. Evaluate candidate confidence scoring and trigger LLM deliberation if needed
        return evaluateCandidateScoring(call, selector, candidates, activeContext);
    }


    private List<LocatorCandidate> extractCandidates(final ToolCall call, final ToolContext context)
    {
        final JsonNode candidatesNode = call.arguments().path("candidates");
        if (candidatesNode.isArray() && !candidatesNode.isEmpty())
        {
            try
            {
                final List<LocatorCandidate> list = MAPPER.readValue(
                        candidatesNode.traverse(),
                        new TypeReference<List<LocatorCandidate>>() {}
                );
                return list != null ? list : Collections.emptyList();
            }
            catch (final Exception e)
            {
                LOGGER.debug("Failed to deserialize candidates from tool arguments: {}", e.getMessage());
            }
        }

        if (context != null)
        {
            final Optional<List> contextCandidates = context.getVariable("candidateLocators", List.class);
            if (contextCandidates.isPresent())
            {
                final List<?> rawList = contextCandidates.get();
                final List<LocatorCandidate> parsed = new ArrayList<>();
                for (final Object item : rawList)
                {
                    if (item instanceof final LocatorCandidate cand)
                    {
                        parsed.add(cand);
                    }
                }
                if (!parsed.isEmpty())
                {
                    return parsed;
                }
            }
        }

        return Collections.emptyList();
    }

    private InterceptionVerdict evaluateCandidateScoring(
            final ToolCall call,
            final String selector,
            final List<LocatorCandidate> candidates,
            final ExecutionContext activeContext)
    {
        final LocatorCandidate top = candidates.get(0);
        final double score1 = top.getScore();
        final String instruction = activeContext != null
                ? (String) activeContext.getTransientData().getOrDefault(ExecutionContext.KEY_CURRENT_INSTRUCTION, "")
                : "";
        final boolean isOrdinal = LocatorImprover.isOrdinalInstruction(instruction);
        final boolean topIsPositional = LocatorImprover.isPositional(top.getLocator());

        if (topIsPositional && isOrdinal && candidates.size() == 1)
        {
            LOGGER.debug("Quality Judge passed positional candidate for ordinal instruction: '{}'", top.getLocator());
            return InterceptionVerdict.allow("Positional candidate preserved for ordinal instruction: " + top.getLocator());
        }

        // High confidence decisive candidate (>= 0.95) passes through immediately
        if (score1 >= 0.95)
        {
            LOGGER.debug("Quality Judge passed high-confidence locator '{}' (score: {})", top.getLocator(), score1);
            return InterceptionVerdict.allow("Decisive high-confidence locator (score: " + score1 + " >= 0.95)");
        }

        // Fragile locator: top candidate (< 0.40) and all candidate alternatives score poorly (< 0.40)
        if (score1 < 0.40 && (candidates.size() == 1 || allCandidatesScoreBelow(candidates, 0.40)) && this.config.isJudgeRecommendMarkerEnabled())
        {
            // If LLM Quality Judge is enabled (@AiJudge(true)), route to judge deliberation first before falling back to visual markers
            if (this.config.isJudgeEnabled())
            {
                LOGGER.info("⚖️ Quality Judge flagged poor locator '{}' (score: {} < 0.40), but judge is enabled; proceeding to judge deliberation first", top.getLocator(), score1);
                return deliberate(call, selector, candidates, activeContext,
                        "Top candidate confidence is below threshold (" + score1 + " < 0.40)");
            }

            LOGGER.info("⚖️ Quality Judge flagged poor locator '{}' and all candidates (score: {} < 0.40); recommending mark_elements", top.getLocator(), score1);
            final String feedbackSuffix = this.config.isLocatorImproverEnabled()
                    ? " and no resilient alternative could be generated from the DOM."
                    : ".";
            return InterceptionVerdict.retryWithFeedback(
                    call.callId(),
                    "Proposed locator '" + top.getLocator() + "' is fragile (locator quality score: " + Math.round(score1 * 10) + "/10)" + feedbackSuffix,
                    "Invoke tool 'mark_elements' to overlay high-contrast visual markers on screen and target the control visually via marker index (e.g. click(target: \"marker:N\"))."
            );
        }

        final String judgeMode = this.config.getJudgeMode();
        final boolean isRetry = activeContext != null && Boolean.TRUE.equals(activeContext.getTransientData().get("isRetryExecution"));
        if ("ON_FAIL".equalsIgnoreCase(judgeMode) && !isRetry)
        {
            return InterceptionVerdict.allow("Quality Judge mode is ON_FAIL; skipping pre-action deliberation");
        }

        // Low confidence top candidate (< 0.85) triggers deliberation
        if (score1 < 0.85)
        {
            LOGGER.info("⚖️ Quality Judge triggered deliberation: top candidate score {} < 0.85", score1);
            return deliberate(call, selector, candidates, activeContext,
                    "Top candidate confidence is below threshold (" + score1 + " < 0.85)");
        }

        // Multiple candidates with ambiguous score difference (< 0.15) trigger deliberation
        if (candidates.size() >= 2)
        {
            final LocatorCandidate second = candidates.get(1);
            final double diff = score1 - second.getScore();
            if (diff < 0.15)
            {
                LOGGER.info("⚖️ Quality Judge triggered deliberation: ambiguous score difference {} < 0.15 between top candidates", diff);
                return deliberate(call, selector, candidates, activeContext,
                        "Ambiguous candidates with close scores (diff: " + diff + " < 0.15)");
            }
        }

        return InterceptionVerdict.allow("Decisive candidate winner passed (score: " + score1 + ")");
    }

    private InterceptionVerdict deliberate(
            final ToolCall call,
            final String selector,
            final List<LocatorCandidate> candidates,
            final ExecutionContext activeContext,
            final String deliberationReason)
    {
        final String judgeMode = this.config.getJudgeMode();
        if ("DISCUSSION".equalsIgnoreCase(judgeMode))
        {
            return deliberateInteractiveDiscussion(call, selector, candidates, activeContext, deliberationReason);
        }
        return deliberateWithLlmJudgeSingleShot(call, selector, candidates, activeContext, deliberationReason);
    }

    private InterceptionVerdict deliberateInteractiveDiscussion(
            final ToolCall call,
            final String selector,
            final List<LocatorCandidate> candidates,
            final ExecutionContext activeContext,
            final String deliberationReason)
    {
        final String instruction = activeContext != null
                ? (String) activeContext.getTransientData().getOrDefault(ExecutionContext.KEY_CURRENT_INSTRUCTION, "")
                : "";
        final AiSession session = activeContext != null
                ? (AiSession) activeContext.getTransientData().get(ExecutionContext.KEY_SESSION)
                : null;

        if (this.config.isJudgeEnabled() && session != null && session.getLlmRegistry() != null)
        {
            final long deliberationStartMs = System.currentTimeMillis();
            try
            {
                final Object stateObj = activeContext.getTransientData().get(ExecutionContext.KEY_LAST_STATE);
                final String domContext = stateObj instanceof final SutState sutState ? sutState.getTextContent() : "";
                final String toolName = call.toolName();
                final String actionValue = extractActionValue(call.arguments());
                @SuppressWarnings("unchecked")
                final List<String> milestones = (List<String>) activeContext.getTransientData().get(ExecutionContext.KEY_INTERNAL_MILESTONES);

                final int probeDepth = this.config.getJudgeDiscussionProbeDepth();
                List<String> currentCandidateStrings = new ArrayList<>();
                final Map<String, Double> initialCandidateScores = new LinkedHashMap<>();
                for (final LocatorCandidate c : candidates)
                {
                    final String loc = c.getLocator();
                    if (loc != null && !loc.isBlank())
                    {
                        initialCandidateScores.merge(loc, c.getScore(), Math::max);
                        if (!currentCandidateStrings.contains(loc))
                        {
                            currentCandidateStrings.add(loc);
                        }
                    }
                }
                if (currentCandidateStrings.isEmpty() && !selector.isBlank())
                {
                    currentCandidateStrings.add(selector);
                }
                final Set<String> eligibleFallbackLocators = new LinkedHashSet<>(currentCandidateStrings);
                if (selector != null && !selector.isBlank())
                {
                    eligibleFallbackLocators.add(selector);
                }

                // Initial probe & persistent probe cache across all deliberation turns
                final Map<String, LocatorProbeResult> probedCache = new LinkedHashMap<>();
                List<LocatorProbeResult> probeResults = probeCandidateLocators(currentCandidateStrings, activeContext, probeDepth);
                boolean probingSupported = cacheProbeResults(probeResults, probedCache);

                // Fast-Path: if Candidate 1 has strong confidence (>= 0.85) and probe confirms unique visible match
                if (this.config.isJudgeDiscussionFastPathEnabled() && !probeResults.isEmpty())
                {
                    final LocatorProbeResult firstProbe = probeResults.get(0);
                    final LocatorCandidate firstCandidate = candidates.get(0);
                    if (firstCandidate.getScore() >= 0.85
                            && firstProbe.isUnique()
                            && !firstProbe.getMatches().isEmpty()
                            && firstProbe.getMatches().get(0).isVisible())
                    {
                        LOGGER.info("⚡ [Quality Judge Fast-Path] Decisive unique locator '{}' confirmed in live DOM (0 extra LLM calls)", firstProbe.getCandidateLocator());
                        return InterceptionVerdict.allow("Fast-path auto-approved unique locator: " + firstProbe.getCandidateLocator());
                    }
                }

                final int maxTurns = Math.max(1, this.config.getJudgeDiscussionMaxTurns());
                final List<String> history = new ArrayList<>();
                String lastProposal = selector.isEmpty() && !currentCandidateStrings.isEmpty() ? currentCandidateStrings.get(0) : selector;
                final QualityJudgePrompt judgePrompt = new QualityJudgePrompt();
                final LlmProvider provider = session.getLlmRegistry().getProvider(LlmCapability.TEXT_ONLY);

                for (int turn = 1; turn <= maxTurns; turn++)
                {
                    if (turn > 1)
                    {
                        probeResults = probeCandidateLocators(currentCandidateStrings, activeContext, probeDepth);
                        probingSupported |= cacheProbeResults(probeResults, probedCache);
                    }

                    LOGGER.info("⚖️ [Quality Judge Discussion] Turn {}/{} probing candidates: {}", turn, maxTurns, currentCandidateStrings);

                    final LlmRequest request = judgePrompt.compileDiscussionRequest(
                            instruction, toolName, selector, actionValue, milestones, probeResults, history, turn, maxTurns, domContext, this.config);

                    if (session.getEventBus() != null)
                    {
                        session.getEventBus().dispatch(new LlmRequestSentEvent(request, "JUDGE_DISCUSSION"));
                    }
                    final long startTime = System.currentTimeMillis();
                    final LlmResponse response = provider.chat(request);
                    final long durationMs = System.currentTimeMillis() - startTime;

                    if (session.getEventBus() != null)
                    {
                        session.getEventBus().dispatch(new LlmResponseReceivedEvent(request, response, durationMs, "JUDGE_DISCUSSION"));
                    }

                    recordMetrics(activeContext, response);

                    if (response == null || response.content() == null || response.content().isBlank())
                    {
                        LOGGER.warn("Empty response from Judge in turn {}/{}", turn, maxTurns);
                        break;
                    }
                    if (response.isTruncated())
                    {
                        LOGGER.warn("⚠️ Quality Judge discussion response truncated in turn {}/{} (finishReason: {}); ending deliberation cleanly.",
                            turn, maxTurns, response.finishReason() != null ? response.finishReason() : "LENGTH");
                        break;
                    }

                    final QualityJudgeResult judgeResult = judgePrompt.parseResponse(response.content());
                    final String status = judgeResult.getStatus();
                    LOGGER.info("⚖️ [Quality Judge] Turn {}/{} Status: {} | Chosen: '{}' | Refined: '{}' | Reasoning: {}",
                            turn, maxTurns, status, judgeResult.getChosenLocator(), judgeResult.getRefinedProposal(), judgeResult.getReasoning());

                    if ("APPROVED".equalsIgnoreCase(status))
                    {
                        final String winningLocator = !judgeResult.getChosenLocator().isBlank()
                                ? judgeResult.getChosenLocator()
                                : (!currentCandidateStrings.isEmpty() ? currentCandidateStrings.get(0) : selector);
                        final boolean locatorChanged = !winningLocator.equals(selector);
                        if (locatorChanged && isContainerHijack(selector, winningLocator, call.toolName()))
                        {
                            return InterceptionVerdict.allow("Container hijack rejected; retaining original locator: " + selector);
                        }
                        if (locatorChanged && isPositionalHijack(selector, winningLocator, instruction))
                        {
                            return InterceptionVerdict.allow("Positional hijack rejected; retaining original locator: " + selector);
                        }
                        if (locatorChanged && probingSupported)
                        {
                            LocatorProbeResult winningProbe = probedCache.get(winningLocator);
                            if (winningProbe == null)
                            {
                                final List<LocatorProbeResult> checked = probeCandidateLocators(List.of(winningLocator), activeContext, probeDepth);
                                probingSupported |= cacheProbeResults(checked, probedCache);
                                winningProbe = probedCache.get(winningLocator);
                            }
                            final int winningTier = classifyProbeTier(winningProbe);
                            if (probingSupported && winningTier < 3)
                            {
                                final String reasonDesc = switch (winningTier)
                                {
                                    case 0 -> "matched 0 usable elements in live DOM";
                                    case 1 -> "matched only hidden element(s) in live DOM";
                                    default -> "is ambiguous (" + (winningProbe != null ? winningProbe.getMatchCount() : 0) + " matches) in live DOM";
                                };
                                LOGGER.warn("⚠️ [Quality Judge] Turn {}/{} APPROVED locator '{}' {}; rejecting non-unique/unusable approval.",
                                        turn, maxTurns, winningLocator, reasonDesc);
                                lastProposal = winningLocator;
                                if (turn < maxTurns)
                                {
                                    history.add(String.format("Turn %d Approval Rejected: '%s' %s", turn, winningLocator, reasonDesc));
                                    currentCandidateStrings = new ArrayList<>(List.of(winningLocator));
                                    continue;
                                }
                                break;
                            }
                        }
                        LOGGER.info("⚖️ [Quality Judge Consensus] APPROVED in Turn {}/{}: '{}' ({})", turn, maxTurns, winningLocator, judgeResult.getReasoning());
                        final ObjectNode newArgs = call.arguments().deepCopy();
                        if (locatorChanged)
                        {
                            applyLocator(newArgs, winningLocator);
                        }
                        final boolean valueOrRegexChanged = applyJudgeValueAndRegex(newArgs, judgeResult, call.toolName());
                        if (locatorChanged || valueOrRegexChanged)
                        {
                            final ToolCall adjusted = new ToolCall(call.callId(), call.toolName(), newArgs);
                            final String updateDesc = locatorChanged && valueOrRegexChanged
                                    ? "locator: " + winningLocator + " and value/regex: " + judgeResult.getChosenValue()
                                    : (locatorChanged ? "locator: " + winningLocator : "value/regex: " + judgeResult.getChosenValue());
                            return InterceptionVerdict.deliberated(adjusted, "LLM Quality Judge approved " + updateDesc + " (" + judgeResult.getReasoning() + ")");
                        }
                        return InterceptionVerdict.allow("LLM Quality Judge confirmed locator: " + selector + " (" + judgeResult.getReasoning() + ")");
                    }
                    else if ("REFINED".equalsIgnoreCase(status))
                    {
                        final String chosen = judgeResult.getChosenLocator();
                        if (chosen != null && !chosen.isBlank())
                        {
                            if (isContainerHijack(selector, chosen, call.toolName()) || isPositionalHijack(selector, chosen, instruction))
                            {
                                return InterceptionVerdict.allow("Hijack rejected; retaining original locator: " + selector);
                            }
                            lastProposal = chosen;
                            LocatorProbeResult cachedProbe = probedCache.get(chosen);
                            if (probingSupported && cachedProbe == null && turn == maxTurns)
                            {
                                final List<LocatorProbeResult> checked = probeCandidateLocators(List.of(chosen), activeContext, probeDepth);
                                probingSupported |= cacheProbeResults(checked, probedCache);
                                cachedProbe = probedCache.get(chosen);
                            }
                            if (!probingSupported || (cachedProbe != null && classifyProbeTier(cachedProbe) == 3))
                            {
                                LOGGER.info("⚖️ [Quality Judge Consensus] REFINED to verified candidate in Turn {}/{}: '{}'", turn, maxTurns, chosen);
                                final ObjectNode newArgs = call.arguments().deepCopy();
                                final boolean locatorChanged = !chosen.equals(selector);
                                if (locatorChanged)
                                {
                                    applyLocator(newArgs, chosen);
                                }
                                final boolean valueOrRegexChanged = applyJudgeValueAndRegex(newArgs, judgeResult, call.toolName());
                                if (locatorChanged || valueOrRegexChanged)
                                {
                                    final ToolCall adjusted = new ToolCall(call.callId(), call.toolName(), newArgs);
                                    final String updateDesc = locatorChanged && valueOrRegexChanged
                                            ? "candidate: " + chosen + " and value/regex: " + judgeResult.getChosenValue()
                                            : (locatorChanged ? "candidate: " + chosen : "value/regex: " + judgeResult.getChosenValue());
                                    return InterceptionVerdict.deliberated(adjusted, "LLM Quality Judge selected verified " + updateDesc + " (" + judgeResult.getReasoning() + ")");
                                }
                                return InterceptionVerdict.allow("LLM Quality Judge confirmed locator: " + selector + " (" + judgeResult.getReasoning() + ")");
                            }

                            if (turn < maxTurns)
                            {
                                history.add(String.format("Turn %d Refinement: %s -> Chosen candidate: '%s'", turn, judgeResult.getReasoning(), chosen));
                                currentCandidateStrings = new ArrayList<>(List.of(chosen));
                                continue;
                            }
                        }
                    }
                    else if ("NEED_REFINEMENT".equalsIgnoreCase(status))
                    {
                        final String refined = judgeResult.getRefinedProposal();
                        if (refined != null && !refined.isBlank())
                        {
                            if (isContainerHijack(selector, refined, call.toolName()) || isPositionalHijack(selector, refined, instruction))
                            {
                                LOGGER.warn("🚨 [Quality Judge] Refinement proposal '{}' is a hijack of '{}'. Stopping deliberation and keeping original locator.", refined, selector);
                                return InterceptionVerdict.allow("Hijack rejected in refinement; retaining original locator: " + selector);
                            }
                            lastProposal = refined;
                            history.add(String.format("Turn %d Critique: %s -> Refined Proposal: '%s'", turn, judgeResult.getReasoning(), refined));
                            if (turn < maxTurns)
                            {
                                currentCandidateStrings = new ArrayList<>(List.of(refined));
                                continue;
                            }
                        }
                        else
                        {
                            history.add(String.format("Turn %d Critique: %s", turn, judgeResult.getReasoning()));
                        }
                    }
                }

                // Exhaustion Fallback: verify last proposal against live DOM and prefer verified usable candidates
                return buildExhaustionVerdict(
                        call, selector, lastProposal, maxTurns, probingSupported,
                        probedCache, eligibleFallbackLocators, initialCandidateScores, activeContext, probeDepth, instruction);
            }
            catch (final Exception e)
            {
                LOGGER.warn("⚠️ Quality Judge LLM discussion deliberation encountered an error: {}. Falling back to candidate heuristic.", e.getMessage());
            }
            finally
            {
                activeContext.recordJudgeDuration(System.currentTimeMillis() - deliberationStartMs);
            }
        }

        return deliberateCandidatesHeuristically(call, candidates, deliberationReason, instruction);
    }

    private InterceptionVerdict buildExhaustionVerdict(
            final ToolCall call,
            final String selector,
            final String lastProposal,
            final int maxTurns,
            final boolean probingSupported,
            final Map<String, LocatorProbeResult> probedCache,
            final Set<String> eligibleFallbackLocators,
            final Map<String, Double> initialCandidateScores,
            final ExecutionContext activeContext,
            final int probeDepth,
            final String instruction)
    {
        LOGGER.warn("⚠️ [Quality Judge] Reached max turns ({}) without explicit consensus. Evaluating last proposal: '{}'", maxTurns, lastProposal);

        if (lastProposal != null && !lastProposal.isBlank() && !lastProposal.equals(selector))
        {
            if (isContainerHijack(selector, lastProposal, call.toolName()) || isPositionalHijack(selector, lastProposal, instruction))
            {
                return InterceptionVerdict.allow("Hijack rejected in exhaustion fallback; retaining original locator: " + selector);
            }
        }

        if (!probingSupported)
        {
            if (lastProposal != null && !lastProposal.isBlank() && !lastProposal.equals(selector))
            {
                final ObjectNode newArgs = call.arguments().deepCopy();
                applyLocator(newArgs, lastProposal);
                final ToolCall adjusted = new ToolCall(call.callId(), call.toolName(), newArgs);
                return InterceptionVerdict.deliberated(adjusted, "Max discussion turns (" + maxTurns + ") reached; proceeded with last proposal: " + lastProposal);
            }
            return InterceptionVerdict.allow("Max discussion turns (" + maxTurns + ") reached; proceeded with locator: " + selector);
        }

        if (lastProposal != null && !lastProposal.isBlank() && !probedCache.containsKey(lastProposal))
        {
            final List<LocatorProbeResult> finalProbe = probeCandidateLocators(List.of(lastProposal), activeContext, probeDepth);
            cacheProbeResults(finalProbe, probedCache);
        }
        if (selector != null && !selector.isBlank() && !probedCache.containsKey(selector))
        {
            final List<LocatorProbeResult> origProbe = probeCandidateLocators(List.of(selector), activeContext, probeDepth);
            cacheProbeResults(origProbe, probedCache);
        }

        final int lastTier = (lastProposal != null && !lastProposal.isBlank())
                ? classifyProbeTier(probedCache.get(lastProposal))
                : 0;

        if (lastTier == 3)
        {
            if (!lastProposal.equals(selector))
            {
                final ObjectNode newArgs = call.arguments().deepCopy();
                applyLocator(newArgs, lastProposal);
                final ToolCall adjusted = new ToolCall(call.callId(), call.toolName(), newArgs);
                return InterceptionVerdict.deliberated(adjusted, "Max discussion turns (" + maxTurns + ") reached; proceeded with last proposal: " + lastProposal);
            }
            return InterceptionVerdict.allow("Max discussion turns (" + maxTurns + ") reached; proceeded with locator: " + selector);
        }

        final String bestVerified = selectBestVerifiedFallback(
                probedCache, eligibleFallbackLocators, initialCandidateScores, selector, lastProposal, call.toolName(), instruction);
        final int bestTier = bestVerified != null ? classifyProbeTier(probedCache.get(bestVerified)) : 0;

        if (bestTier == 3)
        {
            if (bestVerified.equals(lastProposal))
            {
                if (!lastProposal.equals(selector))
                {
                    final ObjectNode newArgs = call.arguments().deepCopy();
                    applyLocator(newArgs, lastProposal);
                    final ToolCall adjusted = new ToolCall(call.callId(), call.toolName(), newArgs);
                    return InterceptionVerdict.deliberated(adjusted, "Max discussion turns (" + maxTurns + ") reached; proceeded with last proposal: " + lastProposal);
                }
                return InterceptionVerdict.allow("Max discussion turns (" + maxTurns + ") reached; proceeded with locator: " + selector);
            }

            if (!bestVerified.equals(selector))
            {
                final ObjectNode newArgs = call.arguments().deepCopy();
                applyLocator(newArgs, bestVerified);
                final ToolCall adjusted = new ToolCall(call.callId(), call.toolName(), newArgs);
                return InterceptionVerdict.deliberated(
                        adjusted,
                        "Max discussion turns (" + maxTurns + ") reached; last proposal '" + lastProposal + "' unusable; fell back to verified candidate: " + bestVerified);
            }

            return InterceptionVerdict.allow(
                    "Max discussion turns (" + maxTurns + ") reached; last proposal '" + lastProposal + "' unusable; retaining original locator: " + selector);
        }

        if (isNegativeStateAssertion(call))
        {
            return InterceptionVerdict.allow(
                    "Max discussion turns (" + maxTurns + ") reached for negative-state assertion; retaining original locator: " + selector);
        }

        final String telemetry = formatExhaustionProbeTelemetry(selector, lastProposal, probedCache);
        LOGGER.warn("⚠️ [Quality Judge] Exhausted {} turn(s) without finding a unique visible locator for '{}'; returning RETRY_WITH_FEEDBACK. Probe telemetry: {}",
                maxTurns, selector, telemetry);
        return InterceptionVerdict.retryWithFeedback(
                call.callId(),
                "Quality Judge exhausted " + maxTurns + " deliberation turn(s) without finding a unique visible locator for '" + selector
                        + "'. Live probe telemetry: " + telemetry,
                "Refine the selector using a unique parent container, semantic attribute (e.g. id, data-testid, aria-label), or ':visible' / 'role=...' filter, or inspect the DOM with 'query_dom' / 'mark_elements' before retrying."
        );
    }

    private static boolean isNegativeStateAssertion(final ToolCall call)
    {
        if (call == null || call.toolName() == null)
        {
            return false;
        }
        final String rawName = call.toolName();
        final String toolName = rawName.startsWith("browser_") ? rawName.substring("browser_".length()) : rawName;
        if (!"assert_element_state".equals(toolName))
        {
            return false;
        }
        final JsonNode args = call.arguments();
        if (args == null)
        {
            return false;
        }
        String rawState = args.path("state").asText("");
        if (rawState.isBlank())
        {
            rawState = args.path("expectedState").asText("");
        }
        if (rawState.isBlank())
        {
            return false;
        }
        final String[] tokens = rawState.toLowerCase(Locale.ROOT).split("[,\\s]+");
        for (final String token : tokens)
        {
            if ("hidden".equals(token) || "absent".equals(token) || "invisible".equals(token)
                    || "not_visible".equals(token) || "not_exist".equals(token) || "detached".equals(token))
            {
                return true;
            }
        }
        return false;
    }

    private static String formatExhaustionProbeTelemetry(
            final String selector,
            final String lastProposal,
            final Map<String, LocatorProbeResult> probedCache)
    {
        final Set<String> orderedLocators = new LinkedHashSet<>();
        if (selector != null && !selector.isBlank())
        {
            orderedLocators.add(selector);
        }
        if (lastProposal != null && !lastProposal.isBlank())
        {
            orderedLocators.add(lastProposal);
        }
        if (probedCache != null)
        {
            for (final String loc : probedCache.keySet())
            {
                if (loc != null && !loc.isBlank())
                {
                    orderedLocators.add(loc);
                }
            }
        }

        final List<String> entries = new ArrayList<>();
        for (final String loc : orderedLocators)
        {
            if (entries.size() >= 5)
            {
                break;
            }
            final LocatorProbeResult pr = probedCache != null ? probedCache.get(loc) : null;
            if (pr == null)
            {
                continue;
            }
            if (pr.getErrorMessage() != null)
            {
                entries.add("'" + loc + "': ERROR (" + pr.getErrorMessage() + ")");
            }
            else if (pr.getMatchCount() == 0)
            {
                entries.add("'" + loc + "': 0 matches (dead)");
            }
            else if (classifyProbeTier(pr) == 1)
            {
                entries.add("'" + loc + "': " + pr.getMatchCount() + " match(es), all hidden");
            }
            else if (classifyProbeTier(pr) == 2)
            {
                final long visibleCount = pr.getMatches().stream().filter(ProbeElementSummary::isVisible).count();
                entries.add("'" + loc + "': " + pr.getMatchCount() + " matches (ambiguous, " + visibleCount + " visible in probe sample)");
            }
            else
            {
                entries.add("'" + loc + "': " + pr.getMatchCount() + " match(es)");
            }
        }
        return entries.isEmpty() ? "no probe details available" : String.join("; ", entries);
    }

    private static boolean cacheProbeResults(
            final List<LocatorProbeResult> results,
            final Map<String, LocatorProbeResult> cache)
    {
        if (results == null || results.isEmpty())
        {
            return false;
        }
        boolean anySupported = false;
        for (final LocatorProbeResult pr : results)
        {
            if (pr == null)
            {
                continue;
            }
            if (pr.isSupported())
            {
                anySupported = true;
            }
            final String loc = pr.getCandidateLocator();
            if (loc != null && !loc.isBlank())
            {
                cache.put(loc, pr);
            }
        }
        return anySupported;
    }

    private static int classifyProbeTier(final LocatorProbeResult pr)
    {
        if (pr == null || !pr.isSupported() || pr.getErrorMessage() != null || pr.getMatchCount() < 1)
        {
            return 0;
        }
        final List<ProbeElementSummary> matches = pr.getMatches();
        final boolean allHidden = !matches.isEmpty() && matches.stream().noneMatch(ProbeElementSummary::isVisible);
        if (allHidden)
        {
            return 1;
        }
        return pr.getMatchCount() == 1 ? 3 : 2;
    }

    private String selectBestVerifiedFallback(
            final Map<String, LocatorProbeResult> probedCache,
            final Set<String> eligibleFallbackLocators,
            final Map<String, Double> initialCandidateScores,
            final String originalSelector,
            final String lastProposal,
            final String toolName,
            final String instruction)
    {
        String bestLoc = null;
        LocatorProbeResult bestProbe = null;
        int bestTier = 0;

        for (final Map.Entry<String, LocatorProbeResult> entry : probedCache.entrySet())
        {
            final String loc = entry.getKey();
            final LocatorProbeResult pr = entry.getValue();
            if (loc == null || loc.isBlank())
            {
                continue;
            }
            if (!eligibleFallbackLocators.contains(loc) && !loc.equals(lastProposal))
            {
                continue;
            }
            if (!loc.equals(originalSelector)
                    && (isContainerHijack(originalSelector, loc, toolName) || isPositionalHijack(originalSelector, loc, instruction)))
            {
                continue;
            }
            final int tier = classifyProbeTier(pr);
            if (tier == 0)
            {
                continue;
            }
            if (isBetterVerifiedCandidate(loc, pr, tier, bestLoc, bestProbe, bestTier, initialCandidateScores, originalSelector, lastProposal))
            {
                bestLoc = loc;
                bestProbe = pr;
                bestTier = tier;
            }
        }
        return bestLoc;
    }

    private static boolean isBetterVerifiedCandidate(
            final String candidateLoc,
            final LocatorProbeResult candidateProbe,
            final int candidateTier,
            final String bestLoc,
            final LocatorProbeResult bestProbe,
            final int bestTier,
            final Map<String, Double> initialCandidateScores,
            final String originalSelector,
            final String lastProposal)
    {
        if (bestLoc == null)
        {
            return true;
        }
        if (candidateTier != bestTier)
        {
            return candidateTier > bestTier;
        }
        if (candidateTier == 2 && candidateProbe.getMatchCount() != bestProbe.getMatchCount())
        {
            return candidateProbe.getMatchCount() < bestProbe.getMatchCount();
        }
        final int candidateQuality = LocatorImprover.scoreLocator(candidateLoc);
        final int bestQuality = LocatorImprover.scoreLocator(bestLoc);
        if (candidateQuality != bestQuality)
        {
            return candidateQuality > bestQuality;
        }
        final double candidateInitScore = initialCandidateScores.getOrDefault(candidateLoc, 0.0);
        final double bestInitScore = initialCandidateScores.getOrDefault(bestLoc, 0.0);
        if (Double.compare(candidateInitScore, bestInitScore) != 0)
        {
            return candidateInitScore > bestInitScore;
        }
        if (candidateLoc.equals(originalSelector) && !bestLoc.equals(originalSelector))
        {
            return true;
        }
        if (bestLoc.equals(originalSelector) && !candidateLoc.equals(originalSelector))
        {
            return false;
        }
        return candidateLoc.equals(lastProposal) && !bestLoc.equals(lastProposal);
    }

    private List<LocatorProbeResult> probeCandidateLocators(
            final List<String> candidateLocators,
            final ExecutionContext activeContext,
            final int maxDepth)
    {
        final Object executorObj = activeContext != null ? activeContext.getTransientData().get(ExecutionContext.KEY_TARGET_EXECUTOR) : null;
        if (executorObj instanceof final TargetExecutor targetExecutor && targetExecutor.supportsLocatorProbing())
        {
            return targetExecutor.probeLocators(candidateLocators, maxDepth);
        }
        if (activeContext != null && activeContext.getTransientData().get(ExecutionContext.KEY_SESSION) instanceof final AiSession session
                && session.getTargetExecutor() != null && session.getTargetExecutor().supportsLocatorProbing())
        {
            return session.getTargetExecutor().probeLocators(candidateLocators, maxDepth);
        }
        if (WebDriverRunner.hasWebDriverStarted())
        {
            return SelenideLocatorProber.probe(WebDriverRunner.getWebDriver(), candidateLocators, maxDepth);
        }
        return candidateLocators.stream().map(LocatorProbeResult::unsupported).toList();
    }

    private static void recordMetrics(final ExecutionContext activeContext, final LlmResponse response)
    {
        if (activeContext == null)
        {
            return;
        }
        final Integer totalCalls = (Integer) activeContext.getTransientData().getOrDefault(ExecutionContext.KEY_TOTAL_LLM_CALLS, 0);
        activeContext.getTransientData().put(ExecutionContext.KEY_TOTAL_LLM_CALLS, totalCalls + 1);
        final Integer judgeCalls = (Integer) activeContext.getTransientData().getOrDefault(ExecutionContext.KEY_JUDGE_CALL_COUNT, 0);
        activeContext.getTransientData().put(ExecutionContext.KEY_JUDGE_CALL_COUNT, judgeCalls + 1);

        final TokenUsage newUsage = response != null ? response.tokenUsage() : null;
        if (newUsage != null)
        {
            final TokenUsage existing = (TokenUsage) activeContext.getTransientData().get(ExecutionContext.KEY_JUDGE_TOKEN_USAGE);
            if (existing != null)
            {
                activeContext.getTransientData().put(ExecutionContext.KEY_JUDGE_TOKEN_USAGE, new TokenUsage(
                        existing.inputTokenCount() + newUsage.inputTokenCount(),
                        existing.outputTokenCount() + newUsage.outputTokenCount(),
                        existing.totalTokenCount() + newUsage.totalTokenCount(),
                        existing.cachedTokenCount() + newUsage.cachedTokenCount()
                ));
            }
            else
            {
                activeContext.getTransientData().put(ExecutionContext.KEY_JUDGE_TOKEN_USAGE, newUsage);
            }
        }
    }

    private InterceptionVerdict deliberateWithLlmJudgeSingleShot(
            final ToolCall call,
            final String selector,
            final List<LocatorCandidate> candidates,
            final ExecutionContext activeContext,
            final String deliberationReason)
    {
        final String instruction = activeContext != null
                ? (String) activeContext.getTransientData().getOrDefault(ExecutionContext.KEY_CURRENT_INSTRUCTION, "")
                : "";
        final AiSession session = activeContext != null
                ? (AiSession) activeContext.getTransientData().get(ExecutionContext.KEY_SESSION)
                : null;

        if (this.config.isJudgeEnabled() && session != null && session.getLlmRegistry() != null)
        {
            final long deliberationStartMs = System.currentTimeMillis();
            try
            {
                final Object stateObj = activeContext.getTransientData().get(ExecutionContext.KEY_LAST_STATE);
                final String domContext = stateObj instanceof final SutState sutState ? sutState.getTextContent() : "";

                final String primaryTarget = !selector.isEmpty() ? selector : (!candidates.isEmpty() ? candidates.get(0).getLocator() : "");
                final String actionValue = extractActionValue(call.arguments());
                final Action proposedAction = new Action(
                        call.toolName(),
                        primaryTarget,
                        actionValue,
                        "",
                        "",
                        call.arguments().path("regex").asBoolean(false));
                proposedAction.setCandidateLocators(candidates);

                final QualityJudgePrompt judgePrompt = new QualityJudgePrompt();
                final LlmRequest request = judgePrompt.compileRequest(instruction, domContext, proposedAction, this.config);

                final LlmProvider provider = session.getLlmRegistry().getProvider(LlmCapability.TEXT_ONLY);
                LOGGER.debug("💬 [Quality Judge] Deliberating proposed locator '{}' with LLM provider '{}'",
                        proposedAction.getTarget(), provider.getClass().getSimpleName());

                if (session.getEventBus() != null)
                {
                    session.getEventBus().dispatch(new LlmRequestSentEvent(request, "JUDGE"));
                }
                final long startTime = System.currentTimeMillis();
                final LlmResponse response = provider.chat(request);
                final long durationMs = System.currentTimeMillis() - startTime;

                if (session.getEventBus() != null)
                {
                    session.getEventBus().dispatch(new LlmResponseReceivedEvent(request, response, durationMs, "JUDGE"));
                }

                recordMetrics(activeContext, response);

                if (response != null && response.isTruncated())
                {
                    LOGGER.warn("⚠️ Quality Judge single-shot response truncated (finishReason: {}); retaining primary locator '{}'.",
                        response.finishReason() != null ? response.finishReason() : "LENGTH", selector);
                }
                else if (response != null && response.content() != null)
                {
                    final QualityJudgeResult judgeResult = judgePrompt.parseResponse(response.content());
                    LOGGER.info("⚖️ Quality Judge Judgment: {} | Chosen Locator: '{}' | Reasoning: {}",
                            judgeResult.getJudgment(), judgeResult.getChosenLocator(), judgeResult.getReasoning());

                    final String chosen = judgeResult.getChosenLocator();
                    final boolean hasChosenLocator = chosen != null && !chosen.isBlank();
                    final boolean locatorChanged = hasChosenLocator && !chosen.equals(selector);
                    if (locatorChanged && (isContainerHijack(selector, chosen, call.toolName()) || isPositionalHijack(selector, chosen, instruction)))
                    {
                        LOGGER.warn("🚨 [Quality Judge] Single-shot proposal '{}' is a hijack of '{}'. Retaining original locator.", chosen, selector);
                        return InterceptionVerdict.allow(
                                "Hijack rejected; retaining original locator: " + selector + " (" + judgeResult.getReasoning() + ")"
                        );
                    }
                    final ObjectNode newArgs = call.arguments().deepCopy();
                    if (locatorChanged)
                    {
                        applyLocator(newArgs, chosen);
                    }
                    final boolean valueOrRegexChanged = applyJudgeValueAndRegex(newArgs, judgeResult, call.toolName());
                    if (locatorChanged || valueOrRegexChanged)
                    {
                        final ToolCall adjusted = new ToolCall(call.callId(), call.toolName(), newArgs);
                        final String updateDesc = locatorChanged && valueOrRegexChanged
                                ? "locator: " + chosen + " and value/regex: " + judgeResult.getChosenValue()
                                : (locatorChanged ? "locator: " + chosen : "value/regex: " + judgeResult.getChosenValue());
                        return InterceptionVerdict.deliberated(
                                adjusted,
                                "LLM Quality Judge selected refined " + updateDesc + " (" + judgeResult.getReasoning() + ")"
                        );
                    }
                    if ("REJECTED".equalsIgnoreCase(judgeResult.getJudgment()) && this.config.isJudgeRecommendMarkerEnabled())
                    {
                        LOGGER.info("⚖️ Quality Judge rejected proposed locator '{}' ({}); recommending mark_elements", selector, judgeResult.getReasoning());
                        return InterceptionVerdict.retryWithFeedback(
                                call.callId(),
                                "LLM Quality Judge rejected proposed locator '" + selector + "': " + judgeResult.getReasoning(),
                                "Invoke tool 'mark_elements' to overlay high-contrast visual markers on screen and target the control visually via marker index (e.g. click(target: \"marker:N\"))."
                        );
                    }
                    return InterceptionVerdict.allow(
                            "LLM Quality Judge confirmed locator: " + selector + " (" + judgeResult.getReasoning() + ")"
                    );
                }
            }
            catch (final Exception e)
            {
                LOGGER.warn("⚠️ Quality Judge LLM deliberation encountered an error: {}. Falling back to candidate heuristic.", e.getMessage());
            }
            finally
            {
                activeContext.recordJudgeDuration(System.currentTimeMillis() - deliberationStartMs);
            }
        }

        // Fallback: heuristic candidate deliberation
        return deliberateCandidatesHeuristically(call, candidates, deliberationReason, instruction);
    }

    private InterceptionVerdict deliberateCandidatesHeuristically(
            final ToolCall call,
            final List<LocatorCandidate> candidates,
            final String deliberationReason)
    {
        return deliberateCandidatesHeuristically(call, candidates, deliberationReason, "");
    }

    private InterceptionVerdict deliberateCandidatesHeuristically(
            final ToolCall call,
            final List<LocatorCandidate> candidates,
            final String deliberationReason,
            final String instruction)
    {
        LocatorCandidate bestCandidate = candidates.get(0);
        int bestWeight = getStrategyWeight(bestCandidate.getStrategy());

        for (int i = 1; i < candidates.size(); i++)
        {
            final LocatorCandidate cand = candidates.get(i);
            final int weight = getStrategyWeight(cand.getStrategy());
            if (weight > bestWeight || (weight == bestWeight && cand.getScore() > bestCandidate.getScore()))
            {
                bestCandidate = cand;
                bestWeight = weight;
            }
        }

        if (bestCandidate.getScore() < 0.40 && this.config.isJudgeRecommendMarkerEnabled())
        {
            LOGGER.info("⚖️ Quality Judge heuristic deliberation found no resilient candidate (best score: {} < 0.40); recommending mark_elements", bestCandidate.getScore());
            return InterceptionVerdict.retryWithFeedback(
                    call.callId(),
                    "No resilient locator candidate found (best score: " + Math.round(bestCandidate.getScore() * 10) + "/10 for '" + bestCandidate.getLocator() + "').",
                    "Invoke tool 'mark_elements' to overlay high-contrast visual markers on screen and target the control visually via marker index (e.g. click(target: \"marker:N\"))."
            );
        }

        final String chosenLocator = bestCandidate.getLocator();
        final JsonNode args = call.arguments();
        final String originalSelector = args.path("selector").asText("");

        if (!chosenLocator.isEmpty() && !chosenLocator.equals(originalSelector))
        {
            if (isPositionalHijack(originalSelector, chosenLocator, instruction))
            {
                LOGGER.warn("🚨 [Quality Judge] Heuristic deliberation proposal '{}' is a positional hijack of '{}' for ordinal instruction. Retaining original locator.", chosenLocator, originalSelector);
                return InterceptionVerdict.allow("Positional hijack rejected in heuristic deliberation; retaining original locator: " + originalSelector);
            }

            final ObjectNode newArgs = args.deepCopy();
            newArgs.put("selector", chosenLocator);
            final ToolCall adjustedCall = new ToolCall(call.callId(), call.toolName(), newArgs);
            return InterceptionVerdict.deliberated(
                    adjustedCall,
                    deliberationReason + " -> Resolved to most resilient candidate: " + chosenLocator
            );
        }

        return InterceptionVerdict.deliberated(
                call,
                deliberationReason + " -> Confirmed candidate: " + bestCandidate.getLocator()
        );
    }

    private static String determineStrategy(final String locator)
    {
        if (locator == null)
        {
            return "UNKNOWN";
        }
        final String trimmed = locator.trim();
        if (trimmed.startsWith("#") || trimmed.contains("#"))
        {
            return "ID";
        }
        if (trimmed.contains("data-testid") || trimmed.contains("data-test") || trimmed.contains("data-qa") || trimmed.contains("data-cy"))
        {
            return "TEST_ID";
        }
        if (trimmed.contains("aria-label"))
        {
            return "ARIA";
        }
        if (trimmed.contains("[name="))
        {
            return "NAME";
        }
        if (trimmed.contains("[title="))
        {
            return "TITLE";
        }
        if (trimmed.contains("placeholder"))
        {
            return "PLACEHOLDER";
        }
        if (trimmed.startsWith("."))
        {
            return "CLASS";
        }
        if (trimmed.contains("data-ai"))
        {
            return "DATA_AI";
        }
        return "ATTRIBUTE";
    }

    private static int getStrategyWeight(final String strategy)
    {
        if (strategy == null)
        {
            return 0;
        }
        return switch (strategy.toUpperCase())
        {
            case "DATA_AI", "AI_ID" -> 100;
            case "ID" -> 90;
            case "TEST_ID", "DATA_TESTID", "DATA-TESTID" -> 85;
            case "ACCESSIBILITY", "ARIA" -> 80;
            case "ATTRIBUTE", "NAME", "TITLE" -> 70;
            case "PLACEHOLDER" -> 60;
            case "TEXT" -> 50;
            case "CLASS" -> 40;
            default -> 10;
        };
    }

    /**
     * Determines whether a proposed candidate or refinement hijacks an intentional positional selector
     * by replacing it with a static non-positional attribute selector when an ordinal was commanded.
     *
     * @param originalSelector the selector chosen by the agent or originally proposed
     * @param proposedLocator the locator proposed or refined by the Quality Judge
     * @param instruction the current instruction text
     * @return true if the proposed locator replaces an intentional positional selector with a non-positional one
     */
    boolean isPositionalHijack(final String originalSelector, final String proposedLocator, final String instruction)
    {
        if (originalSelector == null || originalSelector.isBlank() || proposedLocator == null || proposedLocator.isBlank())
        {
            return false;
        }
        if (originalSelector.trim().equals(proposedLocator.trim()))
        {
            return false;
        }
        if (LocatorImprover.isPositional(originalSelector) && !LocatorImprover.isPositional(proposedLocator))
        {
            if (LocatorImprover.isOrdinalInstruction(instruction))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Determines whether a proposed locator replaces a specific interactive element with an ancestor container
     * (e.g. replacing a button or link click with clicking an entire product card or article).
     *
     * @param originalSelector the selector chosen by the agent or originally proposed
     * @param proposedLocator the locator proposed or refined by the Quality Judge
     * @param toolName the active tool name (e.g., "click", "hover")
     * @return true if the proposed locator is an ancestor container hijack, false otherwise
     */
    boolean isContainerHijack(final String originalSelector, final String proposedLocator, final String toolName)
    {
        if (originalSelector == null || originalSelector.isBlank() || proposedLocator == null || proposedLocator.isBlank())
        {
            return false;
        }
        if (originalSelector.trim().equals(proposedLocator.trim()))
        {
            return false;
        }
        if (toolName != null)
        {
            final String lowerTool = toolName.toLowerCase();
            final boolean isInteractive = lowerTool.contains("click") || lowerTool.contains("hover")
                    || lowerTool.contains("type") || lowerTool.contains("clear") || lowerTool.contains("press")
                    || lowerTool.contains("select") || lowerTool.contains("check");
            if (!isInteractive)
            {
                return false;
            }
        }

        final String origClean = originalSelector.trim();
        final String propClean = proposedLocator.trim();

        // Syntactic check: CSS hierarchy where proposedLocator is an explicit ancestor of originalSelector
        if (origClean.startsWith(propClean + " ") || origClean.startsWith(propClean + " >") || origClean.startsWith(propClean + ">"))
        {
            LOGGER.warn("🚨 [Quality Judge] Container hijack detected via selector syntax: proposed '{}' is an ancestor of '{}'",
                    proposedLocator, originalSelector);
            return true;
        }

        if (WebDriverRunner.hasWebDriverStarted())
        {
            try
            {
                final WebDriver driver = WebDriverRunner.getWebDriver();
                final By origBy = LocatorResolver.resolveLocator(origClean);
                final By propBy = LocatorResolver.resolveLocator(propClean);
                final List<WebElement> origList = driver.findElements(origBy);
                final List<WebElement> propList = driver.findElements(propBy);

                if (!origList.isEmpty() && !propList.isEmpty())
                {
                    final WebElement orig = origList.get(0);
                    final WebElement prop = propList.get(0);

                    if (driver instanceof final JavascriptExecutor js)
                    {
                        final Object result = js.executeScript(
                                "try {"
                                        + "  const prop = arguments[0];"
                                        + "  const orig = arguments[1];"
                                        + "  if (!prop || !orig || prop === orig) { return false; }"
                                        + "  if (!prop.contains(orig)) { return false; }"
                                        + "  const origTag = orig.tagName ? orig.tagName.toLowerCase() : '';"
                                        + "  const propTag = prop.tagName ? prop.tagName.toLowerCase() : '';"
                                        + "  const interactiveTags = ['button', 'a', 'input', 'select', 'textarea'];"
                                        + "  const origRole = orig.getAttribute ? orig.getAttribute('role') : null;"
                                        + "  const isOrigInteractive = interactiveTags.includes(origTag) || origRole === 'button' || origRole === 'link';"
                                        + "  const containerTags = ['div', 'article', 'section', 'li', 'ul', 'ol', 'main', 'form', 'body', 'aside', 'header', 'footer', 'tr', 'td'];"
                                        + "  if (isOrigInteractive && (containerTags.includes(propTag) || !interactiveTags.includes(propTag))) { return true; }"
                                        + "  if (containerTags.includes(propTag)) { return true; }"
                                        + "  return false;"
                                        + "} catch(e) { return false; }",
                                prop, orig);

                        if (Boolean.TRUE.equals(result))
                        {
                            LOGGER.warn("🚨 [Quality Judge] Container hijack detected via DOM check: proposed '{}' contains original target '{}'",
                                    proposedLocator, originalSelector);
                            return true;
                        }
                    }
                }
            }
            catch (final Exception e)
            {
                LOGGER.debug("Could not verify container hijack via WebDriver: {}", e.getMessage());
            }
        }

        return false;
    }

    private static void applyLocator(final ObjectNode args, final String newLocator)
    {
        if (args.has("target") && !args.has("selector"))
        {
            args.put("target", newLocator);
        }
        else
        {
            args.put("selector", newLocator);
        }
    }

    private static String extractActionValue(final JsonNode args)
    {
        if (args == null)
        {
            return "";
        }
        if (args.hasNonNull("expectedText") && !args.path("expectedText").asText().isBlank())
        {
            return args.path("expectedText").asText("");
        }
        if (args.hasNonNull("expectedValue") && !args.path("expectedValue").asText().isBlank())
        {
            return args.path("expectedValue").asText("");
        }
        if (args.hasNonNull("expected") && !args.path("expected").asText().isBlank())
        {
            return args.path("expected").asText("");
        }
        if (args.hasNonNull("text") && !args.path("text").asText().isBlank())
        {
            return args.path("text").asText("");
        }
        if (args.hasNonNull("value") && !args.path("value").asText().isBlank())
        {
            return args.path("value").asText("");
        }
        return "";
    }

    private static boolean applyJudgeValueAndRegex(
            final ObjectNode args,
            final QualityJudgeResult judgeResult,
            final String toolName)
    {
        if (args == null || judgeResult == null)
        {
            return false;
        }

        boolean modified = false;
        final String chosenValue = judgeResult.getChosenValue();
        if (chosenValue != null)
        {
            if (args.has("expectedText"))
            {
                if (!chosenValue.equals(args.path("expectedText").asText(null)))
                {
                    args.put("expectedText", chosenValue);
                    modified = true;
                }
            }
            else if (args.has("expectedValue"))
            {
                if (!chosenValue.equals(args.path("expectedValue").asText(null)))
                {
                    args.put("expectedValue", chosenValue);
                    modified = true;
                }
            }
            else if (args.has("expected"))
            {
                if (!chosenValue.equals(args.path("expected").asText(null)))
                {
                    args.put("expected", chosenValue);
                    modified = true;
                }
            }
            else if (args.has("text"))
            {
                if (!chosenValue.equals(args.path("text").asText(null)))
                {
                    args.put("text", chosenValue);
                    modified = true;
                }
            }
            else if (args.has("value"))
            {
                if (!chosenValue.equals(args.path("value").asText(null)))
                {
                    args.put("value", chosenValue);
                    modified = true;
                }
            }
            else
            {
                final String normalizedTool = toolName != null ? toolName.toLowerCase() : "";
                if (normalizedTool.contains("text"))
                {
                    args.put("expectedText", chosenValue);
                    modified = true;
                }
                else if (normalizedTool.contains("attribute") || normalizedTool.contains("assert_value") || normalizedTool.contains("browser_assert_value"))
                {
                    args.put("expectedValue", chosenValue);
                    modified = true;
                }
                else if (normalizedTool.contains("type") || normalizedTool.contains("fill"))
                {
                    args.put("text", chosenValue);
                    modified = true;
                }
                else if (normalizedTool.contains("select"))
                {
                    args.put("value", chosenValue);
                    modified = true;
                }
            }
        }

        if (judgeResult.isRegex())
        {
            final boolean currentRegex = args.path("regex").asBoolean(false);
            if (!currentRegex)
            {
                args.put("regex", true);
                modified = true;
            }
        }

        return modified;
    }

    private static boolean allCandidatesScoreBelow(final List<LocatorCandidate> candidates, final double threshold)
    {
        for (final LocatorCandidate candidate : candidates)
        {
            if (candidate.getScore() >= threshold)
            {
                return false;
            }
        }
        return true;
    }
}
