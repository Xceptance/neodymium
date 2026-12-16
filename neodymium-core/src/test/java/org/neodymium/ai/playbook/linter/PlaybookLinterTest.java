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
package org.neodymium.ai.playbook.linter;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.neodymium.ai.client.LlmCapability;
import org.neodymium.ai.client.LlmProvider;
import org.neodymium.ai.client.LlmRegistry;
import org.neodymium.ai.client.LlmRequest;
import org.neodymium.ai.client.LlmResponse;
import org.neodymium.ai.client.MockLlmProvider;
import org.neodymium.ai.client.ReasoningEffort;
import org.neodymium.ai.client.TokenUsage;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.event.ExecutionEventBus;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.runner.StateMachineRunner;
import org.neodymium.ai.session.AiSession;

/**
 * Unit tests for {@link PlaybookLinter}.
 *
 * @author AI-generated: Gemini 3.7 Flash
 * @author Xceptance GmbH 2026
 */
public final class PlaybookLinterTest
{
    private String originalEnabled;
    private String originalFailOnFindings;

    @BeforeEach
    public void setUp()
    {
        this.originalEnabled = System.getProperty("neodymium.ai.linter.enabled");
        this.originalFailOnFindings = System.getProperty("neodymium.ai.linter.failOnFindings");
    }

    @AfterEach
    public void tearDown()
    {
        if (this.originalEnabled != null)
        {
            System.setProperty("neodymium.ai.linter.enabled", this.originalEnabled);
        }
        else
        {
            System.clearProperty("neodymium.ai.linter.enabled");
        }
        if (this.originalFailOnFindings != null)
        {
            System.setProperty("neodymium.ai.linter.failOnFindings", this.originalFailOnFindings);
        }
        else
        {
            System.clearProperty("neodymium.ai.linter.failOnFindings");
        }
        System.clearProperty("neodymium.ai.linter.reasoningEffort");
        System.clearProperty("neodymium.ai.reasoningEffort");
        System.clearProperty("neodymium.ai.prelinter.enabled");
        System.clearProperty("neodymium.ai.prelint.enabled");
        AiConfiguration.resetInstance();
        ExecutionContext.setActiveContext(null);
    }

    @Test
    @DisplayName("Verify pre-flight linter is enabled by default without explicit property")
    public void testLinterEnabledByDefault()
    {
        System.clearProperty("neodymium.ai.linter.enabled");
        System.clearProperty("neodymium.ai.prelinter.enabled");
        System.clearProperty("neodymium.ai.prelint.enabled");
        AiConfiguration.resetInstance();

        assertTrue(AiConfiguration.getInstance().isLinterEnabled());
    }

    @Test
    @DisplayName("Verify pre-flight linter can be disabled via neodymium.ai.linter.enabled=false and aliases")
    public void testLinterCanBeDisabledViaProperty()
    {
        System.setProperty("neodymium.ai.linter.enabled", "false");
        AiConfiguration.resetInstance();
        assertFalse(AiConfiguration.getInstance().isLinterEnabled());

        System.setProperty("neodymium.ai.prelinter.enabled", "false");
        System.clearProperty("neodymium.ai.linter.enabled");
        AiConfiguration.resetInstance();
        assertFalse(AiConfiguration.getInstance().isLinterEnabled());

        System.setProperty("neodymium.ai.prelint.enabled", "false");
        System.clearProperty("neodymium.ai.prelinter.enabled");
        AiConfiguration.resetInstance();
        assertFalse(AiConfiguration.getInstance().isLinterEnabled());
    }

    @Test
    @DisplayName("Verify pre-flight linter is bypassed when disabled")
    public void testLinterDisabledBypassesExecution()
    {
        System.setProperty("neodymium.ai.linter.enabled", "false");
        AiConfiguration.resetInstance();

        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry registry = new LlmRegistry();
        registry.registerProvider(LlmCapability.LINTER, mockProvider);

        final AiSession session = AiSession.mock(new SessionData(), registry, new ExecutionEventBus(), null);
        final ExecutionContext context = session.getExecutionContext();
        ExecutionContext.setActiveContext(context);

        final PlaybookLinter linter = new PlaybookLinter(session);

        final List<PlaybookStep> steps = List.of(new PlaybookStep("Click Login"));
        final List<PlaybookLinterFinding> findings = linter.lint(steps, "Test Scenario");

        assertTrue(findings.isEmpty());
        assertNull(context.getTransientData().get(ExecutionContext.KEY_LINTER_CALL_COUNT));
    }

    @Test
    @DisplayName("Verify pre-flight linter is bypassed in replay strict mode")
    public void testLinterBypassedInReplayStrictMode()
    {
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry registry = new LlmRegistry();
        registry.registerProvider(LlmCapability.LINTER, mockProvider);

        final AiSession session = AiSession.mock(ExecutionMode.REPLAY_STRICT, new SessionData(), registry, new ExecutionEventBus(), null);
        final ExecutionContext context = session.getExecutionContext();
        ExecutionContext.setActiveContext(context);

        final PlaybookLinter linter = new PlaybookLinter(session);

        final List<PlaybookStep> steps = List.of(new PlaybookStep("Click Login"));
        final List<PlaybookLinterFinding> findings = linter.lint(steps, "Replay Test");

        assertTrue(findings.isEmpty());
        assertNull(context.getTransientData().get(ExecutionContext.KEY_LINTER_CALL_COUNT));
    }

    @Test
    @DisplayName("Verify pre-flight linter executes when enabled and records token metrics")
    public void testLinterEnabledExecutesAndTracksTokens()
    {
        System.setProperty("neodymium.ai.linter.enabled", "true");
        AiConfiguration.resetInstance();

        final String cannedJson = """
            {
              "findings": [
                {
                  "stepIndex": 1,
                  "category": "STEP_SPLITTING_CANDIDATE",
                  "severity": "WARNING",
                  "message": "Compound action instruction.",
                  "suggestedRewrite": "1. Step A\\n2. Step B",
                  "scope": null
                }
              ]
            }
            """;

        final MockLlmProvider mockProvider = new MockLlmProvider();
        mockProvider.addResponse(new LlmResponse(cannedJson, new TokenUsage(100, 50, 150, 20), "mock-linter-model"));

        final LlmRegistry registry = new LlmRegistry();
        registry.registerProvider(LlmCapability.LINTER, mockProvider);

        final AiSession session = AiSession.mock(new SessionData(), registry, new ExecutionEventBus(), null);
        final ExecutionContext context = session.getExecutionContext();
        ExecutionContext.setActiveContext(context);

        final PlaybookLinter linter = new PlaybookLinter(session);

        final PlaybookStep s1 = new PlaybookStep("Open menu and click Settings");
        s1.setLineNumber(5);
        s1.setSourceFile("menu.yaml");

        final List<PlaybookLinterFinding> findings = linter.lint(List.of(s1), "Navigation Check");

        assertEquals(1, findings.size());
        final PlaybookLinterFinding f = findings.get(0);
        assertEquals(1, f.stepIndex());
        assertEquals(5, f.lineNumber());
        assertEquals("menu.yaml", f.sourceFile());
        assertEquals(LinterCategory.STEP_SPLITTING_CANDIDATE, f.category());

        // Verify token accounting
        final TokenUsage recordedUsage = (TokenUsage) context.getTransientData().get(ExecutionContext.KEY_LINTER_TOKEN_USAGE);
        assertNotNull(recordedUsage);
        assertEquals(100, recordedUsage.inputTokenCount());
        assertEquals(50, recordedUsage.outputTokenCount());
        assertEquals(20, recordedUsage.cachedTokenCount());

        final Integer calls = (Integer) context.getTransientData().get(ExecutionContext.KEY_LINTER_CALL_COUNT);
        assertNotNull(calls);
        assertEquals(1, calls.intValue());
    }

    @Test
    @DisplayName("Verify linter degrades gracefully on provider errors")
    public void testLinterHandlesProviderExceptionGracefully()
    {
        System.setProperty("neodymium.ai.linter.enabled", "true");
        AiConfiguration.resetInstance();

        final LlmProvider failingProvider = new LlmProvider()
        {
            @Override
            public LlmResponse chat(final LlmRequest request)
            {
                throw new RuntimeException("Simulated LLM network timeout");
            }

            @Override
            public Set<LlmCapability> getCapabilities()
            {
                return Set.of(LlmCapability.LINTER);
            }
        };

        final LlmRegistry registry = new LlmRegistry();
        registry.registerProvider(LlmCapability.LINTER, failingProvider);

        final ExecutionContext context = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(context);

        final AiSession session = AiSession.mock(new SessionData(), registry, new ExecutionEventBus(), null);
        final PlaybookLinter linter = new PlaybookLinter(session);

        final List<PlaybookStep> steps = List.of(new PlaybookStep("Click Checkout"));
        final List<PlaybookLinterFinding> findings = linter.lint(steps, "Resilience Test");

        // Graceful return of empty findings
        assertTrue(findings.isEmpty());
    }

    @Test
    @DisplayName("Verify StateMachineRunner throws PlaybookLinterException when findings exist and failOnFindings is true")
    public void testStateMachineRunnerThrowsWhenFailOnFindingsEnabled()
    {
        System.setProperty("neodymium.ai.linter.enabled", "true");
        System.setProperty("neodymium.ai.linter.failOnFindings", "true");
        AiConfiguration.resetInstance();

        final String cannedJson = """
            {
              "findings": [
                {
                  "stepIndex": 1,
                  "category": "DANGLING_ANAPHORA",
                  "severity": "WARNING",
                  "message": "Step references 'its button' without context.",
                  "suggestedRewrite": "Group with previous step.",
                  "scope": null
                }
              ]
            }
            """;

        final MockLlmProvider mockProvider = new MockLlmProvider();
        mockProvider.addResponse(new LlmResponse(cannedJson, new TokenUsage(100, 50, 150, 20), "mock-linter-model"));

        final LlmRegistry registry = new LlmRegistry();
        registry.registerProvider(LlmCapability.LINTER, mockProvider);

        final AiSession session = AiSession.mock(new SessionData(), registry, new ExecutionEventBus(), null);
        final ExecutionContext context = session.getExecutionContext();
        ExecutionContext.setActiveContext(context);

        final PlaybookStep s1 = new PlaybookStep("Click its button");
        context.getTransientData().put("playbook.steps", List.of(s1));

        final StateMachineRunner runner = new StateMachineRunner(session);
        final PlaybookLinterException thrown = assertThrows(PlaybookLinterException.class, runner::run);

        assertEquals(1, thrown.getFindings().size());
        assertEquals(LinterCategory.DANGLING_ANAPHORA, thrown.getFindings().get(0).category());
    }

    @Test
    @DisplayName("Verify StateMachineRunner proceeds without exception when failOnFindings is false")
    public void testStateMachineRunnerContinuesWhenFailOnFindingsDisabled()
    {
        System.setProperty("neodymium.ai.linter.enabled", "true");
        System.setProperty("neodymium.ai.linter.failOnFindings", "false");
        AiConfiguration.resetInstance();

        final String cannedJson = """
            {
              "findings": [
                {
                  "stepIndex": 1,
                  "category": "DANGLING_ANAPHORA",
                  "severity": "WARNING",
                  "message": "Step references 'its button' without context.",
                  "suggestedRewrite": null,
                  "scope": null
                }
              ]
            }
            """;

        final MockLlmProvider mockProvider = new MockLlmProvider();
        mockProvider.addResponse(new LlmResponse(cannedJson, new TokenUsage(100, 50, 150, 20), "mock-linter-model"));

        final LlmRegistry registry = new LlmRegistry();
        registry.registerProvider(LlmCapability.LINTER, mockProvider);

        final AiSession session = AiSession.mock(new SessionData(), registry, new ExecutionEventBus(), null);
        final ExecutionContext context = session.getExecutionContext();
        ExecutionContext.setActiveContext(context);

        final PlaybookStep s1 = new PlaybookStep("Click its button");
        context.getTransientData().put("playbook.steps", List.of(s1));

        final StateMachineRunner runner = new StateMachineRunner(session);
        assertDoesNotThrow(runner::run);
    }

    @Test
    @DisplayName("Verify linter reasoning effort defaults to MEDIUM and honors configuration override")
    public void testLinterReasoningEffortConfiguration()
    {
        System.clearProperty("neodymium.ai.linter.reasoningEffort");
        System.clearProperty("neodymium.ai.reasoningEffort");
        System.clearProperty("neodymium.ai.prelinter.enabled");
        System.clearProperty("neodymium.ai.prelint.enabled");
        AiConfiguration.resetInstance();

        assertEquals(ReasoningEffort.MEDIUM, AiConfiguration.getInstance().getLinterReasoningEffort());

        System.setProperty("neodymium.ai.linter.reasoningEffort", "HIGH");
        AiConfiguration.resetInstance();
        assertEquals(ReasoningEffort.HIGH, AiConfiguration.getInstance().getLinterReasoningEffort());

        System.setProperty("neodymium.ai.linter.reasoningEffort", "invalid");
        AiConfiguration.resetInstance();
        assertEquals(ReasoningEffort.MEDIUM, AiConfiguration.getInstance().getLinterReasoningEffort());
    }

    @Test
    @DisplayName("Verify standalone PlaybookLinter executes with custom LlmProvider")
    public void testStandaloneLinterWithCustomProvider()
    {
        final String cannedJson = """
            {
              "findings": [
                {
                  "stepIndex": 1,
                  "category": "VAGUE_TARGET",
                  "severity": "WARNING",
                  "message": "Target button is ambiguous.",
                  "suggestedRewrite": "Click the Submit button in the footer"
                }
              ]
            }
            """;

        final MockLlmProvider mockProvider = new MockLlmProvider();
        mockProvider.addResponse(new LlmResponse(cannedJson, new TokenUsage(80, 40, 120, 10), "mock-linter-model"));

        final PlaybookLinter linter = new PlaybookLinter(mockProvider);
        final List<PlaybookStep> steps = List.of(new PlaybookStep("Click button"));
        final List<PlaybookLinterFinding> findings = linter.lint(steps, "Standalone Scenario");

        assertEquals(1, findings.size());
        final PlaybookLinterFinding finding = findings.get(0);
        assertEquals(1, finding.stepIndex());
        assertEquals(LinterCategory.VAGUE_TARGET, finding.category());
        assertEquals(LinterSeverity.WARNING, finding.severity());
        assertEquals("Target button is ambiguous.", finding.message());
        assertEquals("Click the Submit button in the footer", finding.suggestedRewrite());
    }

    @Test
    @DisplayName("Verify standalone PlaybookLinter returns empty list when no steps provided")
    public void testStandaloneLinterWithEmptySteps()
    {
        final MockLlmProvider mockProvider = new MockLlmProvider();
        final PlaybookLinter linter = new PlaybookLinter(mockProvider);
        assertTrue(linter.lint(null, "desc").isEmpty());
        assertTrue(linter.lint(List.of(), "desc").isEmpty());
    }

    @Test
    @DisplayName("Verify standalone PlaybookLinter returns empty list gracefully when no provider registered")
    public void testStandaloneLinterWhenNoProviderAvailable()
    {
        final PlaybookLinter linter = new PlaybookLinter((LlmProvider) null);
        final List<PlaybookStep> steps = List.of(new PlaybookStep("Click button"));
        final List<PlaybookLinterFinding> findings = linter.lint(steps, "Standalone Scenario");
        assertNotNull(findings);
        assertTrue(findings.isEmpty());
    }

    @Test
    @DisplayName("Verify lintWithResult returns successful result when LLM provider returns findings")
    public void testLintWithResultCapturesSuccess()
    {
        final String cannedJson = """
            {
              "findings": [
                {
                  "stepIndex": 1,
                  "category": "VAGUE_TARGET",
                  "severity": "WARNING",
                  "message": "Target button is ambiguous.",
                  "suggestedRewrite": "Click the Submit button in the footer"
                }
              ]
            }
            """;

        final MockLlmProvider mockProvider = new MockLlmProvider();
        mockProvider.addResponse(new LlmResponse(cannedJson, new TokenUsage(80, 40, 120, 10), "mock-linter-model"));

        final PlaybookLinter linter = new PlaybookLinter(mockProvider);
        final List<PlaybookStep> steps = List.of(new PlaybookStep("Click button"));
        final PlaybookLinterResult result = linter.lintWithResult(steps, "Standalone Scenario");

        assertNotNull(result);
        assertTrue(result.successful());
        assertNull(result.errorMessage());
        assertEquals(1, result.findings().size());
        assertEquals("Target button is ambiguous.", result.findings().get(0).message());
    }

    @Test
    @DisplayName("Verify lintWithResult returns failure when no provider is registered")
    public void testLintWithResultCapturesFailureWhenNoProvider()
    {
        final LlmRegistry emptyRegistry = new LlmRegistry();
        final AiSession session = AiSession.mock(new SessionData(), emptyRegistry, new ExecutionEventBus(), null);
        final PlaybookLinter linter = new PlaybookLinter(session);
        final List<PlaybookStep> steps = List.of(new PlaybookStep("Click button"));
        final PlaybookLinterResult result = linter.lintWithResult(steps, "Standalone Scenario");

        assertNotNull(result);
        assertFalse(result.successful());
        assertNotNull(result.errorMessage());
        assertTrue(result.errorMessage().contains("No LLM provider registered"));
        assertTrue(result.findings().isEmpty());
    }

    @Test
    @DisplayName("Verify lintWithResult captures failure when provider throws exception")
    public void testLintWithResultCapturesProviderException()
    {
        final LlmProvider failingProvider = new LlmProvider()
        {
            @Override
            public LlmResponse chat(final LlmRequest request)
            {
                throw new RuntimeException("Simulated LLM network timeout");
            }

            @Override
            public Set<LlmCapability> getCapabilities()
            {
                return Set.of(LlmCapability.LINTER);
            }
        };
        final PlaybookLinter linter = new PlaybookLinter(failingProvider);
        final List<PlaybookStep> steps = List.of(new PlaybookStep("Click button"));
        final PlaybookLinterResult result = linter.lintWithResult(steps, "Standalone Scenario");

        assertNotNull(result);
        assertFalse(result.successful());
        assertNotNull(result.errorMessage());
        assertTrue(result.errorMessage().contains("Simulated LLM network timeout"));
        assertTrue(result.findings().isEmpty());
    }

    @Test
    @DisplayName("Verify lintWithResult returns failure when linter is disabled via configuration")
    public void testLintWithResultCapturesFailureWhenDisabled()
    {
        System.setProperty("neodymium.ai.linter.enabled", "false");
        try
        {
            AiConfiguration.resetInstance();
            final MockLlmProvider mockProvider = new MockLlmProvider();
            final PlaybookLinter linter = new PlaybookLinter(mockProvider);
            final List<PlaybookStep> steps = List.of(new PlaybookStep("Click button"));
            final PlaybookLinterResult result = linter.lintWithResult(steps, "Standalone Scenario");

            assertNotNull(result);
            assertFalse(result.successful());
            assertNotNull(result.errorMessage());
            assertTrue(result.errorMessage().contains("disabled"));
            assertTrue(result.findings().isEmpty());
        }
        finally
        {
            System.clearProperty("neodymium.ai.linter.enabled");
            AiConfiguration.resetInstance();
        }
    }

    @Test
    @DisplayName("Verify session data can explicitly override and disable linter even when globally enabled")
    public void testLintWithResultHonorsSessionDataDisabledOverride()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("neodymium.ai.linter.enabled", "false", false);

        final MockLlmProvider mockProvider = new MockLlmProvider();
        final LlmRegistry registry = new LlmRegistry();
        registry.registerProvider(mockProvider);

        final AiSession session = AiSession.mock(sessionData, registry, new ExecutionEventBus(), null);
        final PlaybookLinter linter = new PlaybookLinter(session);
        final List<PlaybookStep> steps = List.of(new PlaybookStep("Click button"));
        final PlaybookLinterResult result = linter.lintWithResult(steps, "Scenario");

        assertNotNull(result);
        assertFalse(result.successful());
        assertNotNull(result.errorMessage());
        assertTrue(result.errorMessage().contains("disabled"));
        assertTrue(result.findings().isEmpty());
        assertNull(mockProvider.getLastRequest(), "Mock LLM provider should never have been invoked");
    }

    @Test
    @DisplayName("Verify standalone registry invalidates cache when provider is null so subsequent attempts re-bootstrap")
    public void testStandaloneRegistryRebootstrapsWhenProviderInitiallyNull()
    {
        final PlaybookLinter linter = new PlaybookLinter();
        final List<PlaybookStep> steps = List.of(new PlaybookStep("Click button"));

        // First attempt with no provider configured or invalid credentials fails
        final PlaybookLinterResult firstResult = linter.lintWithResult(steps, "Scenario");
        assertNotNull(firstResult);
        assertFalse(firstResult.successful());
        assertNotNull(firstResult.errorMessage());

        // Now configure mock provider as provider
        System.setProperty("neodymium.ai.provider", "mock");
        System.setProperty("neodymium.ai.linter.provider", "mock");
        try
        {
            AiConfiguration.resetInstance();
            final PlaybookLinterResult secondResult = linter.lintWithResult(steps, "Scenario");
            assertNotNull(secondResult);
            assertTrue(secondResult.successful(), "Standalone linter should re-bootstrap after configuration update");
        }
        finally
        {
            System.clearProperty("neodymium.ai.provider");
            System.clearProperty("neodymium.ai.linter.provider");
            AiConfiguration.resetInstance();
        }
    }

    @Test
    @DisplayName("Verify lintWithResult returns failure and skips context findings when response is truncated")
    public void testLintWithResultFailsWhenResponseIsTruncated()
    {
        System.setProperty("neodymium.ai.linter.enabled", "true");
        AiConfiguration.resetInstance();

        final MockLlmProvider mockProvider = new MockLlmProvider();
        mockProvider.addResponse(new LlmResponse(
            "{\"findings\":[{\"stepIndex\":1",
            new TokenUsage(100, 8192, 8292, 0),
            "gemini-3.8-flash",
            List.of(),
            null,
            true,
            "LENGTH"
        ));

        final LlmRegistry registry = new LlmRegistry();
        registry.registerProvider(LlmCapability.LINTER, mockProvider);
        final AiSession session = AiSession.mock(new SessionData(), registry, new ExecutionEventBus(), null);
        final ExecutionContext context = session.getExecutionContext();

        final PlaybookLinter linter = new PlaybookLinter(session);
        final PlaybookLinterResult result = linter.lintWithResult(List.of(new PlaybookStep("Click button")), "Truncated");

        assertFalse(result.successful(), "Truncated linter response must not report success with false zero findings.");
        assertNotNull(result.errorMessage());
        assertTrue(result.errorMessage().contains("LENGTH"));
        assertTrue(result.findings().isEmpty());
        assertNull(context.getTransientData().get(ExecutionContext.KEY_PLAYBOOK_LINTER_FINDINGS),
            "Failed truncated linter pass must not store empty findings in ExecutionContext.");
    }

    @Test
    @DisplayName("Verify lintWithResult returns failure on malformed or mid-finding truncated JSON")
    public void testLintWithResultFailsOnMalformedAndMidFindingTruncatedJson()
    {
        System.setProperty("neodymium.ai.linter.enabled", "true");
        AiConfiguration.resetInstance();

        final String midFindingTruncated = """
            {
              "findings": [
                {
                  "stepIndex": 1,
                  "category": "VAGUE_TARGET",
                  "severity": "WARNING",
                  "message": "Ambiguous target",
                  "suggestedRewrite": "Click Submit"
                },
                {
                  "stepIndex": 2,
                  "category": "TEMPORAL_FLO
            """;

        for (final String brokenPayload : List.of("{\"findings\":[{\"stepIndex\":1", midFindingTruncated, "plain text", "{\"wrong\":[]}"))
        {
            final MockLlmProvider mockProvider = new MockLlmProvider();
            mockProvider.addResponse(new LlmResponse(brokenPayload, new TokenUsage(50, 20, 70, 0), "mock-linter-model"));

            final LlmRegistry registry = new LlmRegistry();
            registry.registerProvider(LlmCapability.LINTER, mockProvider);
            final AiSession session = AiSession.mock(new SessionData(), registry, new ExecutionEventBus(), null);
            final ExecutionContext context = session.getExecutionContext();

            final PlaybookLinter linter = new PlaybookLinter(session);
            final PlaybookLinterResult result = linter.lintWithResult(List.of(new PlaybookStep("Click button")), "Broken");

            assertFalse(result.successful(), "Broken payload must produce failure result: " + brokenPayload);
            assertNotNull(result.errorMessage());
            assertTrue(result.findings().isEmpty());
            assertNull(context.getTransientData().get(ExecutionContext.KEY_PLAYBOOK_LINTER_FINDINGS));
        }
    }

    @Test
    @DisplayName("Verify lintWithResult succeeds with empty findings on valid empty findings JSON")
    public void testLintWithResultSucceedsOnValidEmptyFindingsArray()
    {
        System.setProperty("neodymium.ai.linter.enabled", "true");
        AiConfiguration.resetInstance();

        final MockLlmProvider mockProvider = new MockLlmProvider();
        mockProvider.addResponse(new LlmResponse("{\"findings\": []}", new TokenUsage(50, 10, 60, 0), "mock-linter-model"));

        final LlmRegistry registry = new LlmRegistry();
        registry.registerProvider(LlmCapability.LINTER, mockProvider);
        final AiSession session = AiSession.mock(new SessionData(), registry, new ExecutionEventBus(), null);
        final ExecutionContext context = session.getExecutionContext();

        final PlaybookLinter linter = new PlaybookLinter(session);
        final PlaybookLinterResult result = linter.lintWithResult(List.of(new PlaybookStep("Click \"Submit\" button")), "Valid");

        assertTrue(result.successful());
        assertNull(result.errorMessage());
        assertTrue(result.findings().isEmpty());
        assertNotNull(context.getTransientData().get(ExecutionContext.KEY_PLAYBOOK_LINTER_FINDINGS));
    }

    @Test
    @DisplayName("Verify on-demand linter runs even when neodymium.ai.linter.enabled=false")
    public void testOnDemandLinterRunsWhenGlobalLinterDisabled()
    {
        System.setProperty("neodymium.ai.linter.enabled", "false");
        System.setProperty("neodymium.ai.provider", "mock");
        System.setProperty("neodymium.ai.linter.provider", "mock");
        AiConfiguration.resetInstance();

        try
        {
            final PlaybookLinter onDemand = PlaybookLinter.forOnDemand();
            final PlaybookLinterResult result = onDemand.lintWithResult(List.of(new PlaybookStep("Click button")), "On-Demand");
            assertTrue(result.successful(), "On-demand linter must bypass neodymium.ai.linter.enabled=false");
        }
        finally
        {
            System.clearProperty("neodymium.ai.provider");
            System.clearProperty("neodymium.ai.linter.provider");
        }
    }

    @Test
    @DisplayName("Verify on-demand linter picks up external configDir edits immediately without caching or resetInstance")
    public void testOnDemandWorkspaceConfigScopeRefreshesWithoutResetInstance(@TempDir final Path tempDir) throws Exception
    {
        Files.writeString(tempDir.resolve("ai.properties"), """
            neodymium.ai.provider = gemini
            neodymium.ai.gemini.apiKey =
            """);

        System.setProperty("neodymium.ai.gemini.apiKey", "   ");
        try
        {
            final PlaybookLinter onDemand = PlaybookLinter.forOnDemand(() -> new AiConfiguration(tempDir));
            final PlaybookLinterResult missingResult = onDemand.lintWithResult(List.of(new PlaybookStep("Click button")), "Missing");
            assertFalse(missingResult.successful());
            assertEquals(PlaybookLinterResult.ERROR_CODE_API_KEY_MISSING, missingResult.errorCode());

            // Simulate editing workspace properties to switch linter to mock provider without calling resetInstance()
            Files.writeString(tempDir.resolve("ai.properties"), """
                neodymium.ai.provider = gemini
                neodymium.ai.linter.provider = mock
                """);
            final PlaybookLinterResult updatedResult = onDemand.lintWithResult(List.of(new PlaybookStep("Click button")), "Updated");
            assertTrue(updatedResult.successful(), "On-demand linter must reflect updated workspace config immediately");
        }
        finally
        {
            System.clearProperty("neodymium.ai.gemini.apiKey");
        }
    }

    @Test
    @DisplayName("Verify on-demand linter succeeds with linter-only config when global key is missing")
    public void testOnDemandLinterSucceedsWithLinterOnlyConfigWhenGlobalKeyMissing(@TempDir final Path tempDir) throws Exception
    {
        Files.writeString(tempDir.resolve("ai.properties"), """
            neodymium.ai.provider = gemini
            neodymium.ai.linter.provider = mock
            """);

        System.setProperty("neodymium.ai.gemini.apiKey", "   ");
        try
        {
            final PlaybookLinter onDemand = PlaybookLinter.forOnDemand(() -> new AiConfiguration(tempDir));
            final PlaybookLinterResult result = onDemand.lintWithResult(List.of(new PlaybookStep("Click button")), "Linter-only");
            assertTrue(result.successful(), "Linter-only mock provider must succeed even when global Gemini API key is blank");
        }
        finally
        {
            System.clearProperty("neodymium.ai.gemini.apiKey");
        }
    }

    @Test
    @DisplayName("Verify on-demand linter honors neodymium.ai.global.provider when linter provider is unset")
    public void testOnDemandLinterHonorsGlobalProviderOverride()
    {
        System.setProperty("neodymium.ai.global.provider", "mock");
        try
        {
            final PlaybookLinter onDemand = PlaybookLinter.forOnDemand();
            final PlaybookLinterResult result = onDemand.lintWithResult(List.of(new PlaybookStep("Click button")), "Global Override");
            assertTrue(result.successful(), "Standalone linter must fall back to neodymium.ai.global.provider before default gemini");
        }
        finally
        {
            System.clearProperty("neodymium.ai.global.provider");
        }
    }
}
