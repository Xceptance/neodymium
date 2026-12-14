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
package org.neodymium.ai.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xceptance.neodymium.ai.console.InteractiveStateBuilder;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.client.ChatMessage;
import org.neodymium.ai.client.LlmRequest;
import org.neodymium.ai.client.LlmResponse;
import org.neodymium.ai.client.ReasoningEffort;
import org.neodymium.ai.client.SutAttachment;
import org.neodymium.ai.client.TokenUsage;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.event.ExecutionEventBus;
import org.neodymium.ai.event.diagnostic.DiagnosticErrorEvent;
import org.neodymium.ai.event.diagnostic.DiagnosticWarningEvent;
import org.neodymium.ai.event.llm.LlmRequestSentEvent;
import org.neodymium.ai.event.llm.LlmResponseReceivedEvent;
import org.neodymium.ai.prompt.VerificationResult;
import org.neodymium.ai.event.structural.ActionExecutedEvent;
import org.neodymium.ai.event.structural.SessionFinishedEvent;
import org.neodymium.ai.event.structural.StateCapturedEvent;
import org.neodymium.ai.event.structural.StepFinishedEvent;
import org.neodymium.ai.event.structural.StepStartedEvent;
import org.neodymium.ai.executor.MockSutState;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.pipeline.HealingRequiredException;
import org.neodymium.ai.pipeline.StepStats;
import org.neodymium.ai.playbook.linter.LinterCategory;
import org.neodymium.ai.playbook.linter.LinterSeverity;
import org.neodymium.ai.playbook.linter.PlaybookLinterFinding;
import org.neodymium.ai.tool.ToolCall;

/**
 * Unit test suite for {@link PreliminaryReportListener}, {@link HtmlReportGenerator},
 * {@link MarkdownReportGenerator}, {@link JsonReportGenerator}, and {@link DiskReportFormat}.
 *
 * @author AI-generated: Gemini 3.7 Flash
 * @author Xceptance GmbH 2026
 */
public class PreliminaryReportListenerTest
{
    @TempDir
    Path tempFolder;

    @org.junit.jupiter.api.BeforeEach
    @org.junit.jupiter.api.AfterEach
    public void resetContext()
    {
        ExecutionContext.setActiveContext(null);
    }

    @Test
    @DisplayName("Verify that index generation handles unmappable characters safely")
    public void testIndexGenerationHandlesUnmappableSurrogatesSafely() throws Exception
    {
        final Path testDir = tempFolder.resolve("surrogate-reports");
        Files.createDirectories(testDir);

        final TestExecutionReport reportWithSurrogate = new TestExecutionReport();
        reportWithSurrogate.setTestName("SurrogateTest");
        reportWithSurrogate.setStatus("FAILED");
        reportWithSurrogate.setFailureReason("Malformed character \uD83D (lone surrogate) in output");
        reportWithSurrogate.setStartTimeMs(System.currentTimeMillis());

        final HtmlIndexReportGenerator generator = new HtmlIndexReportGenerator();
        generator.updateIndex(testDir, reportWithSurrogate, "SurrogateTest_20260826-000000");

        final Path indexPath = testDir.resolve("index.html");
        assertTrue(Files.exists(indexPath), "index.html must be generated even with lone surrogate characters");
    }

    @Test
    @DisplayName("Verify parsing and normalization of DiskReportFormat enum")
    public void testDiskReportFormatParser()
    {
        final Set<DiskReportFormat> allDefault = DiskReportFormat.parseFormats(null);
        assertTrue(allDefault.contains(DiskReportFormat.HTML));
        assertTrue(allDefault.contains(DiskReportFormat.MARKDOWN));
        assertTrue(allDefault.contains(DiskReportFormat.JSON));

        final Set<DiskReportFormat> allExplicit = DiskReportFormat.parseFormats("ALL");
        assertEquals(3, allExplicit.size());

        final Set<DiskReportFormat> htmlOnly = DiskReportFormat.parseFormats("html");
        assertEquals(Set.of(DiskReportFormat.HTML), htmlOnly);

        final Set<DiskReportFormat> mdAndJson = DiskReportFormat.parseFormats("md, json");
        assertEquals(Set.of(DiskReportFormat.MARKDOWN, DiskReportFormat.JSON), mdAndJson);
    }

    @Test
    @DisplayName("Verify preliminary disk report generation on successful test run with Light Mode UI")
    public void testSuccessfulRunReportGeneration() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.MARKDOWN, DiskReportFormat.JSON), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        listener.getReport().setTestClass("org.neodymium.ai.integration.AddToCartTest");
        listener.getReport().setTestMethod("testAddToCart");
        listener.getReport().setDatasetId("us");
        listener.getReport().setExecutionMode("LLM_RECORDING");

        // Step 1: Open Home Page
        final PlaybookStep step1 = new PlaybookStep("Open Home Page");
        step1.setSourceFile("add_to_cart.yaml");
        step1.setLineNumber(10);
        step1.setReasoning("Navigate to store root");

        bus.dispatch(new StepStartedEvent(step1, 0));

        final Action act1 = new Action("NAVIGATE", "https://example.org", Collections.emptyList(), "Go to site", "Initial page load");
        bus.dispatch(new ActionExecutedEvent(act1, true));

        final LlmRequest llmReq = new LlmRequest("System", "User", Collections.emptyList(), null, 0.0, 30);
        final LlmResponse llmResp = new LlmResponse("{\"actions\":[{\"type\":\"CLICK\"}]}", new TokenUsage(1200, 150, 1350, 400), "gemini-3.5-flash");
        bus.dispatch(new LlmResponseReceivedEvent(llmReq, llmResp, 320, "ACTION_EXTRACTION"));

        bus.dispatch(new StepFinishedEvent(step1, PlaybookStepStatus.SUCCESS));

        // Step 2: Search for Product
        final PlaybookStep step2 = new PlaybookStep("Search for Shoes");
        step2.setSourceFile("add_to_cart.yaml");
        step2.setLineNumber(15);
        bus.dispatch(new StepStartedEvent(step2, 1));

        final Action act2 = new Action("FILL", "#search-input", List.of("Shoes"), "Type search query", "Input keyword");
        bus.dispatch(new ActionExecutedEvent(act2, true));
        bus.dispatch(new StepFinishedEvent(step2, PlaybookStepStatus.HEALED));

        // Warnings
        bus.dispatch(new DiagnosticWarningEvent("Slow network response detected"));

        // Finish Session
        bus.dispatch(new SessionFinishedEvent(1850, true, List.of("Non-fatal step warning")));

        // Verification: Files created
        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");
        final Path mdPath = reportDir.resolve(listener.getLastBaseFileName() + ".md");
        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");

        assertTrue(Files.exists(htmlPath), "HTML report must exist");
        assertTrue(Files.exists(mdPath), "Markdown report must exist");
        assertTrue(Files.exists(jsonPath), "JSON report must exist");

        // HTML Content check
        final String htmlContent = Files.readString(htmlPath);
        assertTrue(htmlContent.contains("AddToCartTest"));
        assertTrue(htmlContent.contains("PASSED"));
        assertTrue(htmlContent.contains("Open Home Page"));
        assertTrue(htmlContent.contains("Search for Shoes"));
        assertTrue(htmlContent.contains("NAVIGATE"));
        assertTrue(htmlContent.contains("FILL"));
        assertTrue(htmlContent.contains("gemini-3.5-flash"));
        assertTrue(htmlContent.contains("Slow network response detected"));
        assertTrue(htmlContent.contains("--bg: #f8fafc;"), "HTML report must use Light Mode UI variables");
        assertTrue(htmlContent.contains("--card-bg: #ffffff;"));
        assertTrue(htmlContent.contains("AI LLM Responsibility"));
        assertTrue(htmlContent.contains("steps-split-layout"), "HTML report must include split pane layout");
        assertTrue(htmlContent.contains("steps-inspector-pane"), "HTML report must include inspector pane");
        assertTrue(htmlContent.contains("stepDataPayload"), "HTML report must embed step data payload");

        // Markdown Content check
        final String mdContent = Files.readString(mdPath);
        assertTrue(mdContent.contains("# ✅ Test Execution Report:"));
        assertTrue(mdContent.contains("**PASSED**"));
        assertTrue(mdContent.contains("Open Home Page"));
        assertTrue(mdContent.contains("Search for Shoes"));
        assertTrue(mdContent.contains("NAVIGATE"));
        assertTrue(mdContent.contains("LLM Responsibility Breakdown"));

        // JSON Content check
        final String jsonContent = Files.readString(jsonPath);
        final ObjectMapper mapper = new ObjectMapper();
        final JsonNode root = mapper.readTree(jsonContent);

        assertTrue(root.get("success").asBoolean());
        assertEquals("PASSED", root.get("status").asText());
        assertEquals("org.neodymium.ai.integration.AddToCartTest", root.get("testClass").asText());
        assertEquals("testAddToCart", root.get("testMethod").asText());
        assertEquals("us", root.get("datasetId").asText());
        assertEquals(2, root.get("steps").size());
        assertEquals(1, root.get("llmCalls").size());
        assertEquals(1, root.get("steps").get(0).get("llmCalls").size(), "Step 0 must have associated LLM call");
        assertEquals(1200, root.get("metrics").get("tokenUsageInput").asLong());
        assertEquals(150, root.get("metrics").get("tokenUsageOutput").asLong());
        assertEquals(400, root.get("metrics").get("tokenUsageCached").asLong());
        assertEquals(1, root.get("metrics").get("healedSteps").asInt());
    }

    @Test
    @DisplayName("Verify comprehensive LLM category token usages and step stats aggregation")
    public void testExecutionContextStatisticsIntegration() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-stats");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.MARKDOWN, DiskReportFormat.JSON), true);

        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(ctx);

        try
        {
            // Populate category usages
            ctx.getTransientData().put(ExecutionContext.KEY_STANDARD_CALL_COUNT, 18);
            ctx.getTransientData().put(ExecutionContext.KEY_STANDARD_TOKEN_USAGE, new TokenUsage(62374, 2208, 64582, 0));

            ctx.getTransientData().put(ExecutionContext.KEY_VERIFICATION_CALL_COUNT, 16);
            ctx.getTransientData().put(ExecutionContext.KEY_VERIFICATION_TOKEN_USAGE, new TokenUsage(10809, 181, 10990, 0));

            ctx.getTransientData().put(ExecutionContext.KEY_TOTAL_REPLAYS, 2);
            ctx.getTransientData().put(ExecutionContext.KEY_INTERNAL_CACHE_HITS, 5);

            // Populate step stats
            final StepStats stats1 = new StepStats("Locate product card and hover", 1000);
            stats1.setDurationMs(8412);
            stats1.addContextLevel("LEAN");
            stats1.addContextLevel("STANDARD");
            stats1.addVerificationCall(662, 10, 0);
            stats1.addStandardCall(9136, 247, 0);

            ctx.getTransientData().put("execution.stepStatsList", List.of(stats1));

            final ExecutionEventBus bus = new ExecutionEventBus();
            bus.registerListener(listener);

            listener.getReport().setTestClass("org.neodymium.ai.integration.VerlaCartTest");
            listener.getReport().setTestMethod("testCartLive");

            final PlaybookStep pbStep = new PlaybookStep("Locate product card and hover");
            bus.dispatch(new StepStartedEvent(pbStep, 0));
            bus.dispatch(new StepFinishedEvent(pbStep, PlaybookStepStatus.SUCCESS));
            bus.dispatch(new SessionFinishedEvent(8412, true));

            final Path mdPath = reportDir.resolve(listener.getLastBaseFileName() + ".md");
            final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");
            final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");

            assertTrue(Files.exists(mdPath));
            assertTrue(Files.exists(htmlPath));
            assertTrue(Files.exists(jsonPath));

            final String md = Files.readString(mdPath);
            assertTrue(md.contains("34")); // 18 + 16 total calls
            assertTrue(md.contains("75,572")); // 64582 + 10990 total tokens
            assertFalse(md.contains("PESAP"));
            assertTrue(md.contains("Action (Standard)"));
            assertTrue(md.contains("Verification"));
            assertTrue(md.contains("Context Escalations"));
            assertTrue(md.contains("LEAN → STANDARD"));

            final String html = Files.readString(htmlPath);
            assertTrue(html.contains("75,572"));
            assertFalse(html.contains("PESAP (Pre-Execution Semantic Anchor)"));
            assertFalse(html.contains("PESAP"));
            assertTrue(html.contains("LEAN → STANDARD"));
            assertTrue(html.contains("⚡ 1 esc"));

            final String json = Files.readString(jsonPath);
            final JsonNode root = new ObjectMapper().readTree(json);
            assertEquals(34, root.get("metrics").get("totalLlmCalls").asInt());
            assertEquals(75572, root.get("metrics").get("totalTokens").asLong());
            assertFalse(root.get("metrics").has("pesap"));
            assertEquals(16, root.get("metrics").get("verification").get("calls").asInt());
            assertEquals(18, root.get("metrics").get("action").get("calls").asInt());
            assertEquals(1, root.get("steps").get(0).get("escalations").asInt());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    @DisplayName("Verify failure diagnostics, visual RCA, and base64 screenshots in report")
    public void testFailedRunReportGenerationWithScreenshots() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-fail");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.MARKDOWN, DiskReportFormat.JSON), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        listener.getReport().setTestClass("org.neodymium.ai.integration.CheckoutTest");
        listener.getReport().setTestMethod("testFailure");
        listener.getReport().setDatasetId("default");

        // Step 1: Click Pay Button (Fails)
        final PlaybookStep step1 = new PlaybookStep("Click Complete Order");
        step1.setSourceFile("checkout.yaml");
        step1.setLineNumber(42);
        bus.dispatch(new StepStartedEvent(step1, 0));

        final Action act = new Action("CLICK", "#btn-pay", Collections.emptyList(), "Submit payment", "Complete purchase");
        bus.dispatch(new ActionExecutedEvent(act, false));

        // Screenshot capture
        final String fakeBase64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==";
        final SutAttachment attachment = new SutAttachment("image/png", null, fakeBase64);
        final MockSutState state = new MockSutState("<html><body>Payment Error</body></html>", List.of(attachment), "hash123");
        bus.dispatch(new StateCapturedEvent(state));

        // Diagnostic Error
        final IllegalStateException ex = new IllegalStateException("Payment gateway timed out");
        bus.dispatch(new DiagnosticErrorEvent("Payment execution failed: gateway timeout", ex));

        bus.dispatch(new StepFinishedEvent(step1, PlaybookStepStatus.FAILED));

        listener.getReport().setVisualRcaExplanation("Payment button disabled due to missing CVV input");

        // Finish Session with failure
        bus.dispatch(new SessionFinishedEvent(3400, false));

        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");
        final Path mdPath = reportDir.resolve(listener.getLastBaseFileName() + ".md");
        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");

        assertTrue(Files.exists(htmlPath));
        assertTrue(Files.exists(mdPath));
        assertTrue(Files.exists(jsonPath));

        final String html = Files.readString(htmlPath);
        assertTrue(html.contains("FAILED"));
        assertTrue(html.contains("Payment execution failed"));
        assertTrue(html.contains("Payment button disabled due to missing CVV input"));
        assertTrue(html.contains("data:image/png;base64," + fakeBase64));
        assertTrue(html.contains("id=\"reportLightbox\""), "HTML report must include screenshot Lightbox modal");
        assertTrue(html.contains("openLightbox("), "HTML report must attach openLightbox click handler to screenshots");
        assertTrue(html.contains("id=\"lightboxDownloadBtn\""), "Lightbox must contain download button");

        final String md = Files.readString(mdPath);
        assertTrue(md.contains("❌"));
        assertTrue(md.contains("**FAILED**"));
        assertTrue(md.contains("Payment execution failed"));
        assertTrue(md.contains("Visual Root Cause Analysis (RCA)"));

        final String json = Files.readString(jsonPath);
        final ObjectMapper mapper = new ObjectMapper();
        final JsonNode root = mapper.readTree(json);

        assertFalse(root.get("success").asBoolean());
        assertEquals("FAILED", root.get("status").asText());
        assertEquals(1, root.get("screenshots").size());
        assertEquals(fakeBase64, root.get("screenshots").get(0).get("base64Data").asText());
    }

    @Test
    @DisplayName("Verify output format filtering")
    public void testReportFormatFiltering() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-json-only");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.JSON), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        listener.getReport().setTestClass("TestClass");
        listener.getReport().setTestMethod("testOnlyJson");

        bus.dispatch(new SessionFinishedEvent(100, true));

        assertTrue(Files.exists(reportDir.resolve(listener.getLastBaseFileName() + ".json")));
        assertFalse(Files.exists(reportDir.resolve(listener.getLastBaseFileName() + ".html")));
        assertFalse(Files.exists(reportDir.resolve(listener.getLastBaseFileName() + ".md")));
    }

    @Test
    @DisplayName("Verify that a step left in RUNNING state is auto-resolved to FAILED when session terminates with failure")
    public void testUnfinishedStepAutoResolutionOnFailure() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-unresolved");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.JSON, DiskReportFormat.MARKDOWN, DiskReportFormat.HTML), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        listener.getReport().setTestClass("org.neodymium.ai.integration.verla.AddToCartTest");
        listener.getReport().setTestMethod("testCartLivePerfect");

        // Step 1: Finished successfully
        final PlaybookStep step1 = new PlaybookStep("Open Home Page");
        bus.dispatch(new StepStartedEvent(step1, 0));
        bus.dispatch(new StepFinishedEvent(step1, PlaybookStepStatus.SUCCESS));

        // Step 2: Started, had an action, but crashed without dispatching StepFinishedEvent
        final PlaybookStep step2 = new PlaybookStep("Assert that cart table contains Free Bonus Gift");
        bus.dispatch(new StepStartedEvent(step2, 1));
        final Action act = new Action("ASSERT", ".cart-table-wrapper", List.of("Free Bonus Gift"), "Assert line item", "Bonus gift check");
        bus.dispatch(new ActionExecutedEvent(act, false));
        bus.dispatch(new DiagnosticErrorEvent("AssertionError: Element '.cart-table-wrapper' not found", new AssertionError("Element not found")));

        // Session finishes with failure (StepFinishedEvent was never dispatched for step2)
        bus.dispatch(new SessionFinishedEvent(5000, false));

        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");
        final Path mdPath = reportDir.resolve(listener.getLastBaseFileName() + ".md");
        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");

        assertTrue(Files.exists(jsonPath));
        assertTrue(Files.exists(mdPath));
        assertTrue(Files.exists(htmlPath));

        final JsonNode root = new ObjectMapper().readTree(Files.readString(jsonPath));
        assertEquals("FAILED", root.get("steps").get(1).get("status").asText(), "Step 2 must be auto-resolved to FAILED instead of RUNNING");
        assertTrue(root.get("steps").get(1).get("durationMs").asLong() > 0, "Step 2 must have a non-zero duration");
        assertEquals("AssertionError: Element '.cart-table-wrapper' not found", root.get("steps").get(1).get("failureReason").asText());

        final String md = Files.readString(mdPath);
        assertTrue(md.contains("Step 2: ❌ Assert that cart table contains Free Bonus Gift"));
        assertTrue(md.contains("- **Status:** `FAILED`"));

        final String html = Files.readString(htmlPath);
        assertTrue(html.contains("pill-fail"));
        assertTrue(html.contains("FAILED"));
    }

    @Test
    @DisplayName("Verify planning LLM call capture and sub-step hierarchy rendering")
    public void testPlanningAndSubStepsHierarchy() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-substeps");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON, DiskReportFormat.MARKDOWN), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        listener.getReport().setTestClass("org.neodymium.ai.integration.verla.AddToCartTest");
        listener.getReport().setTestMethod("testCompoundSplit");

        // Compound Parent Step
        final PlaybookStep parentStep = new PlaybookStep("Locate promo input, clear content, and type FREEGIFT");
        bus.dispatch(new StepStartedEvent(parentStep, 0));

        // Planning call on parent step
        final LlmRequest planReq = new LlmRequest("Planning System", "Analyze step: Locate promo input...", Collections.emptyList(), null, 0.0, 30);
        final LlmResponse planResp = new LlmResponse("{\"splitSteps\":[\"Locate promo input and clear content\",\"Type FREEGIFT into promo input\"]}", new TokenUsage(650, 45, 695, 100), "gemini-3.5-flash");
        bus.dispatch(new LlmResponseReceivedEvent(planReq, planResp, 180, "Planning"));

        // Sub-step 1
        final PlaybookStep subStep1 = new PlaybookStep("Locate promo input and clear content");
        subStep1.setParent(parentStep);
        parentStep.getSubSteps().add(subStep1);
        bus.dispatch(new StepStartedEvent(subStep1, 0));
        final Action act1 = new Action("CLEAR", "#couponCode", Collections.emptyList(), "Clear coupon", "Input reset");
        bus.dispatch(new ActionExecutedEvent(act1, true));
        final String fakeBase64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==";
        final SutAttachment attachment = new SutAttachment("image/png", null, fakeBase64);
        final MockSutState state = new MockSutState("<html><body>Coupon</body></html>", List.of(attachment), "hash123");
        bus.dispatch(new StateCapturedEvent(state));
        bus.dispatch(new StepFinishedEvent(subStep1, PlaybookStepStatus.SUCCESS));

        // Sub-step 2
        final PlaybookStep subStep2 = new PlaybookStep("Type FREEGIFT into promo input");
        subStep2.setParent(parentStep);
        parentStep.getSubSteps().add(subStep2);
        bus.dispatch(new StepStartedEvent(subStep2, 0));
        final Action act2 = new Action("TYPE", "#couponCode", List.of("FREEGIFT"), "Type coupon code", "Apply promo");
        bus.dispatch(new ActionExecutedEvent(act2, true));
        final LlmRequest subLlmReq = new LlmRequest("Action Execution", "Perform type...", Collections.emptyList(), null, 0.0, 30);
        final LlmResponse subLlmResp = new LlmResponse("{\"action\":\"TYPE\"}", new TokenUsage(100, 20, 120, 50), "gemini-3.5-flash");
        bus.dispatch(new LlmResponseReceivedEvent(subLlmReq, subLlmResp, 90, "Standard"));
        bus.dispatch(new StepFinishedEvent(subStep2, PlaybookStepStatus.SUCCESS));

        // Parent step finished (all sub-steps passed)
        bus.dispatch(new SessionFinishedEvent(3000, true));

        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");
        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");

        assertTrue(Files.exists(htmlPath));
        assertTrue(Files.exists(jsonPath));

        final String html = Files.readString(htmlPath);
        assertTrue(html.contains("sub-steps-container"), "HTML report must contain sub-steps container");
        assertTrue(html.contains("#1.1"), "HTML report must show sub-step 1.1");
        assertTrue(html.contains("#1.2"), "HTML report must show sub-step 1.2");
        assertTrue(html.contains("sub-step-footer"), "HTML report must render sub-step-footer for sub-steps with actions/screenshots/LLM calls");
        assertTrue(html.contains("1 action(s)"), "HTML report must display action count tags for sub-steps");
        assertTrue(html.contains("1 screenshot(s)"), "HTML report must display screenshot count tags for sub-steps");
        assertTrue(html.contains("1 LLM call(s)"), "HTML report must display LLM call count tags for sub-steps");
        assertTrue(html.contains("preview-thumb"), "HTML report must render screenshot preview thumbnails for sub-steps");
        assertTrue(html.contains("btn-toggle-inspector"), "HTML report must contain toggle inspector button");

        final JsonNode root = new ObjectMapper().readTree(Files.readString(jsonPath));
        assertEquals(1, root.get("steps").size(), "Root steps must contain 1 parent step");
        final JsonNode parentNode = root.get("steps").get(0);
        assertEquals(2, parentNode.get("subSteps").size(), "Parent step must contain exactly 2 deduplicated sub-steps");
        assertEquals(1, parentNode.get("llmCalls").size(), "Parent step must have 1 LLM call attached");
        assertEquals("Planning", parentNode.get("llmCalls").get(0).get("capability").asText());
    }

    @Test
    @DisplayName("Verify sub-steps attach strictly to their respective parent step and never to Step #1")
    public void testSubStepsAttachedToCorrectLaterStep() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-multistep-parent");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON, DiskReportFormat.MARKDOWN), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        listener.getReport().setTestClass("VerlaGuestCheckout_Us_German");
        listener.getReport().setTestMethod("testCheckoutLivePerfect");

        // Step 1: Open URL
        final PlaybookStep step1 = new PlaybookStep("Öffne https://localhost:8543/verla-perfect/index.html");
        bus.dispatch(new StepStartedEvent(step1, 0));
        bus.dispatch(new ActionExecutedEvent(new Action("NAVIGATE", "https://localhost:8543", Collections.emptyList(), "Navigate", "Open site"), true));
        bus.dispatch(new StepFinishedEvent(step1, PlaybookStepStatus.SUCCESS));

        // Step 2: Go to checkout
        final PlaybookStep step2 = new PlaybookStep("Klicke auf 'Kasse'");
        bus.dispatch(new StepStartedEvent(step2, 1));
        bus.dispatch(new ActionExecutedEvent(new Action("CLICK", "#checkout-btn", Collections.emptyList(), "Checkout", "Proceed"), true));
        bus.dispatch(new StepFinishedEvent(step2, PlaybookStepStatus.SUCCESS));

        // Step 3: Compound step (Payment details)
        final PlaybookStep step3 = new PlaybookStep("Kartennummer ist '4111 1111 1111 1111', Ablaufdatum '12/29' und CVV ist '111'.");
        bus.dispatch(new StepStartedEvent(step3, 2));

        // Sub-step 3.1
        final PlaybookStep sub31 = new PlaybookStep("Kartennummer ist '4111 1111 1111 1111'");
        sub31.setParent(step3);
        bus.dispatch(new StepStartedEvent(sub31, 0)); // Note: stepStarted with index 0 to simulate unindexed sub-step
        bus.dispatch(new ActionExecutedEvent(new Action("TYPE", "#cardNumber", List.of("4111111111111111"), "Type card", "Card"), true));
        bus.dispatch(new StepFinishedEvent(sub31, PlaybookStepStatus.SUCCESS));

        // Sub-step 3.2
        final PlaybookStep sub32 = new PlaybookStep("Ablaufdatum '12/29' und CVV ist '111'");
        sub32.setParent(step3);
        bus.dispatch(new StepStartedEvent(sub32, 0));
        bus.dispatch(new ActionExecutedEvent(new Action("TYPE", "#cardExpiry", List.of("12/29"), "Type expiry", "Expiry"), true));
        bus.dispatch(new StepFinishedEvent(sub32, PlaybookStepStatus.SUCCESS));

        bus.dispatch(new StepFinishedEvent(step3, PlaybookStepStatus.SUCCESS));
        bus.dispatch(new SessionFinishedEvent(10000, true));

        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");
        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");

        assertTrue(Files.exists(jsonPath));
        assertTrue(Files.exists(htmlPath));

        final JsonNode root = new ObjectMapper().readTree(Files.readString(jsonPath));
        assertEquals(3, root.get("steps").size(), "Report must contain exactly 3 top-level steps");

        // Verify Step 1 has NO sub-steps
        assertEquals(0, root.get("steps").get(0).get("subSteps").size(), "Step 1 (Open URL) must NOT have any sub-steps attached");

        // Verify Step 2 has NO sub-steps
        assertEquals(0, root.get("steps").get(1).get("subSteps").size(), "Step 2 (Checkout) must NOT have any sub-steps attached");

        // Verify Step 3 HAS the 2 sub-steps
        final JsonNode step3Node = root.get("steps").get(2);
        assertEquals(2, step3Node.get("subSteps").size(), "Step 3 (Payment) must contain the 2 sub-steps");
        assertEquals("Kartennummer ist '4111 1111 1111 1111'", step3Node.get("subSteps").get(0).get("instruction").asText());
        assertEquals("Ablaufdatum '12/29' und CVV ist '111'", step3Node.get("subSteps").get(1).get("instruction").asText());

        final String html = Files.readString(htmlPath);
        assertTrue(html.contains("#3.1"));
        assertTrue(html.contains("#3.2"));
        assertFalse(html.contains("#1.1"), "HTML must NOT contain #1.1 sub-step under Step #1");
    }

    @Test
    @DisplayName("Verify recursive JIT step splitting correctly flattens leaf sub-steps into the root step without creating stray root steps")
    public void testRecursiveCompoundStepSplittingHierarchy() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-recursive-split");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON, DiskReportFormat.MARKDOWN), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        listener.getReport().setTestClass("VerlaGuestCheckout_Us_German");
        listener.getReport().setTestMethod("testCheckoutLivePerfect");

        // Root Step 1: Open URL
        final PlaybookStep root1 = new PlaybookStep("Öffne https://localhost:8543/verla-perfect/index.html");
        bus.dispatch(new StepStartedEvent(root1, 0));
        bus.dispatch(new ActionExecutedEvent(new Action("NAVIGATE", "https://localhost:8543", Collections.emptyList(), "Navigate", "Open site"), true));
        bus.dispatch(new StepFinishedEvent(root1, PlaybookStepStatus.SUCCESS));

        // Root Step 2 (Step 21): Compound Name & Email
        final PlaybookStep root2 = new PlaybookStep("Gib 'Mario' als Vorname, 'Meier' als Nachname und die E-Mail-Adresse 'foo@varmail.net' ein.");
        bus.dispatch(new StepStartedEvent(root2, 1));

        // Level 1: Sub-step A (Compound Name)
        final PlaybookStep subA = new PlaybookStep("Gib 'Mario' als Vorname, 'Meier' als Nachname ein");
        subA.setParent(root2);
        bus.dispatch(new StepStartedEvent(subA, 0));

        // Level 2: Sub-step A1 (First Name)
        final PlaybookStep subA1 = new PlaybookStep("Gib 'Mario' als Vorname ein");
        subA1.setParent(subA);
        bus.dispatch(new StepStartedEvent(subA1, 0));
        bus.dispatch(new ActionExecutedEvent(new Action("TYPE", "#firstName", List.of("Mario"), "Type first name", "Name"), true));
        bus.dispatch(new StepFinishedEvent(subA1, PlaybookStepStatus.SUCCESS));

        // Level 2: Sub-step A2 (Last Name)
        final PlaybookStep subA2 = new PlaybookStep("Gib 'Meier' als Nachname ein");
        subA2.setParent(subA);
        bus.dispatch(new StepStartedEvent(subA2, 0));
        bus.dispatch(new ActionExecutedEvent(new Action("TYPE", "#lastName", List.of("Meier"), "Type last name", "Last name"), true));
        bus.dispatch(new StepFinishedEvent(subA2, PlaybookStepStatus.SUCCESS));

        // Level 1: Sub-step B (Email)
        final PlaybookStep subB = new PlaybookStep("Gib die E-Mail-Adresse 'foo@varmail.net' ein");
        subB.setParent(root2);
        bus.dispatch(new StepStartedEvent(subB, 0));
        bus.dispatch(new ActionExecutedEvent(new Action("TYPE", "#email", List.of("foo@varmail.net"), "Type email", "Email"), true));
        bus.dispatch(new StepFinishedEvent(subB, PlaybookStepStatus.SUCCESS));

        bus.dispatch(new StepFinishedEvent(root2, PlaybookStepStatus.SUCCESS));

        // Root Step 3 (Step 22): Address details
        final PlaybookStep root3 = new PlaybookStep("Gib '123 Main St' als Straße, 'Manchester' als Stadt und '12345' als Postleitzahl ein.");
        bus.dispatch(new StepStartedEvent(root3, 2));

        final PlaybookStep subC1 = new PlaybookStep("Gib '123 Main St' als Straße ein");
        subC1.setParent(root3);
        bus.dispatch(new StepStartedEvent(subC1, 0));
        bus.dispatch(new ActionExecutedEvent(new Action("TYPE", "#street", List.of("123 Main St"), "Type street", "Street"), true));
        bus.dispatch(new StepFinishedEvent(subC1, PlaybookStepStatus.SUCCESS));

        final PlaybookStep subC2 = new PlaybookStep("Gib 'Manchester' als Stadt ein");
        subC2.setParent(root3);
        bus.dispatch(new StepStartedEvent(subC2, 0));
        bus.dispatch(new ActionExecutedEvent(new Action("TYPE", "#city", List.of("Manchester"), "Type city", "City"), true));
        bus.dispatch(new StepFinishedEvent(subC2, PlaybookStepStatus.SUCCESS));

        final PlaybookStep subC3 = new PlaybookStep("Gib '12345' als Postleitzahl ein");
        subC3.setParent(root3);
        bus.dispatch(new StepStartedEvent(subC3, 0));
        bus.dispatch(new ActionExecutedEvent(new Action("TYPE", "#postcode", List.of("12345"), "Type zip", "Zip"), true));
        bus.dispatch(new StepFinishedEvent(subC3, PlaybookStepStatus.SUCCESS));

        bus.dispatch(new StepFinishedEvent(root3, PlaybookStepStatus.SUCCESS));
        bus.dispatch(new SessionFinishedEvent(12000, true));

        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");
        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");

        assertTrue(Files.exists(jsonPath));
        assertTrue(Files.exists(htmlPath));

        final JsonNode root = new ObjectMapper().readTree(Files.readString(jsonPath));
        assertEquals(3, root.get("steps").size(), "Must contain exactly 3 top-level steps, not 5 or 6");

        // Verify Step 1
        assertEquals("SUCCESS", root.get("steps").get(0).get("status").asText());
        assertEquals(0, root.get("steps").get(0).get("subSteps").size());

        // Verify Step 2 (contains exactly the 3 executable leaf sub-steps)
        final JsonNode step2Node = root.get("steps").get(1);
        assertEquals("SUCCESS", step2Node.get("status").asText(), "Step 2 must have status SUCCESS and not RUNNING");
        assertEquals(3, step2Node.get("subSteps").size(), "Step 2 must have exactly 3 leaf sub-steps");
        assertEquals("Gib 'Mario' als Vorname ein", step2Node.get("subSteps").get(0).get("instruction").asText());
        assertEquals("Gib 'Meier' als Nachname ein", step2Node.get("subSteps").get(1).get("instruction").asText());
        assertEquals("Gib die E-Mail-Adresse 'foo@varmail.net' ein", step2Node.get("subSteps").get(2).get("instruction").asText());

        // Verify Step 3 (contains the 3 address sub-steps)
        final JsonNode step3Node = root.get("steps").get(2);
        assertEquals("SUCCESS", step3Node.get("status").asText(), "Step 3 must have status SUCCESS");
        assertEquals(3, step3Node.get("subSteps").size(), "Step 3 must have exactly 3 sub-steps");
        assertEquals("Gib '123 Main St' als Straße ein", step3Node.get("subSteps").get(0).get("instruction").asText());
        assertEquals("Gib 'Manchester' als Stadt ein", step3Node.get("subSteps").get(1).get("instruction").asText());
        assertEquals("Gib '12345' als Postleitzahl ein", step3Node.get("subSteps").get(2).get("instruction").asText());

        final String html = Files.readString(htmlPath);
        assertTrue(html.contains("#2.1"));
        assertTrue(html.contains("#2.2"));
        assertTrue(html.contains("#2.3"));
        assertTrue(html.contains("#3.1"));
        assertTrue(html.contains("#3.2"));
        assertTrue(html.contains("#3.3"));
    }

    @Test
    @DisplayName("Verify variable resolution in step instructions from SessionData")
    public void testVariableResolutionInStepInstructions() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-vars");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON, DiskReportFormat.MARKDOWN), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final Map<String, SessionData.DataEntry> staticData = new HashMap<>();
        staticData.put("verla.url", new SessionData.DataEntry("https://localhost:8543", false));
        staticData.put("testId", new SessionData.DataEntry("perfect", false));
        final SessionData sessionData = new SessionData(staticData);

        final ExecutionContext ctx = new ExecutionContext(sessionData);
        ExecutionContext.setActiveContext(ctx);

        try
        {
            listener.getReport().setTestClass("AddToCartTest");
            listener.getReport().setTestMethod("testVarResolution");

            final PlaybookStep step = new PlaybookStep("Open ${verla.url}/verla-${testId}/index.html");
            bus.dispatch(new StepStartedEvent(step, 0));
            bus.dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SUCCESS));
            bus.dispatch(new SessionFinishedEvent(100, true));

            final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");
            final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");

            assertTrue(Files.exists(jsonPath));
            assertTrue(Files.exists(htmlPath));

            final JsonNode root = new ObjectMapper().readTree(Files.readString(jsonPath));
            assertEquals("Open https://localhost:8543/verla-perfect/index.html", root.get("steps").get(0).get("instruction").asText());
            assertEquals("Open ${verla.url}/verla-${testId}/index.html", root.get("steps").get(0).get("rawInstruction").asText());

            final String html = Files.readString(htmlPath);
            assertTrue(html.contains("Open https://localhost:8543/verla-perfect/index.html"));
            assertTrue(html.contains("split-resizer"));
            assertTrue(html.contains("btn-preset"));
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    @DisplayName("Verify expected bug tag display and suppression of test failure banner on passed test")
    public void testExpectedBugHandling() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-bug");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON, DiskReportFormat.MARKDOWN), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        listener.getReport().setTestClass("AddToCartTest");
        listener.getReport().setTestMethod("testExpectedBug");

        final PlaybookStep bugStep = new PlaybookStep("Assert that the cart items table contains Free Bonus Gift (bug: Cart gift omission).");
        bus.dispatch(new StepStartedEvent(bugStep, 0));
        bus.dispatch(new DiagnosticErrorEvent("Element '.cart-table' not found", new AssertionError("Defect detected")));
        bus.dispatch(new StepFinishedEvent(bugStep, PlaybookStepStatus.SUCCESS));

        // Test passes overall because bug was expected
        bus.dispatch(new SessionFinishedEvent(1200, true));

        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");
        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");
        final Path mdPath = reportDir.resolve(listener.getLastBaseFileName() + ".md");

        assertTrue(Files.exists(jsonPath));
        assertTrue(Files.exists(htmlPath));
        assertTrue(Files.exists(mdPath));

        final JsonNode root = new ObjectMapper().readTree(Files.readString(jsonPath));
        assertTrue(root.get("steps").get(0).get("bug").asBoolean());
        assertEquals("Cart gift omission", root.get("steps").get(0).get("bugDetails").asText());

        final String html = Files.readString(htmlPath);
        assertTrue(html.contains("BUG EXPECTED") || html.contains("Cart gift omission"));
        assertFalse(html.contains("🚨 Execution Failure Details"), "Passed bug test must NOT show test-level failure banner");

        final String md = Files.readString(mdPath);
        assertTrue(md.contains("Expected Bug"));
        assertFalse(md.contains("## 🚨 Failure Diagnostics"));
    }

    @Test
    @DisplayName("Verify expected bug on sub-step propagates to compound parent in report and badges")
    public void testExpectedBugOnSubStepPropagatesToParentReportEntry() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-substep-bug");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON, DiskReportFormat.MARKDOWN), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        listener.getReport().setTestClass("AddToCartTest");
        listener.getReport().setTestMethod("testCompoundBug");

        final PlaybookStep parentStep = new PlaybookStep("Locate promo field:");
        final PlaybookStep subAction = new PlaybookStep("type 'FREEGIFT' into it");
        final PlaybookStep subBug = new PlaybookStep("Assert cart has Free Gift (bug: Gift missing).");

        parentStep.getSubSteps().add(subAction);
        parentStep.getSubSteps().add(subBug);
        subAction.setParent(parentStep);
        subBug.setParent(parentStep);

        bus.dispatch(new StepStartedEvent(parentStep, 0));
        bus.dispatch(new DiagnosticErrorEvent("Free Gift not found", new AssertionError("Item absent")));
        bus.dispatch(new StepFinishedEvent(parentStep, PlaybookStepStatus.FAILED));

        // Test passes overall because bug was expected on sub-step
        bus.dispatch(new SessionFinishedEvent(1500, true));

        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");
        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");

        assertTrue(Files.exists(jsonPath));
        assertTrue(Files.exists(htmlPath));

        final JsonNode root = new ObjectMapper().readTree(Files.readString(jsonPath));
        final JsonNode parentNode = root.get("steps").get(0);
        assertTrue(parentNode.get("bug").asBoolean(), "Parent step must have bug=true in JSON");
        assertEquals("Gift missing", parentNode.get("bugDetails").asText(), "Parent step must inherit bugDetails");

        final JsonNode subStepsNode = parentNode.get("subSteps");
        assertNotNull(subStepsNode, "subSteps array must be present in JSON report");
        assertEquals(2, subStepsNode.size(), "Compound step must contain both sub-steps");
        assertEquals("type 'FREEGIFT' into it", subStepsNode.get(0).get("instruction").asText());
        assertEquals("SUCCESS", subStepsNode.get(0).get("status").asText());
        assertEquals("Assert cart has Free Gift .", subStepsNode.get(1).get("instruction").asText());
        assertEquals("FAILED", subStepsNode.get(1).get("status").asText());
        assertTrue(subStepsNode.get(1).get("bug").asBoolean());

        final String html = Files.readString(htmlPath);
        assertTrue(html.contains("bug-badge") || html.contains("BUG EXPECTED"), "HTML report must display bug badge on compound step");
        assertTrue(html.contains("Gift missing"), "HTML report must include bug details tooltip");
        assertTrue(html.contains("sub-steps-container"), "HTML report must render sub-steps container");
        assertTrue(html.contains("sub-step-card"), "HTML report must render sub-step cards");
        assertTrue(html.contains("type 'FREEGIFT' into it"), "Sub-step action must be visible in HTML");
        assertTrue(html.contains("Assert cart has Free Gift"), "Sub-step assertion must be visible in HTML");
        assertTrue(html.contains("Sub-Steps:"), "Header must show Sub-Steps:");
    }

    @Test
    @DisplayName("Verify successful compound step renders all nested sub-steps in report and inspector")
    public void testCompoundStepWithSubStepsRenderedInReport() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-compound-success");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        listener.getReport().setTestClass("AddToCartTest");
        listener.getReport().setTestMethod("testAddToCartNormal");

        final PlaybookStep parentStep = new PlaybookStep("Locate the first product card");
        parentStep.setSourceFile("AddToCartTest.yaml");
        parentStep.setLineNumber(9);

        final PlaybookStep sub1 = new PlaybookStep("Hover over it");
        sub1.setSourceFile("AddToCartTest.yaml");
        sub1.setLineNumber(10);

        final PlaybookStep sub2 = new PlaybookStep("Click its 'Add to Cart' button");
        sub2.setSourceFile("AddToCartTest.yaml");
        sub2.setLineNumber(11);

        final PlaybookStep sub3 = new PlaybookStep("When this string '${testId}' is not equal 'bad', click the size 'S'");
        sub3.setSourceFile("AddToCartTest.yaml");
        sub3.setLineNumber(13);

        parentStep.getSubSteps().add(sub1);
        parentStep.getSubSteps().add(sub2);
        parentStep.getSubSteps().add(sub3);
        sub1.setParent(parentStep);
        sub2.setParent(parentStep);
        sub3.setParent(parentStep);

        bus.dispatch(new StepStartedEvent(parentStep, 2));
        bus.dispatch(new StepFinishedEvent(parentStep, PlaybookStepStatus.SUCCESS));
        bus.dispatch(new SessionFinishedEvent(2500, true));

        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");
        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");

        assertTrue(Files.exists(jsonPath));
        assertTrue(Files.exists(htmlPath));

        final JsonNode root = new ObjectMapper().readTree(Files.readString(jsonPath));
        final JsonNode parentNode = root.get("steps").get(0);
        assertEquals("SUCCESS", parentNode.get("status").asText());

        final JsonNode subStepsNode = parentNode.get("subSteps");
        assertNotNull(subStepsNode);
        assertEquals(3, subStepsNode.size());
        assertEquals("Hover over it", subStepsNode.get(0).get("instruction").asText());
        assertEquals("SUCCESS", subStepsNode.get(0).get("status").asText());
        assertEquals(10, subStepsNode.get(0).get("lineNumber").asInt());
        assertEquals("Click its 'Add to Cart' button", subStepsNode.get(1).get("instruction").asText());
        assertEquals("SUCCESS", subStepsNode.get(1).get("status").asText());
        assertEquals(11, subStepsNode.get(1).get("lineNumber").asInt());
        assertEquals("When this string '${testId}' is not equal 'bad', click the size 'S'", subStepsNode.get(2).get("instruction").asText());
        assertEquals("SUCCESS", subStepsNode.get(2).get("status").asText());
        assertEquals(13, subStepsNode.get(2).get("lineNumber").asInt());

        final String html = Files.readString(htmlPath);
        assertTrue(html.contains("sub-steps-container"));
        assertTrue(html.contains("sub-step-card"));
        assertTrue(html.contains("Hover over it"));
        assertTrue(html.contains("Click its &#39;Add to Cart&#39; button") || html.contains("Click its 'Add to Cart' button"));
        assertTrue(html.contains("Sub-Steps:"));
        assertTrue(html.contains("3 sub-step(s)"));
    }

    @Test
    @DisplayName("Verify no disk reports are written when disabled")
    public void testDisabledReporting() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-disabled");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON), false);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        listener.getReport().setTestClass("DisabledClass");
        listener.getReport().setTestMethod("testDisabled");

        bus.dispatch(new SessionFinishedEvent(100, true));

        final File[] files = reportDir.toFile().listFiles();
        assertTrue(files == null || files.length == 0);
    }

    @Test
    @DisplayName("Verify visual step screenshots are properly captured, tagged, and rendered across all reports")
    public void testVisualStepScreenshotCaptureAndAssociation() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-visual");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON, DiskReportFormat.MARKDOWN), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        listener.getReport().setTestClass("OrderSummaryTest");
        listener.getReport().setTestMethod("testVisualVerification");

        final PlaybookStep visualStep = new PlaybookStep("Assert that the order confirmation summary is displayed (visual)");
        assertTrue(visualStep.isVisualStep());

        bus.dispatch(new StepStartedEvent(visualStep, 0));

        final String dummyBase64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==";
        final MockSutState state = new MockSutState(
            "<html><body>Order Confirmed</body></html>",
            List.of(new SutAttachment("image/png", null, dummyBase64)),
            "hash123"
        );
        bus.dispatch(new StateCapturedEvent(state));
        bus.dispatch(new StepFinishedEvent(visualStep, PlaybookStepStatus.SUCCESS));
        bus.dispatch(new SessionFinishedEvent(2500, true));

        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");
        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");
        final Path mdPath = reportDir.resolve(listener.getLastBaseFileName() + ".md");

        assertTrue(Files.exists(jsonPath));
        assertTrue(Files.exists(htmlPath));
        assertTrue(Files.exists(mdPath));

        final JsonNode root = new ObjectMapper().readTree(Files.readString(jsonPath));
        assertTrue(root.get("steps").get(0).get("visual").asBoolean(), "Step must be marked as visual");
        assertEquals(1, root.get("steps").get(0).get("screenshots").size(), "Step must have 1 attached screenshot");
        assertEquals(1, root.get("screenshots").size(), "Global report must contain 1 screenshot");

        final String html = Files.readString(htmlPath);
        assertTrue(html.contains("📸 VISUAL"), "HTML report must include VISUAL badge");
        assertTrue(html.contains("📸 1 screenshot(s)") || html.contains("screenshot-img"), "HTML report must render screenshot elements");
        assertTrue(html.contains(dummyBase64), "HTML report must contain base64 image data");

        final String md = Files.readString(mdPath);
        assertTrue(md.contains("📸 Captured Visual Screenshots"), "Markdown report must have Screenshots section");
        assertTrue(md.contains("📸 true"), "Markdown report must mark step as visual");
    }

    @Test
    @DisplayName("Verify marker step screenshots are properly captured, tagged, and rendered across all reports")
    public void testMarkerStepScreenshotCaptureAndReporting() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-marker");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON, DiskReportFormat.MARKDOWN), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        listener.getReport().setTestClass("VisualMarkersTest");
        listener.getReport().setTestMethod("testVisualMarkersReporting");

        final PlaybookStep markerStep = new PlaybookStep("Click the quick view button with the eye icon (marker)");
        assertTrue(markerStep.isMarker());
        assertEquals("Click the quick view button with the eye icon", markerStep.getInstruction());
        assertEquals("Click the quick view button with the eye icon (marker)", markerStep.getRawInstruction());

        bus.dispatch(new StepStartedEvent(markerStep, 0));

        final String dummyBase64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==";
        final MockSutState markedState = new MockSutState(
            "Visual Markers (proactive hint on " + markerStep.getInstruction() + ")",
            List.of(new SutAttachment("image/png", null, dummyBase64)),
            "hashMarker123"
        );
        bus.dispatch(new StateCapturedEvent(markedState));
        bus.dispatch(new StepFinishedEvent(markerStep, PlaybookStepStatus.SUCCESS));
        bus.dispatch(new SessionFinishedEvent(2500, true));

        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");
        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");
        final Path mdPath = reportDir.resolve(listener.getLastBaseFileName() + ".md");

        assertTrue(Files.exists(jsonPath));
        assertTrue(Files.exists(htmlPath));
        assertTrue(Files.exists(mdPath));

        final JsonNode root = new ObjectMapper().readTree(Files.readString(jsonPath));
        final JsonNode stepNode = root.get("steps").get(0);
        assertTrue(stepNode.get("marker").asBoolean(), "Step must be marked as marker");
        assertEquals("Click the quick view button with the eye icon (marker)", stepNode.get("rawInstruction").asText());
        assertEquals("Click the quick view button with the eye icon", stepNode.get("instruction").asText());
        assertEquals(1, stepNode.get("screenshots").size(), "Step must have 1 attached screenshot");
        assertTrue(stepNode.get("screenshots").get(0).get("name").asText().contains("Visual Markers Overlay"),
            "Screenshot label must indicate Visual Markers Overlay");
        assertEquals(1, root.get("screenshots").size(), "Global report must contain 1 screenshot");

        final String html = Files.readString(htmlPath);
        assertTrue(html.contains("🎯 MARKER"), "HTML report must include MARKER badge");
        assertTrue(html.contains("marker-badge"), "HTML report must include marker-badge CSS class");
        assertTrue(html.contains("Visual Markers Overlay"), "HTML report must contain Visual Markers Overlay label");
        assertTrue(html.contains(dummyBase64), "HTML report must contain base64 image data");

        final String md = Files.readString(mdPath);
        assertTrue(md.contains("🎯 true"), "Markdown report must mark step as visual marker step");
        assertTrue(md.contains("Visual Markers Overlay"), "Markdown report must contain Visual Markers Overlay label");
    }

    @Test
    @DisplayName("Verify index.html and index-data.json are dynamically created and sorted reverse-chronologically with KPI summaries and links")
    public void testDynamicIndexHtmlDashboardGenerationAndReverseChronologicalOrder() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-index");

        // 1. Run First Test (Oldest, Passed)
        final PreliminaryReportListener listener1 = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON), true);
        listener1.getReport().setTestClass("com.example.FirstTest");
        listener1.getReport().setTestMethod("testA");
        listener1.getReport().setDatasetId("us");
        listener1.getReport().setExecutionMode("REPLAY_STRICT");
        listener1.getReport().setStartTimeMs(1000000L);
        listener1.getReport().setDurationMs(1500L);
        final ExecutionEventBus bus1 = new ExecutionEventBus();
        bus1.registerListener(listener1);
        final PlaybookStep s1 = new PlaybookStep("Click first button");
        bus1.dispatch(new StepStartedEvent(s1, 0));
        bus1.dispatch(new StepFinishedEvent(s1, PlaybookStepStatus.SUCCESS));
        bus1.dispatch(new SessionFinishedEvent(1500, true));

        // 2. Run Second Test (Middle, Failed)
        final PreliminaryReportListener listener2 = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON), true);
        listener2.getReport().setTestClass("com.example.SecondTest");
        listener2.getReport().setTestMethod("testB");
        listener2.getReport().setDatasetId("de");
        listener2.getReport().setExecutionMode("FORCE_RECORDING");
        listener2.getReport().setStartTimeMs(2000000L);
        listener2.getReport().setDurationMs(3200L);
        final ExecutionEventBus bus2 = new ExecutionEventBus();
        bus2.registerListener(listener2);
        final PlaybookStep s2 = new PlaybookStep("Click second button");
        bus2.dispatch(new StepStartedEvent(s2, 0));
        bus2.dispatch(new DiagnosticErrorEvent("Button 2 missing", new AssertionError("Element not found")));
        bus2.dispatch(new StepFinishedEvent(s2, PlaybookStepStatus.FAILED));
        bus2.dispatch(new SessionFinishedEvent(3200, false));

        // 3. Run Third Test (Newest, Healed)
        final PreliminaryReportListener listener3 = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON), true);
        listener3.getReport().setTestClass("com.example.ThirdTest");
        listener3.getReport().setTestMethod("testC");
        listener3.getReport().setDatasetId("fr");
        listener3.getReport().setExecutionMode("REPLAY_WITH_HEALING");
        listener3.getReport().setStartTimeMs(3000000L);
        listener3.getReport().setDurationMs(2100L);
        final ExecutionEventBus bus3 = new ExecutionEventBus();
        bus3.registerListener(listener3);
        final PlaybookStep s3 = new PlaybookStep("Click third button");
        bus3.dispatch(new StepStartedEvent(s3, 0));
        bus3.dispatch(new StepFinishedEvent(s3, PlaybookStepStatus.HEALED));
        bus3.dispatch(new SessionFinishedEvent(2100, true));

        final Path indexPath = reportDir.resolve("index.html");
        final Path indexDataPath = reportDir.resolve("index-data.json");

        assertTrue(Files.exists(indexPath), "index.html must be created");
        assertTrue(Files.exists(indexDataPath), "index-data.json must be created");

        // Verify index-data.json reverse-chronological order (Newest: ThirdTest -> SecondTest -> FirstTest)
        final JsonNode dataRoot = new ObjectMapper().readTree(Files.readString(indexDataPath));
        assertEquals(3, dataRoot.size(), "Registry must contain 3 tests");
        assertTrue(dataRoot.get(0).get("baseFileName").asText().startsWith("ThirdTest_testC_fr_"), "Top entry must be newest test");
        assertTrue(dataRoot.get(1).get("baseFileName").asText().startsWith("SecondTest_testB_de_"), "Middle entry must be intermediate test");
        assertTrue(dataRoot.get(2).get("baseFileName").asText().startsWith("FirstTest_testA_us_"), "Bottom entry must be oldest test");

        // Verify HTML Content
        final String indexHtml = Files.readString(indexPath);
        assertTrue(indexHtml.contains("Neodymium Aura • AI Test Execution Index"));
        assertTrue(indexHtml.contains("All (3)"), "Must count 3 total tests in filter tabs");
        assertTrue(indexHtml.contains("Passed (1)"), "Must count 1 passed test");
        assertTrue(indexHtml.contains("Failed (1)"), "Must count 1 failed test");
        assertTrue(indexHtml.contains("Healed (1)"), "Must count 1 healed test");

        // Verify Mode Filter and Options
        assertTrue(indexHtml.contains("id=\"modeFilter\""), "Must contain mode filter select");
        assertTrue(indexHtml.contains("REPLAY_STRICT (1)"), "Must count 1 REPLAY_STRICT test");
        assertTrue(indexHtml.contains("FORCE_RECORDING (1)"), "Must count 1 FORCE_RECORDING test");
        assertTrue(indexHtml.contains("REPLAY_WITH_HEALING (1)"), "Must count 1 REPLAY_WITH_HEALING test");
        assertTrue(indexHtml.contains("data-mode=\"REPLAY_STRICT\""), "Row must have data-mode attribute");
        assertTrue(indexHtml.contains("filterByMode('REPLAY_STRICT')"), "Mode badge must have onclick filter handler");

        // Verify Report Links
        assertTrue(indexHtml.contains("href=\"" + listener3.getLastBaseFileName() + ".html\""), "Must link to third test HTML");
        assertTrue(indexHtml.contains("href=\"" + listener2.getLastBaseFileName() + ".html\""), "Must link to second test HTML");
        assertTrue(indexHtml.contains("href=\"" + listener1.getLastBaseFileName() + ".html\""), "Must link to first test HTML");

        // Verify Table Column Structure and Styling
        assertTrue(indexHtml.contains("onclick=\"sortTable(0)\" style=\"cursor:pointer; width:90px;\">Timestamp ⬍</th>"), "Timestamp must be the first column");
        assertTrue(indexHtml.contains("<span class=\"steps-count\">1</span>"), "Steps column must not repeat the word 'steps'");
        assertFalse(indexHtml.contains("<span class=\"steps-count\">1 steps</span>"), "Must not contain '1 steps'");
        assertTrue(indexHtml.contains(">📊</a>"), "Report button must be an icon-only button");
        assertFalse(indexHtml.contains("📊 Report ↗"), "Report button must not contain 'Report' text");

        // Verify ordering in HTML source
        final int posThird = indexHtml.indexOf(listener3.getLastBaseFileName() + ".html");
        final int posSecond = indexHtml.indexOf(listener2.getLastBaseFileName() + ".html");
        final int posFirst = indexHtml.indexOf(listener1.getLastBaseFileName() + ".html");
        assertTrue(posThird < posSecond && posSecond < posFirst, "HTML table rows must be in reverse-chronological order (newest first)");
    }

    @Test
    @DisplayName("Verify compound step sub-step hierarchy during replay when composite parent executes children")
    public void testReplayCompoundStepSubStepHierarchy() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-replay-substeps");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        listener.getReport().setTestClass("VerlaAutoTranslateCheckoutIntegrationTest");
        listener.getReport().setTestMethod("testCheckoutReplayGerman");

        // Step 1: Open homepage
        final PlaybookStep step1 = new PlaybookStep("Öffne https://localhost:8543/verla-normal/index.html");
        bus.dispatch(new StepStartedEvent(step1, 0));
        bus.dispatch(new StepFinishedEvent(step1, PlaybookStepStatus.SUCCESS));

        // Step 2: Open region selector
        final PlaybookStep step2 = new PlaybookStep("Öffne die Regionsauswahl.");
        bus.dispatch(new StepStartedEvent(step2, 1));
        bus.dispatch(new StepFinishedEvent(step2, PlaybookStepStatus.SUCCESS));

        // Step 3: Click 'Germany'
        final PlaybookStep step3 = new PlaybookStep("Klicke auf 'Deutschland'.");
        bus.dispatch(new StepStartedEvent(step3, 2));
        bus.dispatch(new StepFinishedEvent(step3, PlaybookStepStatus.SUCCESS));

        // Step 4: Compound step with 3 recorded sub-steps (deserialized from recording JSON)
        final PlaybookStep step4 = new PlaybookStep("Suche eine Produktkarte, klicke auf 'In den Warenkorb' und wähle eine verfügbare Größe.");
        final PlaybookStep sub41 = new PlaybookStep("Suche eine Produktkarte");
        sub41.setParent(step4);
        final PlaybookStep sub42 = new PlaybookStep("Klicke auf 'In den Warenkorb'");
        sub42.setParent(step4);
        final PlaybookStep sub43 = new PlaybookStep("Wähle eine verfügbare Größe");
        sub43.setParent(step4);
        step4.getSubSteps().addAll(List.of(sub41, sub42, sub43));

        // Replay lifecycle: Step 4 starts
        bus.dispatch(new StepStartedEvent(step4, 3));

        // Sub 4.1 runs
        bus.dispatch(new StepStartedEvent(sub41, 3));
        bus.dispatch(new ActionExecutedEvent(new Action("CLICK", "#product-1", List.of(), "Click card", "Select"), true));
        bus.dispatch(new StepFinishedEvent(sub41, PlaybookStepStatus.SUCCESS));

        // Sub 4.2 runs
        bus.dispatch(new StepStartedEvent(sub42, 3));
        bus.dispatch(new ActionExecutedEvent(new Action("CLICK", "#add-to-cart", List.of(), "Add to cart", "Cart"), true));
        bus.dispatch(new StepFinishedEvent(sub42, PlaybookStepStatus.SUCCESS));

        // Sub 4.3 runs
        bus.dispatch(new StepStartedEvent(sub43, 3));
        bus.dispatch(new ActionExecutedEvent(new Action("CLICK", ".size-btn", List.of(), "Select size", "Size"), true));
        bus.dispatch(new StepFinishedEvent(sub43, PlaybookStepStatus.SUCCESS));

        // Step 4 finishes
        bus.dispatch(new StepFinishedEvent(step4, PlaybookStepStatus.SUCCESS));

        // Step 5: Assert mini-cart
        final PlaybookStep step5 = new PlaybookStep("Die Anzahl im Mini-Warenkorb ist jetzt 1.");
        bus.dispatch(new StepStartedEvent(step5, 4));
        bus.dispatch(new StepFinishedEvent(step5, PlaybookStepStatus.SUCCESS));

        bus.dispatch(new SessionFinishedEvent(6000, true));

        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");
        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");

        assertTrue(Files.exists(jsonPath));
        assertTrue(Files.exists(htmlPath));

        final JsonNode root = new ObjectMapper().readTree(Files.readString(jsonPath));
        assertEquals(5, root.get("steps").size(), "Report must contain exactly 5 top-level steps");

        // Verify Step 3 has 0 sub-steps
        assertEquals(0, root.get("steps").get(2).get("subSteps").size(), "Step 3 ('Deutschland') must have 0 sub-steps");

        // Verify Step 4 has 3 sub-steps
        final JsonNode step4Node = root.get("steps").get(3);
        assertEquals(3, step4Node.get("subSteps").size(), "Step 4 must contain all 3 sub-steps");
        assertEquals("Suche eine Produktkarte", step4Node.get("subSteps").get(0).get("instruction").asText());
        assertEquals("Klicke auf 'In den Warenkorb'", step4Node.get("subSteps").get(1).get("instruction").asText());
        assertEquals("Wähle eine verfügbare Größe", step4Node.get("subSteps").get(2).get("instruction").asText());

        // Verify Step 5 has 0 sub-steps
        assertEquals(0, root.get("steps").get(4).get("subSteps").size(), "Step 5 (Mini-cart) must have 0 sub-steps");

        final String html = Files.readString(htmlPath);
        assertTrue(html.contains("#4.1"));
        assertTrue(html.contains("#4.2"));
        assertTrue(html.contains("#4.3"));
        assertFalse(html.contains("#3.1"), "Step #3 must not have #3.1");
    }

    @Test
    public void testResolvedTargetAndValueInReport(@TempDir final Path tempDir) throws Exception
    {
        final Path reportDir = tempDir.resolve("ai-reports-resolved");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.MARKDOWN, DiskReportFormat.JSON), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        listener.getReport().setTestClass("org.neodymium.ai.integration.ResolvedActionTest");
        listener.getReport().setTestMethod("testResolvedActions");
        listener.getReport().setDatasetId("us");
        listener.getReport().setExecutionMode("FORCE_RECORDING");
        listener.getReport().setPlaybookFile("ResolvedActionTest.yaml");

        final PlaybookStep step = new PlaybookStep("Open site and log in");
        bus.dispatch(new StepStartedEvent(step, 0));

        final Action parameterized = new Action("NAVIGATE", "${verla.url}/index.html", List.of("${user}"), "Open", "Nav reason");
        final Action resolved = new Action("NAVIGATE", "https://localhost:8543/index.html", List.of("john_doe"), "Open", "Nav reason");

        bus.dispatch(new ActionExecutedEvent(parameterized, resolved, true));
        bus.dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SUCCESS));
        bus.dispatch(new SessionFinishedEvent(2000, true));

        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");
        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");
        final Path mdPath = reportDir.resolve(listener.getLastBaseFileName() + ".md");

        assertTrue(Files.exists(jsonPath));
        assertTrue(Files.exists(htmlPath));
        assertTrue(Files.exists(mdPath));

        final JsonNode root = new ObjectMapper().readTree(Files.readString(jsonPath));
        final JsonNode actionNode = root.get("steps").get(0).get("actions").get(0);
        assertEquals("${verla.url}/index.html", actionNode.get("target").asText());
        assertEquals("https://localhost:8543/index.html", actionNode.get("resolvedTarget").asText());
        assertEquals("${user}", actionNode.get("value").asText());
        assertEquals("john_doe", actionNode.get("resolvedValue").asText());

        final String html = Files.readString(htmlPath);
        assertTrue(html.contains("https://localhost:8543/index.html"));
        assertTrue(html.contains("action-tpl-note"));

        final String md = Files.readString(mdPath);
        assertTrue(md.contains("https://localhost:8543/index.html (Tpl: ${verla.url}/index.html)"));
        assertTrue(md.contains("john_doe (Tpl: ${user})"));
    }

    @Test
    @DisplayName("Verify PreliminaryReportListener default constructor resolves configured disk report directory")
    public void testDefaultConstructorUsesConfiguredDiskReportDirectory() throws Exception
    {
        final Path customDir = this.tempFolder.resolve("custom-ai-reports");
        System.setProperty("neodymium.ai.report.disk.directory", customDir.toString());
        AiConfiguration.resetInstance();

        try
        {
            final PreliminaryReportListener listener = new PreliminaryReportListener();
            listener.getReport().setTestClass("org.neodymium.ai.integration.CustomReportDirTest");
            listener.getReport().setTestMethod("testCustomDir");

            final ExecutionEventBus bus = new ExecutionEventBus();
            bus.registerListener(listener);

            final PlaybookStep step = new PlaybookStep("Custom Step");
            bus.dispatch(new StepStartedEvent(step, 0));
            bus.dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SUCCESS));
            bus.dispatch(new SessionFinishedEvent(100, true));

            final Path rootJsonPath = Path.of("target/ai-results").resolve(listener.getLastBaseFileName() + ".json");
            assertTrue(Files.exists(rootJsonPath), "Root report file must always land in target/ai-results directory");

            final String runFolder = com.xceptance.neodymium.ai.console.InteractiveConsoleEngine.getRunFolder();
            final Path structuredJsonPath = customDir.resolve(runFolder).resolve("CustomReportDirTest").resolve(listener.getLastBaseFileName() + ".json");
            assertFalse(Files.exists(structuredJsonPath), "Structured run_ report file should NOT land in custom configured directory, as run_ folders are reserved for console logs");
        }
        finally
        {
            System.clearProperty("neodymium.ai.report.disk.directory");
            AiConfiguration.resetInstance();
        }
    }

    @Test
    @DisplayName("Verify unfinished sub-steps and parent compound step are marked FAILED on test failure")
    public void testUnfinishedSubStepMarkedFailedWhenTestFails(@TempDir final Path tempDir) throws Exception
    {
        final Path reportDir = tempDir.resolve("ai-reports-substeps");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.JSON, DiskReportFormat.MARKDOWN), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        listener.getReport().setTestClass("org.neodymium.ai.integration.RegisterTest");
        listener.getReport().setTestMethod("testRegisterLiveDe");
        listener.getReport().setDatasetId("de");
        listener.getReport().setExecutionMode("FORCE_RECORDING");
        listener.getReport().setPlaybookFile("verla/RegisterTest.yaml");

        // Parent Step 5 with 3 sub-steps
        final PlaybookStep parentStep = new PlaybookStep("Type email, password and confirm password");
        bus.dispatch(new StepStartedEvent(parentStep, 0));

        final PlaybookStep subStep1 = new PlaybookStep("Type email");
        subStep1.setParent(parentStep);
        bus.dispatch(new StepStartedEvent(subStep1, 0));
        bus.dispatch(new StepFinishedEvent(subStep1, PlaybookStepStatus.SUCCESS));

        final PlaybookStep subStep2 = new PlaybookStep("Type password");
        subStep2.setParent(parentStep);
        bus.dispatch(new StepStartedEvent(subStep2, 1));
        bus.dispatch(new StepFinishedEvent(subStep2, PlaybookStepStatus.SUCCESS));

        // SubStep 3 started but never received StepFinishedEvent because pipeline aborted with exception
        final PlaybookStep subStep3 = new PlaybookStep("Type confirm password");
        subStep3.setParent(parentStep);
        bus.dispatch(new StepStartedEvent(subStep3, 2));

        // Session finishes with failure (e.g. DivergenceException)
        bus.dispatch(new DiagnosticErrorEvent("DivergenceException: missing confirm password field"));
        bus.dispatch(new SessionFinishedEvent(3500, false, List.of("DivergenceException: missing confirm password field")));

        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");
        assertTrue(Files.exists(jsonPath));

        final JsonNode root = new ObjectMapper().readTree(Files.readString(jsonPath));
        assertFalse(root.get("success").asBoolean());

        final JsonNode stepsNode = root.get("steps");
        assertEquals(1, stepsNode.size());

        final JsonNode parentNode = stepsNode.get(0);
        assertEquals("FAILED", parentNode.get("status").asText());

        final JsonNode subStepsNode = parentNode.get("subSteps");
        assertEquals(3, subStepsNode.size());
        assertEquals("SUCCESS", subStepsNode.get(0).get("status").asText());
        assertEquals("SUCCESS", subStepsNode.get(1).get("status").asText());
        assertEquals("FAILED", subStepsNode.get(2).get("status").asText());
        assertTrue(subStepsNode.get(2).get("failureReason").asText().contains("DivergenceException"));
    }

    @Test
    @DisplayName("Verify that visual baseline SSIM metrics and matrix thumbnail data URIs are recorded in report on divergence failure")
    public void testVisualBaselineSsimFailureReporting() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-ssim-fail");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.MARKDOWN, DiskReportFormat.JSON), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        listener.getReport().setTestClass("VisualAuditTest");
        listener.getReport().setTestMethod("testVisualMismatch");

        final PlaybookStep visualStep = new PlaybookStep("Verify that the page is displayed in German (visual)");
        visualStep.setScreenshotHash("dummyHashRecorded");
        visualStep.setScreenshotHashDim(128);

        bus.dispatch(new StepStartedEvent(visualStep, 0));

        // Simulate VisualBaselineGateStep calculating SSIM and setting fields on divergence failure
        visualStep.setSsimScore(0.4708);
        visualStep.setSsimMinScore(0.99);
        visualStep.setBaselineMatrixPng("data:image/png;base64,recordedBaselineData");
        visualStep.setReplayMatrixPng("data:image/png;base64,replayCurrentData");
        visualStep.setStatus(PlaybookStepStatus.FAILED);
        visualStep.setFailureReason("Visual mismatch: SSIM score below threshold (0.4708 < 0.99)");

        bus.dispatch(new StepFinishedEvent(visualStep, PlaybookStepStatus.FAILED));
        bus.dispatch(new DiagnosticErrorEvent("Visual mismatch: SSIM score below threshold (0.4708 < 0.99)"));
        bus.dispatch(new SessionFinishedEvent(2000, false, List.of("Visual mismatch: SSIM score below threshold")));

        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");
        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");

        assertTrue(Files.exists(jsonPath));
        assertTrue(Files.exists(htmlPath));

        final JsonNode root = new ObjectMapper().readTree(Files.readString(jsonPath));
        final JsonNode stepNode = root.get("steps").get(0);

        assertEquals("FAILED", stepNode.get("status").asText());
        assertEquals(0.4708, stepNode.get("ssimScore").asDouble(), 0.0001);
        assertEquals(0.99, stepNode.get("ssimMinScore").asDouble(), 0.0001);
        assertEquals("data:image/png;base64,recordedBaselineData", stepNode.get("baselineMatrixPng").asText());
        assertEquals("data:image/png;base64,replayCurrentData", stepNode.get("replayMatrixPng").asText());
        assertEquals(128, stepNode.get("screenshotHashDim").asInt());

        final String html = Files.readString(htmlPath);
        assertTrue(html.contains("data:image/png;base64,recordedBaselineData"));
        assertTrue(html.contains("data:image/png;base64,replayCurrentData"));
    }

    @Test
    @DisplayName("Verify that step failure reason is rendered on step card and inspector in HTML report")
    public void testStepFailureReasonRenderedInHtmlReport() throws Exception
    {
        final Path reportDir = tempFolder.resolve("failure-reason-reports");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final PlaybookStep step = new PlaybookStep("Open https://example.com/login");
        step.setSourceFile("LoginTest.yaml");
        step.setLineNumber(5);

        bus.dispatch(new StepStartedEvent(step, 0));

        step.setStatus(PlaybookStepStatus.FAILED);
        step.setFailureReason("LLM provider communication failed: connection timeout");

        bus.dispatch(new StepFinishedEvent(step, PlaybookStepStatus.FAILED));
        bus.dispatch(new SessionFinishedEvent(1500, false, List.of()));

        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");
        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");

        assertTrue(Files.exists(htmlPath));
        assertTrue(Files.exists(jsonPath));

        final String html = Files.readString(htmlPath);
        assertTrue(html.contains("step-card-error-banner"), "Step card must render error banner");
        assertTrue(html.contains("LLM provider communication failed: connection timeout"), "Error message must be present in HTML");
        assertTrue(html.contains("inspErrorBanner"), "Inspector error banner element must be present");
        assertTrue(html.contains("tabErrorBadge"), "AI Notes error badge must be present in tab bar");
    }

    @Test
    @DisplayName("Verify semantic outcome verification rubrics and verification token tracking across HTML, Markdown, and JSON reports")
    public void testSemanticOutcomeVerificationReporting(@TempDir final Path reportDir) throws Exception
    {
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.MARKDOWN, DiskReportFormat.JSON), true);

        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(ctx);

        try
        {
            // Populate category usages for verification
            ctx.getTransientData().put(ExecutionContext.KEY_VERIFICATION_CALL_COUNT, 1);
            ctx.getTransientData().put(ExecutionContext.KEY_VERIFICATION_TOKEN_USAGE, new TokenUsage(1500, 120, 1620, 300));

            // Populate step stats with verification call
            final StepStats stats1 = new StepStats("Click on Shopping Cart", 1000);
            stats1.setDurationMs(2500);
            stats1.addStandardCall(500, 50, 0);
            stats1.addVerificationCall(1500, 120, 300);
            ctx.getTransientData().put("execution.stepStatsList", List.of(stats1));

            final ExecutionEventBus bus = new ExecutionEventBus();
            bus.registerListener(listener);

            listener.getReport().setTestClass("org.neodymium.ai.integration.OutcomeVerificationReportTest");
            listener.getReport().setTestMethod("testVerificationReporting");

            // Create step with verification result
            final PlaybookStep step = new PlaybookStep("Click on Shopping Cart");
            step.setSourceFile("OutcomeTest.yaml");
            step.setLineNumber(12);

            final VerificationResult.Rubrics rubrics = new VerificationResult.Rubrics(
                new VerificationResult.RubricItem("Cart icon clicked and badge updated", "PASS"),
                new VerificationResult.RubricItem("Flyout drawer opened smoothly", "PASS"),
                new VerificationResult.RubricItem("No error dialog visible", "PASS")
            );
            final VerificationResult.OverallVerdict overall = new VerificationResult.OverallVerdict(true, "Shopping cart drawer opened with updated total.");
            final VerificationResult verifResult = new VerificationResult(rubrics, overall);
            step.setVerificationResult(verifResult);

            bus.dispatch(new StepStartedEvent(step, 0));

            // Dispatch Action LLM call and Verification LLM call
            final LlmRequest actReq = new LlmRequest("Action System", "Click action", Collections.emptyList(), null, 0.0, 30);
            final LlmResponse actResp = new LlmResponse("{\"type\":\"CLICK\"}", new TokenUsage(500, 50, 550, 0), "mock-action-model");
            bus.dispatch(new LlmRequestSentEvent(actReq, "ACTION"));
            bus.dispatch(new LlmResponseReceivedEvent(actReq, actResp, 200, "ACTION"));

            final LlmRequest verifReq = new LlmRequest("Verification System", "Verify outcome", Collections.emptyList(), null, 0.0, 30);
            final LlmResponse verifResp = new LlmResponse("{\"overallVerdict\":{\"passed\":true}}", new TokenUsage(1500, 120, 1620, 300), "mock-verif-model");
            bus.dispatch(new LlmRequestSentEvent(verifReq, "VERIFICATION"));
            bus.dispatch(new LlmResponseReceivedEvent(verifReq, verifResp, 450, "VERIFICATION"));

            bus.dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SUCCESS));
            bus.dispatch(new SessionFinishedEvent(3000, true));

            final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");
            final Path mdPath = reportDir.resolve(listener.getLastBaseFileName() + ".md");
            final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");

            assertTrue(Files.exists(htmlPath), "HTML report must exist");
            assertTrue(Files.exists(mdPath), "Markdown report must exist");
            assertTrue(Files.exists(jsonPath), "JSON report must exist");

            // Verify HTML content
            final String html = Files.readString(htmlPath);
            assertTrue(html.contains("VERIFIED"), "HTML must contain VERIFIED badge");
            assertTrue(html.contains("tabBtn-verification"), "HTML must contain Verification tab button");
            assertTrue(html.contains("panel-verification"), "HTML must contain Verification tab panel");
            assertTrue(html.contains("VERIFICATION"), "HTML LLM table must list VERIFICATION capability call");
            assertTrue(html.contains("Shopping cart drawer opened with updated total."), "HTML must contain verification summary");

            // Verify Markdown content
            final String md = Files.readString(mdPath);
            assertTrue(md.contains("Semantic Verification:"), "Markdown must contain Semantic Verification section");
            assertTrue(md.contains("PASSED"), "Markdown must show PASSED verification status");
            assertTrue(md.contains("Intent Check:"), "Markdown must list Intent Check rubric");
            assertTrue(md.contains("Visual Check:"), "Markdown must list Visual Check rubric");
            assertTrue(md.contains("Error Check:"), "Markdown must list Error Check rubric");
            assertTrue(md.contains("Verification: 1 calls (1,620 tokens)"), "Markdown must show Verification token breakdown");

            // Verify JSON content
            final JsonNode root = new ObjectMapper().readTree(Files.readString(jsonPath));
            final JsonNode stepNode = root.get("steps").get(0);
            assertEquals(1, stepNode.get("verificationCalls").asInt());
            assertEquals(1500, stepNode.get("verificationInputTokens").asLong());
            assertEquals(120, stepNode.get("verificationOutputTokens").asLong());
            assertEquals(300, stepNode.get("verificationCachedTokens").asLong());
            assertNotNull(stepNode.get("verificationResult"));
            assertTrue(stepNode.get("verificationResult").get("passed").asBoolean());
            assertEquals("Shopping cart drawer opened with updated total.", stepNode.get("verificationResult").get("overallVerdict").get("summary").asText());
            assertEquals(2, root.get("llmCalls").size(), "Total LLM calls in report must include both Action and Verification calls");
            assertEquals("VERIFICATION", root.get("llmCalls").get(1).get("capability").asText());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    @DisplayName("Verify that pre-flight linter findings and token metrics are integrated across Markdown and HTML reports")
    public void testPreFlightLinterFindingsAndTokenAccountingInReports() throws Exception
    {
        final Path reportDir = tempFolder.resolve("linter-reports");
        Files.createDirectories(reportDir);

        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(ctx);

        try
        {
            final PlaybookLinterFinding finding = new PlaybookLinterFinding(
                1,
                14,
                "checkout.yaml",
                "Open dropdown and click \"${country}\"",
                "Open dropdown and click \"Germany\"",
                LinterCategory.STEP_SPLITTING_CANDIDATE,
                LinterSeverity.WARNING,
                "Instruction combines two interactive actions.",
                "1. Open dropdown\n2. Click \"${country}\"",
                null
            );
            ctx.getTransientData().put(ExecutionContext.KEY_PLAYBOOK_LINTER_FINDINGS, List.of(finding));
            ctx.getTransientData().put(ExecutionContext.KEY_LINTER_CALL_COUNT, 1);
            ctx.getTransientData().put(ExecutionContext.KEY_LINTER_TOKEN_USAGE, new TokenUsage(350, 45, 395, 50));

            final PreliminaryReportListener listener = new PreliminaryReportListener(
                reportDir,
                EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.MARKDOWN, DiskReportFormat.JSON)
            );
            final ExecutionEventBus bus = new ExecutionEventBus();
            bus.registerListener(listener);

            final PlaybookStep step = new PlaybookStep("Open dropdown and click \"${country}\"");
            bus.dispatch(new StepStartedEvent(step, 0));
            bus.dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SUCCESS));
            bus.dispatch(new SessionFinishedEvent(1500, true));

            final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");
            final Path mdPath = reportDir.resolve(listener.getLastBaseFileName() + ".md");

            assertTrue(Files.exists(htmlPath), "HTML report must be generated");
            assertTrue(Files.exists(mdPath), "Markdown report must be generated");

            final String html = Files.readString(htmlPath);
            assertTrue(html.contains("Playbook Quality &amp; Pre-Flight Findings") || html.contains("Playbook Quality & Pre-Flight Findings"), "HTML must contain pre-flight findings section");
            assertTrue(html.contains("STEP_SPLITTING_CANDIDATE"), "HTML must show finding category");
            assertTrue(html.contains("Playbook Pre-Flight Linter"), "HTML metrics table must include linter row");

            final String md = Files.readString(mdPath);
            assertTrue(md.contains("## 📋 Playbook Quality & Pre-Flight Findings"), "Markdown must contain pre-flight findings section");
            assertTrue(md.contains("STEP_SPLITTING_CANDIDATE"), "Markdown must show finding category");
            assertTrue(md.contains("├─ Linter (Pre-Flight)"), "Markdown metrics table must include linter row");
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    @DisplayName("Verify that empirical post-flight playbook findings are rendered in HTML, Markdown, and JSON")
    public void testEmpiricalPostFlightLinterReporting() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("postflight-linter-reports");
        Files.createDirectories(reportDir);

        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(ctx);

        try
        {
            final PlaybookLinterFinding finding = new PlaybookLinterFinding(
                1,
                18,
                "cart.yaml",
                "Hover over mini cart and checkout",
                "Hover over mini cart and checkout",
                LinterCategory.EMPIRICAL_MULTI_ACTION,
                LinterSeverity.WARNING,
                "Step executed 2 mutating actions in a single flat step.",
                "Hover over the mini cart\nClick the 'View Cart & Checkout' button",
                null
            );
            ctx.getTransientData().put(ExecutionContext.KEY_POST_FLIGHT_LINTER_FINDINGS, List.of(finding));
            ctx.getTransientData().put(ExecutionContext.KEY_POST_FLIGHT_LINTER_CALL_COUNT, 1);
            ctx.getTransientData().put(ExecutionContext.KEY_POST_FLIGHT_LINTER_TOKEN_USAGE, new TokenUsage(120, 60, 180, 0));

            final PreliminaryReportListener listener = new PreliminaryReportListener(
                reportDir,
                EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.MARKDOWN, DiskReportFormat.JSON)
            );
            final ExecutionEventBus bus = new ExecutionEventBus();
            bus.registerListener(listener);

            final PlaybookStep step = new PlaybookStep("Hover over mini cart and checkout");
            bus.dispatch(new StepStartedEvent(step, 0));
            bus.dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SUCCESS));

            final LlmRequest postReq = new LlmRequest("linter sys", "linter user", Collections.emptyList(), null, 0.0, 30);
            final LlmResponse postRes = new LlmResponse("{}", new TokenUsage(120, 60, 180, 0), "mock-linter-model");
            bus.dispatch(new LlmResponseReceivedEvent(postReq, postRes, 200L, "POST_FLIGHT_LINTER"));

            bus.dispatch(new SessionFinishedEvent(1200, true));

            assertEquals(1, listener.getReport().getMetrics().getPostFlightLinter().getCalls());
            assertEquals(120, listener.getReport().getMetrics().getPostFlightLinter().getInputTokens());
            assertEquals(60, listener.getReport().getMetrics().getPostFlightLinter().getOutputTokens());

            final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");
            final Path mdPath = reportDir.resolve(listener.getLastBaseFileName() + ".md");

            assertTrue(Files.exists(htmlPath), "HTML report must be generated");
            assertTrue(Files.exists(mdPath), "Markdown report must be generated");

            final String html = Files.readString(htmlPath);
            assertTrue(html.contains("Empirical Playbook Findings (Post-Flight Telemetry)"), "HTML must contain post-flight findings section");
            assertTrue(html.contains("EMPIRICAL_MULTI_ACTION"), "HTML must show category");
            assertTrue(html.contains("Hover over the mini cart"), "HTML must show suggested rewrite");
            assertTrue(html.contains("Playbook Post-Flight Linter"), "HTML metrics table must include post-flight linter row");
            assertTrue(html.contains("Post-Flight Linter"), "HTML LLM log must show Post-Flight Linter badge");
            assertTrue(html.contains("Post-Flight"), "HTML LLM log must show Post-Flight step reference");

            final String md = Files.readString(mdPath);
            assertTrue(md.contains("## 🔍 Empirical Playbook Findings (Post-Flight Telemetry)"), "Markdown must contain post-flight findings section");
            assertTrue(md.contains("EMPIRICAL_MULTI_ACTION"), "Markdown must show category");
            assertTrue(md.contains("Hover over the mini cart"), "Markdown must show suggested rewrite");
            assertTrue(md.contains("├─ Linter (Post-Flight)"), "Markdown metrics table must include post-flight linter row");
            assertTrue(md.contains("Post-Flight Linter"), "Markdown LLM log must show Post-Flight Linter badge");
            assertTrue(md.contains("Post-Flight"), "Markdown LLM log must show Post-Flight step reference");
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    @DisplayName("Verify that multi-stage continuation actions and step badges are reported in HTML, Markdown, and JSON")
    public void testMultiStageContinuationReporting() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("continuation-reports");
        Files.createDirectories(reportDir);

        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(ctx);

        try
        {
            final PreliminaryReportListener listener = new PreliminaryReportListener(
                reportDir,
                EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.MARKDOWN, DiskReportFormat.JSON)
            );
            final ExecutionEventBus bus = new ExecutionEventBus();
            bus.registerListener(listener);

            final PlaybookStep step = new PlaybookStep("Search for 'Neodymium'");
            bus.dispatch(new StepStartedEvent(step, 0));

            // Dispatch LLM calls (Prelude, Continuation with markdown fence)

            final LlmRequest preludeReq = new LlmRequest("Action System", "Prelude round", Collections.emptyList(), null, 0.0, 30);
            final LlmResponse preludeResp = new LlmResponse("{\"reasoning\":\"The search input field is hidden initially. We must click the search toggle button first to reveal the search container and input field before typing 'Neodymium'.\",\"status\":\"CONTINUE\",\"actions\":[]}", new TokenUsage(200, 20, 220, 0), "mock-model");
            bus.dispatch(new LlmRequestSentEvent(preludeReq, "ACTION"));
            bus.dispatch(new LlmResponseReceivedEvent(preludeReq, preludeResp, 200, "ACTION"));

            // 1. Prelude action executed (triggering continuation)
            final Action preludeAction = new Action("CLICK", ".search-toggle", Collections.emptyList(), "Open search toggle", "Search bar is hidden");
            bus.dispatch(new ActionExecutedEvent(preludeAction, null, true, "PRELUDE"));

            final LlmRequest contReq = new LlmRequest("Action System", "Continuation round", Collections.emptyList(), null, 0.0, 30);
            final LlmResponse contResp = new LlmResponse("```json\n{\"reasoning\":\"The search input field is visible on the page. We need to type 'Neodymium' into the search field and submit the search by pressing Enter.\",\"status\":\"SUCCESS\",\"actions\":[]}\n```", new TokenUsage(250, 25, 275, 0), "mock-model");
            bus.dispatch(new LlmRequestSentEvent(contReq, "ACTION"));
            bus.dispatch(new LlmResponseReceivedEvent(contReq, contResp, 220, "ACTION"));

            // 2. Continuation actions executed
            final Action typeAction = new Action("TYPE", "input.search-field", List.of("Neodymium"), "Type search query", "Input search keyword");
            bus.dispatch(new ActionExecutedEvent(typeAction, null, true, "CONTINUATION"));

            final Action keyAction = new Action("KEY_PRESS", "input.search-field", List.of("Enter"), "Submit search", "Press enter to search");
            bus.dispatch(new ActionExecutedEvent(keyAction, null, true, "CONTINUATION"));

            step.addReasoning("The search input field is hidden initially. We must click the search toggle button first to reveal the search container and input field before typing 'Neodymium'.");
            step.addReasoning("The search input field is visible on the page. We need to type 'Neodymium' into the search field and submit the search by pressing Enter.");

            bus.dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SUCCESS));
            bus.dispatch(new SessionFinishedEvent(2500, true));

            // Verify in-memory report model
            final TestExecutionReport report = listener.getReport();
            assertNotNull(report);
            assertFalse(report.getSteps().isEmpty());
            final TestExecutionReport.ReportStepEntry stepEntry = report.getSteps().get(0);
            assertTrue(stepEntry.isMultiStage(), "Step must be marked as multiStage");
            assertEquals(3, stepEntry.getActions().size(), "Step must have 3 actions");
            assertEquals("PRELUDE", stepEntry.getActions().get(0).getPhase(), "First action must be PRELUDE");
            assertEquals("CONTINUATION", stepEntry.getActions().get(1).getPhase(), "Second action must be CONTINUATION");
            assertEquals("CONTINUATION", stepEntry.getActions().get(2).getPhase(), "Third action must be CONTINUATION");
            assertEquals(2, stepEntry.getReasonings().size(), "Step must have 2 reasonings");
            assertTrue(stepEntry.getReasoning().contains("The search input field is hidden initially"), "Reasoning must contain prelude text");
            assertTrue(stepEntry.getReasoning().contains("The search input field is visible on the page"), "Reasoning must contain continuation text");

            // Verify HTML Report file
            final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");
            assertTrue(Files.exists(htmlPath), "HTML report file must exist");
            final String html = Files.readString(htmlPath);
            assertTrue(html.contains("continuation-badge"), "HTML must contain continuation-badge CSS class");
            assertTrue(html.contains("🔄 MULTI-STAGE"), "HTML must display 🔄 MULTI-STAGE badge");
            assertTrue(html.contains("badge-phase"), "HTML must contain badge-phase CSS class");
            assertTrue(html.contains(".badge-phase.prelude"), "HTML must style prelude phase badge in CSS");
            assertTrue(html.contains(".badge-phase.continuation"), "HTML must style continuation phase badge in CSS");
            assertTrue(html.contains(".badge-phase.judge"), "HTML must style judge phase badge in CSS");
            assertFalse(html.contains(".badge-phase.pesap"), "HTML must not contain pesap phase badge CSS");
            assertTrue(html.contains("PRELUDE"), "HTML must contain PRELUDE action in embedded dataset");
            assertTrue(html.contains("CONTINUATION"), "HTML must contain CONTINUATION action in embedded dataset");
            assertTrue(html.contains("tabNotesCount"), "HTML must contain tabNotesCount badge");
            assertTrue(html.contains("The search input field is hidden initially"), "HTML dataset must contain prelude reasoning");
            assertTrue(html.contains("The search input field is visible on the page"), "HTML dataset must contain continuation reasoning");
            assertTrue(html.contains("function parseJsonResponse(raw)"), "HTML script must define parseJsonResponse function");
            assertTrue(html.contains("function escapeAttr(str)"), "HTML script must define escapeAttr function");
            assertFalse(html.contains("escapeAttr(pTitle)"), "HTML script must not call escapeAttr(pTitle)");

            // Verify Markdown Report file
            final Path mdPath = reportDir.resolve(listener.getLastBaseFileName() + ".md");
            assertTrue(Files.exists(mdPath), "Markdown report file must exist");
            final String md = Files.readString(mdPath);
            assertTrue(md.contains("- **Multi-Stage Continuation:** `🔄 true (CONTINUE)`"), "Markdown must include Multi-Stage Continuation step property");
            assertTrue(md.contains("| Phase |"), "Markdown actions table must include dynamic Phase column");
            assertTrue(md.contains("| `CLICK` | `PRELUDE` |"), "Markdown must show PRELUDE action in table");
            assertTrue(md.contains("| `TYPE` | `CONTINUATION` |"), "Markdown must show CONTINUATION action in table");
            assertTrue(md.contains("- **Prelude:**"), "Markdown must contain Prelude reasoning label");
            assertTrue(md.contains("- **Continuation:**"), "Markdown must contain Continuation reasoning label");

            // Verify JSON Report file
            final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");
            assertTrue(Files.exists(jsonPath), "JSON report file must exist");
            final ObjectMapper mapper = new ObjectMapper();
            final JsonNode root = mapper.readTree(Files.readString(jsonPath));
            final JsonNode stepsNode = root.get("steps");
            assertNotNull(stepsNode);
            assertTrue(stepsNode.get(0).get("multiStage").asBoolean(), "JSON step entry must have multiStage = true");
            final JsonNode actionsNode = stepsNode.get(0).get("actions");
            assertEquals("PRELUDE", actionsNode.get(0).get("phase").asText(), "JSON action 0 must have phase = PRELUDE");
            assertEquals("CONTINUATION", actionsNode.get(1).get("phase").asText(), "JSON action 1 must have phase = CONTINUATION");
            assertEquals("CONTINUATION", actionsNode.get(2).get("phase").asText(), "JSON action 2 must have phase = CONTINUATION");
            final JsonNode reasoningsNode = stepsNode.get(0).get("reasonings");
            assertNotNull(reasoningsNode, "JSON must contain reasonings list");
            assertEquals(2, reasoningsNode.size(), "JSON must contain 2 reasonings");

            final File realJsonFile = new File("target/ai-results/BlogTest_bruteforceSearch_20260905-002554.json");
            if (realJsonFile.exists())
            {
                final TestExecutionReport realReport = mapper.readValue(realJsonFile, TestExecutionReport.class);
                final String realHtml = new HtmlReportGenerator().generate(realReport);
                Files.writeString(Path.of("target/ai-results/BlogTest_bruteforceSearch_20260905-002554.html"), realHtml);
            }
            final File realJsonFile0107 = new File("target/ai-results/BlogTest_bruteforceSearch_20260905-010740.json");
            if (realJsonFile0107.exists())
            {
                final TestExecutionReport realReport0107 = mapper.readValue(realJsonFile0107, TestExecutionReport.class);
                final String realHtml0107 = new HtmlReportGenerator().generate(realReport0107);
                Files.writeString(Path.of("target/ai-results/BlogTest_bruteforceSearch_20260905-010740.html"), realHtml0107);
            }
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    @DisplayName("Verify that multi-turn LLM calls do not duplicate the system prompt in the userPrompt section")
    public void testMultiTurnLlmCallDoesNotDuplicateSystemPromptInUserPrompt()
    {
        final Path reportDir = this.tempFolder.resolve("multi-turn-report");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final PlaybookStep step = new PlaybookStep("Submit payment form");
        bus.dispatch(new StepStartedEvent(step, 0));

        final ChatMessage sysMsg = ChatMessage.system("YOU ARE A PLAYBOOK EXECUTION AGENT.");
        final ChatMessage userMsg = ChatMessage.user("Perform step #1 now.");
        final ChatMessage asstMsg = ChatMessage.assistant("Clicking submit button");
        final ChatMessage toolMsg = ChatMessage.tool("call_1", "browser_click", "{\"status\":\"SUCCESS\"}");

        final LlmRequest multiTurnReq = new LlmRequest(
            List.of(sysMsg, userMsg, asstMsg, toolMsg),
            Collections.emptyList(),
            0.0,
            30,
            ReasoningEffort.LOW
        );
        final LlmResponse resp = new LlmResponse("Complete", new TokenUsage(100, 20, 120, 0), "gemini-flash");

        bus.dispatch(new LlmRequestSentEvent(multiTurnReq, "ACTION"));
        bus.dispatch(new LlmResponseReceivedEvent(multiTurnReq, resp, 150, "ACTION"));
        bus.dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SUCCESS));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report, "Report should be generated.");
        assertFalse(report.getLlmCalls().isEmpty(), "LLM call should be captured.");

        final TestExecutionReport.ReportLlmCallEntry callEntry = report.getLlmCalls().get(0);
        assertEquals("YOU ARE A PLAYBOOK EXECUTION AGENT.", callEntry.getSystemPrompt(),
            "System prompt should be captured in systemPrompt field.");
        assertFalse(callEntry.getUserPrompt().contains("ChatMessage[SYSTEM]"),
            "User prompt section must NOT contain ChatMessage[SYSTEM].");
        assertFalse(callEntry.getUserPrompt().contains("YOU ARE A PLAYBOOK EXECUTION AGENT."),
            "User prompt section must NOT contain duplicate system prompt.");
        assertTrue(callEntry.getUserPrompt().contains("ChatMessage[USER]:\nPerform step #1 now."),
            "User prompt section must contain user turn.");
        assertTrue(callEntry.getUserPrompt().contains("ChatMessage[ASSISTANT]:\nClicking submit button"),
            "User prompt section must contain assistant turn.");
        assertTrue(callEntry.getUserPrompt().contains("ChatMessage[TOOL (tool=browser_click, id=call_1)]:\n{\"status\":\"SUCCESS\"}"),
            "User prompt section must contain tool turn.");
    }

    @Test
    @DisplayName("Verify Visual RCA explanation is stored once and not propagated as step error across previous or subsequent steps")
    public void testVisualRcaSingleRenderingAndStepStatusResolution(@TempDir final Path reportDir) throws Exception
    {
        final ExecutionEventBus bus = new ExecutionEventBus();
        final PreliminaryReportListener listener = new PreliminaryReportListener(
            reportDir,
            EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON),
            true
        );
        bus.registerListener(listener);

        final PlaybookStep step0 = new PlaybookStep("Open homepage");
        final PlaybookStep step1 = new PlaybookStep("Click product");
        final PlaybookStep step2 = new PlaybookStep("Check cart total");

        // Step 0 starts and finishes
        bus.dispatch(new StepStartedEvent(step0, 0));
        bus.dispatch(new StepFinishedEvent(step0, PlaybookStepStatus.SUCCESS));

        // Step 1 starts (not explicitly finished with StepFinishedEvent, simulating live execution before next step starts)
        bus.dispatch(new StepStartedEvent(step1, 1));

        // Step 2 starts (StepStartedEvent auto-advances step 1 to SUCCESS)
        bus.dispatch(new StepStartedEvent(step2, 2));

        // Error occurs during Step 2 without StepFinishedEvent
        final String visualRcaMessage = "Visual RCA analysis: The test failed because the expected dollar symbol ($) was not found.";
        bus.dispatch(new DiagnosticErrorEvent(visualRcaMessage, new AssertionError("Element not found: cart total")));

        // Session finishes
        bus.dispatch(new SessionFinishedEvent(2000, false, List.of()));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertFalse(report.isSuccess());
        assertEquals("The test failed because the expected dollar symbol ($) was not found.", report.getVisualRcaExplanation());
        assertEquals("Element not found: cart total", report.getFailureReason());

        final List<TestExecutionReport.ReportStepEntry> steps = report.getSteps();
        assertEquals(3, steps.size());
        assertEquals("SUCCESS", steps.get(0).getStatus());
        assertEquals(null, steps.get(0).getFailureReason());

        assertEquals("SUCCESS", steps.get(1).getStatus());
        assertEquals(null, steps.get(1).getFailureReason());

        assertEquals("FAILED", steps.get(2).getStatus());
        assertEquals("Element not found: cart total", steps.get(2).getFailureReason());

        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");
        assertTrue(Files.exists(htmlPath));
        final String html = Files.readString(htmlPath);

        // Visual RCA explanation should appear in the visual RCA section
        assertTrue(html.contains("Visual Root Cause Analysis (RCA)"), "HTML must contain Visual RCA section");
        assertTrue(html.contains("visual-rca-box"), "HTML must contain visual-rca-box");

        // Check that visual RCA message does not appear as a step card error banner
        assertFalse(html.contains("Visual RCA analysis: The test failed"), "Prefix should be stripped and not in step card error");

        // Ensure the explanation text appears exactly once in the document
        final String needle = "The test failed because the expected dollar symbol ($) was not found.";
        final int firstPos = html.indexOf(needle);
        final int lastPos = html.lastIndexOf(needle);
        assertTrue(firstPos >= 0, "HTML must contain Visual RCA explanation text");
        assertEquals(firstPos, lastPos, "Visual RCA explanation text must appear exactly ONCE in HTML report");
    }

    @Test
    public void testFailureReasonWithEmbeddedRcaRendersRubricCard(@TempDir final Path reportDir) throws Exception
    {
        final ExecutionEventBus bus = new ExecutionEventBus();
        final PreliminaryReportListener listener = new PreliminaryReportListener(
            reportDir,
            EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.MARKDOWN),
            true
        );
        bus.registerListener(listener);

        final PlaybookStep step1 = new PlaybookStep("Navigate to Wikipedia");
        bus.dispatch(new StepStartedEvent(step1, 0));

        final String rawFailureWithRca = """
            no such element: Unable to locate element: {"method":"css selector","selector":"#selectLanguage"}

            Visual Root Cause Analysis (RCA):
            **Root Cause Analysis:**

            The test failed due to an incorrect locator selector ({#selectLanguage}). English language options are visibly present and accessible.

            ### Diagnostic Rubrics
            - **Target Presence Check:** `[FOUND]` The target language option is visibly rendered on the page in multiple locations.
            - **Form & Validation Check:** `[CLEAN]` No validation bubbles or errors are present.
            - **Navigation & Flow State:** `[STUCK]` The test execution halted on landing page.
            - **Action Obstruction Check:** `[CLEAR]` The user interface is completely visible and unobstructed.
            """;

        bus.dispatch(new DiagnosticErrorEvent(rawFailureWithRca));
        bus.dispatch(new SessionFinishedEvent(1500, false, List.of()));

        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");
        assertTrue(Files.exists(htmlPath));
        final String html = Files.readString(htmlPath);

        assertTrue(html.contains("Visual Root Cause Analysis (RCA)"), "HTML report must contain Visual RCA section");
        assertTrue(html.contains("visual-rca-box"), "HTML report must contain visual-rca-box");
        assertTrue(html.contains("Target Presence Check"), "HTML report must contain Target Presence Check rubric card");
        assertTrue(html.contains("FOUND"), "HTML report must render rubric score badge FOUND");
        assertTrue(html.contains("STUCK"), "HTML report must render rubric score badge STUCK");
        assertTrue(html.contains("pill-pass"), "HTML report must contain pill-pass badge class");
        assertTrue(html.contains("pill-fail"), "HTML report must contain pill-fail badge class");
        assertTrue(html.contains("no such element: Unable to locate element"), "HTML must contain clean error message");

        final Path mdPath = reportDir.resolve(listener.getLastBaseFileName() + ".md");
        assertTrue(Files.exists(mdPath));
        final String md = Files.readString(mdPath);
        assertTrue(md.contains("Visual Root Cause Analysis (RCA)"), "Markdown report must contain Visual RCA section");
        assertTrue(md.contains("Diagnostic Rubrics"), "Markdown report must contain Diagnostic Rubrics");
    }

    @Test
    public void testVisualRcaTokensAreNotDoubleCountedAsStandardActionTokens(@TempDir final Path reportDir) throws Exception
    {
        final ExecutionEventBus bus = new ExecutionEventBus();
        final PreliminaryReportListener listener = new PreliminaryReportListener(
            reportDir,
            EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON),
            true
        );
        bus.registerListener(listener);

        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ctx.getTransientData().put(ExecutionContext.KEY_RCA_TOKEN_USAGE, new TokenUsage(517, 53, 570, 0));
        ctx.getTransientData().put(ExecutionContext.KEY_RCA_CALL_COUNT, 1);
        ctx.getTransientData().put(ExecutionContext.KEY_VISUAL_RCA_SUMMARY, "Flag was US instead of DE");
        ExecutionContext.setActiveContext(ctx);

        try
        {
            final PlaybookStep step = new PlaybookStep("Check flag");
            bus.dispatch(new StepStartedEvent(step, 0));

            // Only a single VISUAL_RCA LLM call is recorded
            final LlmRequest rcaReq = new LlmRequest("Visual RCA", "Analyze screenshot", Collections.emptyList(), null, 0.0, 30);
            final LlmResponse rcaResp = new LlmResponse("{\"explanation\":\"Flag was US instead of DE\"}", new TokenUsage(517, 53, 570, 0), "gemini-3.5-flash-lite");
            bus.dispatch(new LlmRequestSentEvent(rcaReq, "VISUAL_RCA"));
            bus.dispatch(new LlmResponseReceivedEvent(rcaReq, rcaResp, 300, "VISUAL_RCA"));

            bus.dispatch(new StepFinishedEvent(step, PlaybookStepStatus.FAILED));
            bus.dispatch(new SessionFinishedEvent(1000, false, List.of()));

            final TestExecutionReport report = listener.getReport();
            assertNotNull(report);
            final TestExecutionReport.ReportMetrics metrics = report.getMetrics();
            assertNotNull(metrics);

            // Action usage must be 0 calls and 0 tokens!
            assertNotNull(metrics.getAction());
            assertEquals(0, metrics.getAction().getCalls(), "Action calls must be 0 when only VISUAL_RCA executed");
            assertEquals(0, metrics.getAction().getInputTokens(), "Action input tokens must be 0");
            assertEquals(0, metrics.getAction().getOutputTokens(), "Action output tokens must be 0");

            // Visual RCA usage must be 1 call with 517 in and 53 out
            assertNotNull(metrics.getVisualRca());
            assertEquals(1, metrics.getVisualRca().getCalls(), "Visual RCA calls must be 1");
            assertEquals(517, metrics.getVisualRca().getInputTokens());
            assertEquals(53, metrics.getVisualRca().getOutputTokens());

            // Total must be 1 call, 570 tokens (not 2 calls, 1140 tokens!)
            assertEquals(1, metrics.getTotalLlmCalls(), "Total LLM calls must be exactly 1");
            assertEquals(570, metrics.getTotalTokens(), "Total tokens must be exactly 570");
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    @DisplayName("Verify PreliminaryReportListener populates test tags from execution context transient data")
    public void testPopulateContextMetadataExtractsTestTags(@TempDir final Path tempDir)
    {
        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ctx.getTransientData().put("testClass", "org.neodymium.ai.integration.verla.search.judge.SearchJudgeTest");
        ctx.getTransientData().put("testMethod", "liveAllDataSets");
        ctx.getTransientData().put("testTags", List.of("integration", "verla", "mode:judge"));
        ExecutionContext.setActiveContext(ctx);

        try
        {
            final ExecutionEventBus bus = new ExecutionEventBus();
            final PreliminaryReportListener listener = new PreliminaryReportListener(tempDir, EnumSet.of(DiskReportFormat.JSON), true);
            bus.registerListener(listener);

            bus.dispatch(new SessionFinishedEvent(500, true, Collections.emptyList()));

            final TestExecutionReport report = listener.getReport();
            assertNotNull(report);
            assertEquals("org.neodymium.ai.integration.verla.search.judge.SearchJudgeTest", report.getTestClass());
            assertEquals("liveAllDataSets", report.getTestMethod());
            assertEquals(List.of("integration", "verla", "mode:judge"), report.getTags());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    @DisplayName("Verify that when a step fails before actions run, verificationResult is suppressed and sub-steps are marked SKIPPED with 0 duration")
    public void testStepGateFailureSuppressesVerificationResultAndMarksSubStepsAborted(@TempDir final Path tempDir)
    {
        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(ctx);

        try
        {
            final ExecutionEventBus bus = new ExecutionEventBus();
            final PreliminaryReportListener listener = new PreliminaryReportListener(tempDir, EnumSet.of(DiskReportFormat.JSON), true);
            bus.registerListener(listener);

            final PlaybookStep parentStep = new PlaybookStep("Locate third product card and add to cart");
            parentStep.setDurationMs(5500L);
            parentStep.setFailureReason("Coordinate SSIM tile mismatch (score: 0.79 < 0.95)");

            // Live recording had successful verification result
            final VerificationResult.OverallVerdict overall = new VerificationResult.OverallVerdict(true, "All good");
            final VerificationResult verifResult = new VerificationResult(null, overall);
            parentStep.setVerificationResult(verifResult);

            final PlaybookStep sub1 = new PlaybookStep("Hover over card");
            sub1.setStatus(PlaybookStepStatus.SUCCESS);
            sub1.setDurationMs(15000L);

            final PlaybookStep sub2 = new PlaybookStep("Click add to cart");
            sub2.setStatus(PlaybookStepStatus.SUCCESS);
            sub2.setDurationMs(15000L);

            parentStep.getSubSteps().add(sub1);
            parentStep.getSubSteps().add(sub2);

            bus.dispatch(new StepStartedEvent(parentStep, 0));
            // Failed at pre-action gate
            bus.dispatch(new StepFinishedEvent(parentStep, PlaybookStepStatus.FAILED));

            final TestExecutionReport report = listener.getReport();
            assertNotNull(report);
            assertEquals(1, report.getSteps().size());
            final TestExecutionReport.ReportStepEntry stepEntry = report.getSteps().get(0);
            assertEquals("FAILED", stepEntry.getStatus());
            // Stale verificationResult from live recording MUST be suppressed
            assertNull(stepEntry.getVerificationResult(), "Failed step must not retain verificationResult");

            // Sub-steps must be NOT RUN, not SUCCESS, and durations must be 0 ms
            assertEquals(2, stepEntry.getSubSteps().size());
            final TestExecutionReport.ReportStepEntry subEntry1 = stepEntry.getSubSteps().get(0);
            final TestExecutionReport.ReportStepEntry subEntry2 = stepEntry.getSubSteps().get(1);

            assertEquals("NOT RUN", subEntry1.getStatus());
            assertEquals(0L, subEntry1.getDurationMs(), "Unexecuted sub-step duration must be 0 ms");
            assertNull(subEntry1.getFailureReason());
            assertNotNull(subEntry1.getNotRunReason());

            assertEquals("NOT RUN", subEntry2.getStatus());
            assertEquals(0L, subEntry2.getDurationMs(), "Unexecuted sub-step duration must be 0 ms");
            assertNull(subEntry2.getFailureReason(), "Trailing sub-step must not be falsely blamed for gate failure");
            assertNotNull(subEntry2.getNotRunReason());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    @DisplayName("Verify failed step retains failing verificationResult when failOnError fails verification")
    public void testFailedStepRetainsFailingVerificationResult(@TempDir final Path tempDir)
    {
        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(ctx);

        try
        {
            final ExecutionEventBus bus = new ExecutionEventBus();
            final PreliminaryReportListener listener = new PreliminaryReportListener(tempDir, EnumSet.of(DiskReportFormat.JSON), true);
            bus.registerListener(listener);

            final PlaybookStep failedVerifStep = new PlaybookStep("Verify order confirmation");
            failedVerifStep.setStatus(PlaybookStepStatus.FAILED);
            failedVerifStep.setFailed(true);
            final VerificationResult.Rubrics rubrics = new VerificationResult.Rubrics(
                new VerificationResult.RubricItem("Confirmation message missing", "FAIL"),
                new VerificationResult.RubricItem("Page unchanged", "FAIL"),
                new VerificationResult.RubricItem("No system alert", "PASS")
            );
            final VerificationResult.OverallVerdict verdict = new VerificationResult.OverallVerdict(false, "Order confirmation was not displayed");
            failedVerifStep.setVerificationResult(new VerificationResult(rubrics, verdict));

            bus.dispatch(new StepStartedEvent(failedVerifStep, 0));
            bus.dispatch(new StepFinishedEvent(failedVerifStep, PlaybookStepStatus.FAILED));

            final TestExecutionReport report = listener.getReport();
            assertNotNull(report);
            assertEquals(1, report.getSteps().size());
            final TestExecutionReport.ReportStepEntry stepEntry = report.getSteps().get(0);
            assertEquals("FAILED", stepEntry.getStatus());
            assertNotNull(stepEntry.getVerificationResult(), "Failed step must retain failing verificationResult");
            assertFalse(stepEntry.getVerificationResult().passed());
            assertEquals("Order confirmation was not displayed", stepEntry.getVerificationResult().getOverallVerdict().summary());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    @DisplayName("Verify HtmlIndexReportGenerator omits tag pills from table rows for compact layout while keeping them in search attribute")
    public void testHtmlIndexReportGeneratorRendersTags(@TempDir final Path testDir) throws Exception
    {
        final TestExecutionReport report = new TestExecutionReport();
        report.setTestClass("org.neodymium.ai.integration.verla.search.judge.SearchJudgeTest");
        report.setTestMethod("liveAllDataSets");
        report.setTestName("Search Test");
        report.setStatus("PASSED");
        report.setSuccess(true);
        report.setStartTimeMs(System.currentTimeMillis());
        report.addTag("integration");
        report.addTag("mode:judge");

        final HtmlIndexReportGenerator generator = new HtmlIndexReportGenerator();
        generator.updateIndex(testDir, report, "SearchJudgeTest_liveAllDataSets_20260916-184607");

        final Path indexPath = testDir.resolve("index.html");
        assertTrue(Files.exists(indexPath), "index.html must be generated");
        final String indexHtml = Files.readString(indexPath, StandardCharsets.UTF_8);
        assertFalse(indexHtml.contains("tag-pill"),
            "Index must not contain visible tag pills in table row for compact overview");
        assertTrue(indexHtml.contains("data-search=\"") && indexHtml.contains("mode:judge"),
            "Index table row data-search attribute must include tags for client filtering");
        assertTrue(indexHtml.contains("<div class=\"test-meta-line\" title=\"org.neodymium.ai.integration.verla.search.judge.SearchJudgeTest#liveAllDataSets\">org.neodymium.ai.integration.verla.search.judge</div>"),
            "Index table row subtitle must display package path instead of duplicate simple class/method");
        assertFalse(indexHtml.contains(">SearchJudgeTest#liveAllDataSets<"),
            "Index table row subtitle must not redundantly duplicate simple class name and method");
    }

    @Test
    @DisplayName("Verify HtmlIndexReportGenerator renders marker badge next to execution mode when test used markers")
    public void testHtmlIndexReportGeneratorRendersMarkerBadge(@TempDir final Path testDir) throws Exception
    {
        final TestExecutionReport report = new TestExecutionReport();
        report.setTestClass("org.neodymium.ai.integration.sandbox.mock.VisualMarkersSandboxMockTest");
        report.setTestMethod("testVisualMarkersLive");
        report.setTestName("Visual Markers Sandbox Test");
        report.setExecutionMode("LIVE");
        report.setStatus("PASSED");
        report.setSuccess(true);
        report.setStartTimeMs(System.currentTimeMillis());

        final TestExecutionReport.ReportStepEntry step0 = new TestExecutionReport.ReportStepEntry(0, "Click marker button");
        step0.setStatus("PASSED");
        step0.setMarker(true);
        report.addStep(step0);

        final HtmlIndexReportGenerator generator = new HtmlIndexReportGenerator();
        generator.updateIndex(testDir, report, "VisualMarkersSandboxMockTest_testVisualMarkersLive_20261003-120000");

        final Path indexPath = testDir.resolve("index.html");
        assertTrue(Files.exists(indexPath), "index.html must be generated");
        final String indexHtml = Files.readString(indexPath, StandardCharsets.UTF_8);

        assertTrue(indexHtml.contains("<span class=\"mode-badge\""),
            "Index must contain execution mode badge");
        assertTrue(indexHtml.contains("<span class=\"marker-badge\"") && indexHtml.contains("🎯 MARKER</span>"),
            "Index must contain marker badge next to execution mode when test executed with markers");
    }

    @Test
    public void testSubStepActionsAndScreenshotsPopulatedInReport() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-substep-actions");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final PlaybookStep parent = new PlaybookStep("Locate product card:");
        final PlaybookStep sub1 = new PlaybookStep("Hover over it");
        final Action act1 = new Action("HOVER", "article[data-ai=\"xc1\"]", Collections.emptyList(), "Hover product", "Hover");
        sub1.setActions(List.of(act1));
        sub1.setParent(parent);

        final PlaybookStep sub2 = new PlaybookStep("Click it");
        final Action act2 = new Action("CLICK", "button[data-ai=\"xc2\"]", Collections.emptyList(), "Click button", "Click");
        sub2.setActions(List.of(act2));
        sub2.setParent(parent);

        parent.setSubSteps(List.of(sub1, sub2));

        bus.dispatch(new StepStartedEvent(parent, 0));
        bus.dispatch(new StepStartedEvent(sub1, 0));
        bus.dispatch(new ActionExecutedEvent(act1, true));
        bus.dispatch(new StepFinishedEvent(sub1, PlaybookStepStatus.SUCCESS));

        bus.dispatch(new StepStartedEvent(sub2, 1));
        bus.dispatch(new ActionExecutedEvent(act2, true));
        bus.dispatch(new StepFinishedEvent(sub2, PlaybookStepStatus.SUCCESS));

        bus.dispatch(new StepFinishedEvent(parent, PlaybookStepStatus.SUCCESS));
        bus.dispatch(new SessionFinishedEvent(1000, true));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertEquals(1, report.getSteps().size());
        final TestExecutionReport.ReportStepEntry parentEntry = report.getSteps().get(0);
        assertEquals(2, parentEntry.getSubSteps().size());

        final TestExecutionReport.ReportStepEntry subEntry1 = parentEntry.getSubSteps().get(0);
        assertEquals(1, subEntry1.getActions().size());
        assertEquals("HOVER", subEntry1.getActions().get(0).getType());

        final TestExecutionReport.ReportStepEntry subEntry2 = parentEntry.getSubSteps().get(1);
        assertEquals(1, subEntry2.getActions().size());
        assertEquals("CLICK", subEntry2.getActions().get(0).getType());
    }

    @Test
    public void testAbortiveFailurePreservesSubStepStatusWithoutFabricatedSuccess() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-abortive-failure");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final PlaybookStep parent = new PlaybookStep("Locate the promo code input field:");
        parent.setFailureReason("Token budget exceeded: TOTAL budget breached (consumed: 100142, limit: 100000)");

        final PlaybookStep sub1 = new PlaybookStep("Clear content");
        final Action act1 = new Action("CLEAR", "#promo", Collections.emptyList(), "Clear input", "Clear");
        sub1.setActions(List.of(act1));
        sub1.setParent(parent);

        final PlaybookStep sub2 = new PlaybookStep("Type FREEGIFT");
        final Action act2 = new Action("FILL", "#promo", List.of("FREEGIFT"), "Type promo", "Type");
        sub2.setActions(List.of(act2));
        sub2.setParent(parent);

        final PlaybookStep sub3 = new PlaybookStep("Submit the promo code form");
        final Action act3 = new Action("CLICK", "#apply-promo", Collections.emptyList(), "Click apply", "Click");
        sub3.setActions(List.of(act3));
        sub3.setParent(parent);

        final PlaybookStep sub4 = new PlaybookStep("Assert that a line item 'Free Bonus Gift' (bug) is added to the cart");
        sub4.setBug(true);
        sub4.setActions(Collections.emptyList());
        sub4.setParent(parent);

        parent.setSubSteps(List.of(sub1, sub2, sub3, sub4));

        bus.dispatch(new StepStartedEvent(parent, 0));
        bus.dispatch(new StepFinishedEvent(parent, PlaybookStepStatus.FAILED));
        bus.dispatch(new SessionFinishedEvent(5000, false));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertEquals(1, report.getSteps().size());
        final TestExecutionReport.ReportStepEntry parentEntry = report.getSteps().get(0);
        assertEquals("FAILED", parentEntry.getStatus());
        assertEquals(4, parentEntry.getSubSteps().size());

        assertEquals("SUCCESS", parentEntry.getSubSteps().get(0).getStatus());
        assertEquals("SUCCESS", parentEntry.getSubSteps().get(1).getStatus());
        assertEquals("SUCCESS", parentEntry.getSubSteps().get(2).getStatus());

        final TestExecutionReport.ReportStepEntry subEntry4 = parentEntry.getSubSteps().get(3);
        assertEquals("FAILED", subEntry4.getStatus());
        assertNotNull(subEntry4.getFailureReason());
        assertTrue(subEntry4.getFailureReason().contains("Token budget exceeded"));
    }

    @Test
    public void testHealedActionEventWithCanonicalAndResolvedSelectors() throws IOException
    {
        final Path reportDir = this.tempFolder.resolve("healed-action-report");
        Files.createDirectories(reportDir);

        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.MARKDOWN, DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final PlaybookStep step = new PlaybookStep("Apply discount code");
        bus.dispatch(new StepStartedEvent(step, 0));

        final Action canonicalAction = new Action("FILL", "#coupon-input", List.of("SAVE10"), "Enter coupon", "Target original coupon field");
        final Action healedAction = new Action("FILL", "#input_dyn_84920", List.of("SAVE10"), "Enter coupon", "Target original coupon field");

        bus.dispatch(new ActionExecutedEvent(canonicalAction, healedAction, true, true));
        bus.dispatch(new StepFinishedEvent(step, PlaybookStepStatus.HEALED));
        bus.dispatch(new SessionFinishedEvent(1200, true));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertEquals(1, report.getMetrics().getHealedSteps(), "Metrics must count 1 healed step");
        assertEquals(1, report.getSteps().size());

        final TestExecutionReport.ReportStepEntry stepEntry = report.getSteps().get(0);
        assertEquals("HEALED", stepEntry.getStatus());
        assertTrue(stepEntry.isHealed());
        assertEquals(1, stepEntry.getActions().size());

        final TestExecutionReport.ReportActionEntry actionEntry = stepEntry.getActions().get(0);
        assertTrue(actionEntry.isHealed(), "Action entry must be flagged as healed");
        assertEquals("#coupon-input", actionEntry.getTarget(), "Target must be canonical recorded selector");
        assertEquals("#input_dyn_84920", actionEntry.getResolvedTarget(), "Resolved target must be runtime healed selector");
        assertEquals("#coupon-input", actionEntry.getExpectedTarget(), "Expected target must be recorded canonical selector");

        // Verify HTML report rendering contains the healed intel marker and status-heal class
        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");
        assertTrue(Files.exists(htmlPath), "HTML report file must be written");
        final String htmlContent = Files.readString(htmlPath, StandardCharsets.UTF_8);
        assertTrue(htmlContent.contains("action-healed-note"), "HTML must contain action-healed-note CSS class");
        assertTrue(htmlContent.contains("🧬 Healed from:"), "HTML must contain healed marker label");
        assertTrue(htmlContent.contains("status-heal"), "HTML must contain status-heal styling");
    }

    @Test
    public void testOnStepFinishedPropagatesDynamicMarkerAndVisualFlags() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-dynamic-markers");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final PlaybookStep step = new PlaybookStep("Select size via visual marker");
        bus.dispatch(new StepStartedEvent(step, 0));

        // Dynamically toggle marker and visual flags mid-step (e.g. LLM invoked mark_elements)
        step.setMarker(true);
        step.setFullPage(true);

        bus.dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SUCCESS));
        bus.dispatch(new SessionFinishedEvent(500, true));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertEquals(1, report.getSteps().size());

        final TestExecutionReport.ReportStepEntry entry = report.getSteps().get(0);
        assertTrue(entry.isMarker(), "Step entry must propagate dynamic marker flag from PlaybookStep onStepFinished");
        assertTrue(entry.isVisual(), "Step entry must propagate dynamic visual flag from PlaybookStep onStepFinished");

        final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");
        assertTrue(Files.exists(htmlPath), "HTML report file must be written");
        final String htmlContent = Files.readString(htmlPath, StandardCharsets.UTF_8);
        assertTrue(htmlContent.contains("🎯 MARKER"), "HTML report must display 🎯 MARKER badge for dynamically marked steps");
    }

    @Test
    public void testActivePropertiesPopulatedAndMasked() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-active-properties");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        // Set a custom property and a secret property
        System.setProperty("neodymium.test.customKey", "testValue123");
        System.setProperty("neodymium.ai.apiKey.mockTest", "mock-secret-key-123");

        try
        {
            final PlaybookStep step = new PlaybookStep("Simple step");
            bus.dispatch(new StepStartedEvent(step, 0));
            bus.dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SUCCESS));
            bus.dispatch(new SessionFinishedEvent(200, true));

            final TestExecutionReport report = listener.getReport();
            assertNotNull(report);
            final Map<String, String> props = report.getActiveProperties();
            assertNotNull(props);
            assertFalse(props.isEmpty(), "Active properties should be populated from Neodymium/System properties");

            assertTrue(props.containsKey("neodymium.test.customKey"), "Must contain neodymium.test.customKey");
            assertEquals("testValue123", props.get("neodymium.test.customKey"));

            assertTrue(props.containsKey("neodymium.ai.apiKey.mockTest"), "Must contain sensitive property key");
            assertEquals("••••••••", props.get("neodymium.ai.apiKey.mockTest"), "Sensitive apiKey value must be masked");

            final Path htmlPath = reportDir.resolve(listener.getLastBaseFileName() + ".html");
            assertTrue(Files.exists(htmlPath), "HTML report file must exist");
            final String html = Files.readString(htmlPath, StandardCharsets.UTF_8);
            assertTrue(html.contains("⚙️ Active Run Properties ("), "HTML report must contain active properties section");
            assertTrue(html.contains("neodymium.test.customKey"), "HTML report must list property key");
            assertTrue(html.contains("testValue123"), "HTML report must list property value");
            assertTrue(html.contains("••••••••"), "HTML report must display masked value for apiKey");
            assertFalse(html.contains("mock-secret-key-123"), "HTML report must NEVER leak raw secret value");
        }
        finally
        {
            System.clearProperty("neodymium.test.customKey");
            System.clearProperty("neodymium.ai.apiKey.mockTest");
        }
    }

    @Test
    @DisplayName("Verify that multi-session executions accumulate steps and re-flush final failure status to disk")
    public void testMultiSessionExecuteAccumulatesStepsAndFlushesFinalFailure() throws IOException
    {
        final Path reportDir = this.tempFolder.resolve("multi-session-reports");
        Files.createDirectories(reportDir);

        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.JSON, DiskReportFormat.HTML, DiskReportFormat.MARKDOWN));
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        // Phase 1: Step 1 executes and finishes successfully
        final PlaybookStep step1 = new PlaybookStep("Step 1 - Login");
        bus.dispatch(new StepStartedEvent(step1, 0));
        bus.dispatch(new StepFinishedEvent(step1, PlaybookStepStatus.SUCCESS));
        bus.dispatch(new SessionFinishedEvent(100, true));

        final String initialBaseFileName = listener.getLastBaseFileName();
        assertNotNull(initialBaseFileName);
        final Path jsonPath = reportDir.resolve(initialBaseFileName + ".json");
        assertTrue(Files.exists(jsonPath), "JSON report must exist after phase 1");

        final ObjectMapper mapper = new ObjectMapper();
        final JsonNode initialJson = mapper.readTree(Files.readString(jsonPath, StandardCharsets.UTF_8));
        assertEquals("PASSED", initialJson.path("status").asText());
        assertEquals(1, initialJson.path("steps").size());

        // Phase 2: Step 2 executes in a second session block and fails
        final PlaybookStep step2 = new PlaybookStep("Step 2 - Unlock case");
        bus.dispatch(new StepStartedEvent(step2, 1));
        bus.dispatch(new DiagnosticErrorEvent("Failed to find unlock button", new RuntimeException("Element not found")));
        bus.dispatch(new StepFinishedEvent(step2, PlaybookStepStatus.FAILED));
        bus.dispatch(new SessionFinishedEvent(150, false));

        assertEquals(initialBaseFileName, listener.getLastBaseFileName(), "Base file name should be reused across flushes");

        final JsonNode updatedJson = mapper.readTree(Files.readString(jsonPath, StandardCharsets.UTF_8));
        assertEquals("FAILED", updatedJson.path("status").asText(), "Report status must update to FAILED after phase 2 failure");
        assertFalse(updatedJson.path("success").asBoolean(), "Report success flag must be false");
        assertEquals(2, updatedJson.path("steps").size(), "Report must contain cumulative steps from both phases");
        assertNotNull(updatedJson.path("failureReason").asText(), "Failure reason must be recorded");

        final Path htmlPath = reportDir.resolve(initialBaseFileName + ".html");
        final String htmlContent = Files.readString(htmlPath, StandardCharsets.UTF_8);
        assertTrue(htmlContent.contains("FAILED"), "HTML report must reflect FAILED status");

        final Path mdPath = reportDir.resolve(initialBaseFileName + ".md");
        final String mdContent = Files.readString(mdPath, StandardCharsets.UTF_8);
        assertTrue(mdContent.contains("FAILED"), "Markdown report must reflect FAILED status");
    }

    @Test
    public void testSkippedRemainingCompositeStepDoesNotCorruptPreviousFailedStep() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("ai-reports-skipped-composite");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.JSON), true);

        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        // Step 0: Passes
        final PlaybookStep step0 = new PlaybookStep("Navigate to homepage");
        bus.dispatch(new StepStartedEvent(step0, 0));
        bus.dispatch(new StepFinishedEvent(step0, PlaybookStepStatus.SUCCESS));

        // Step 1: Fails with timeout
        final PlaybookStep step1 = new PlaybookStep("Allow all cookies.");
        step1.setFailureReason("Step timeout of 60s exceeded (elapsed: 66s) for instruction: \"Allow all cookies.\"");
        bus.dispatch(new StepStartedEvent(step1, 1));
        bus.dispatch(new StepFinishedEvent(step1, PlaybookStepStatus.FAILED));

        // Step 2 (composite step with substeps): Never started, skipped after step 1 failure
        final PlaybookStep step2Parent = new PlaybookStep("Add to cart");
        final PlaybookStep sub1 = new PlaybookStep("Open search field");
        sub1.setParent(step2Parent);
        final PlaybookStep sub2 = new PlaybookStep("Type product and press enter");
        sub2.setParent(step2Parent);
        step2Parent.setSubSteps(List.of(sub1, sub2));

        // StateMachineRunner dispatches StepFinishedEvent for skipped steps
        bus.dispatch(new StepFinishedEvent(step2Parent, PlaybookStepStatus.SKIPPED));
        bus.dispatch(new SessionFinishedEvent(1000, false));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertEquals(2, report.getSteps().size());

        final TestExecutionReport.ReportStepEntry reportStep1 = report.getSteps().get(1);
        assertEquals("Allow all cookies.", reportStep1.getInstruction());
        assertEquals("FAILED", reportStep1.getStatus());
        assertTrue(reportStep1.getSubSteps().isEmpty(), "Step 1 must NOT acquire substeps from skipped downstream step 2");
    }

    @Test
    @DisplayName("aggregateStepStats increments only the final context level per step when escalation occurs")
    public void testAggregateStepStatsIncrementsOnlyFinalContextLevelOnEscalation()
    {
        final Map<String, Integer> counts = new HashMap<>();

        // Step 1: Executed only at LEAN
        final StepStats stats1 = new StepStats("Navigate to URL", 1000L);
        stats1.addContextLevel("LEAN");
        final int esc1 = PreliminaryReportListener.aggregateStepStats(stats1, counts);

        assertEquals(0, esc1);
        assertEquals(1, counts.get("LEAN"));
        assertNull(counts.get("STANDARD"));

        // Step 2: Escalated from LEAN to STANDARD
        final StepStats stats2 = new StepStats("Allow all cookies.", 2000L);
        stats2.addContextLevel("LEAN");
        stats2.addContextLevel("STANDARD");
        final int esc2 = PreliminaryReportListener.aggregateStepStats(stats2, counts);

        assertEquals(1, esc2);
        // LEAN must remain 1, only STANDARD gets incremented
        assertEquals(1, counts.get("LEAN"));
        assertEquals(1, counts.get("STANDARD"));

        // Step 3: Multi-level escalation HINT -> MINIMAL -> STANDARD -> VISUAL
        final StepStats stats3 = new StepStats("Click hero CTA", 3000L);
        stats3.addContextLevel("HINT");
        stats3.addContextLevel("MINIMAL");
        stats3.addContextLevel("STANDARD");
        stats3.addContextLevel("VISUAL");
        final int esc3 = PreliminaryReportListener.aggregateStepStats(stats3, counts);

        assertEquals(3, esc3);
        assertEquals(1, counts.get("LEAN"));
        assertEquals(1, counts.get("STANDARD"));
        assertEquals(1, counts.get("VISUAL"));
        assertNull(counts.get("HINT"));
        assertNull(counts.get("MINIMAL"));
    }

    @Test
    @DisplayName("aggregateStepStats handles composite steps with sub-stats correctly")
    public void testAggregateStepStatsWithSubSteps()
    {
        final Map<String, Integer> counts = new HashMap<>();

        final StepStats parent = new StepStats("Checkout flow", 1000L);
        final StepStats child1 = new StepStats("Fill address", 1050L);
        child1.addContextLevel("MINIMAL");
        child1.addContextLevel("LEAN");

        final StepStats child2 = new StepStats("Select payment", 1100L);
        child2.addContextLevel("STANDARD");

        parent.getSubStats().add(child1);
        parent.getSubStats().add(child2);

        final int escalations = PreliminaryReportListener.aggregateStepStats(parent, counts);

        assertEquals(1, escalations);
        assertNull(counts.get("MINIMAL"));
        assertEquals(1, counts.get("LEAN"));
        assertEquals(1, counts.get("STANDARD"));
    }

    @Test
    @DisplayName("PreliminaryReportListener records only final context levels in report metrics on session finish")
    public void testPreliminaryReportListenerRecordsOnlyFinalContextLevelsInReportMetrics() throws IOException
    {
        final Path reportDir = tempFolder.resolve("ctx-level-report");
        Files.createDirectories(reportDir);

        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(ctx);

        final PlaybookStep step0 = new PlaybookStep("Navigate to homepage");
        bus.dispatch(new StepStartedEvent(step0, 0));
        bus.dispatch(new StepFinishedEvent(step0, PlaybookStepStatus.SUCCESS));

        final PlaybookStep step1 = new PlaybookStep("Allow all cookies.");
        bus.dispatch(new StepStartedEvent(step1, 1));
        bus.dispatch(new StepFinishedEvent(step1, PlaybookStepStatus.FAILED));

        final StepStats stats0 = new StepStats("Navigate to homepage", 1000L);
        stats0.addContextLevel("LEAN");

        final StepStats stats1 = new StepStats("Allow all cookies.", 2000L);
        stats1.addContextLevel("LEAN");
        stats1.addContextLevel("STANDARD");

        ctx.getTransientData().put("execution.stepStatsList", List.of(stats0, stats1));

        bus.dispatch(new SessionFinishedEvent(3000L, false));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertNotNull(report.getMetrics());

        final Map<String, Integer> contextLevelCounts = report.getMetrics().getContextLevelCounts();
        assertNotNull(contextLevelCounts);
        assertEquals(1, contextLevelCounts.get("LEAN"), "LEAN must only be counted for step 0, not incremented again for step 1 escalation");
        assertEquals(1, contextLevelCounts.get("STANDARD"), "STANDARD must only be counted once for step 1");
        assertEquals(1, report.getMetrics().getTotalEscalations(), "Total escalations must be 1");
    }

    @Test
    @DisplayName("StepFinishedEvent populates contextLevels on ReportStepEntry immediately before session finish")
    public void testStepFinishedEventPopulatesContextLevelsBeforeSessionFinish() throws IOException
    {
        final Path reportDir = tempFolder.resolve("step-finished-ctx-level-report");
        Files.createDirectories(reportDir);

        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(ctx);

        final PlaybookStep step0 = new PlaybookStep("Navigate to homepage");
        step0.setContextLevel("LEAN");

        final StepStats stats0 = new StepStats("Navigate to homepage", 1000L);
        stats0.addContextLevel("LEAN");
        ctx.getTransientData().put("KEY_CURRENT_STEP_STATS", stats0);

        bus.dispatch(new StepStartedEvent(step0, 0));
        bus.dispatch(new StepFinishedEvent(step0, PlaybookStepStatus.SUCCESS));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertFalse(report.getSteps().isEmpty());
        final TestExecutionReport.ReportStepEntry finishedEntry = report.getSteps().get(0);
        assertEquals("LEAN", finishedEntry.getContextLevels(), "Context levels must be merged immediately upon StepFinishedEvent");
        assertEquals("SUCCESS", finishedEntry.getStatus());

        // Step 1: escalated from MINIMAL to LEAN to STANDARD
        final PlaybookStep step1 = new PlaybookStep("Click configure");
        step1.setContextLevel("STANDARD");

        final StepStats stats1 = new StepStats("Click configure", 2000L);
        stats1.addContextLevel("MINIMAL");
        stats1.addContextLevel("LEAN");
        stats1.addContextLevel("STANDARD");
        ctx.getTransientData().put("KEY_CURRENT_STEP_STATS", stats1);

        bus.dispatch(new StepStartedEvent(step1, 1));
        bus.dispatch(new StepFinishedEvent(step1, PlaybookStepStatus.SUCCESS));

        assertEquals(2, report.getSteps().size());
        final TestExecutionReport.ReportStepEntry finishedStep1 = report.getSteps().get(1);
        assertEquals("MINIMAL → LEAN → STANDARD", finishedStep1.getContextLevels(), "Escalated context levels must be merged immediately");
        assertEquals(2, finishedStep1.getEscalations());
    }

    @Test
    @DisplayName("Verify that a failure screenshot captured during a sub-step execution is registered on the parent step")
    public void testFailedPlaybookSubStepScreenshotRegisteredOnParentStep() throws Exception
    {
        final Path reportDir = tempFolder.resolve("failed-substep-screenshot-report");
        Files.createDirectories(reportDir);

        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.JSON, DiskReportFormat.HTML), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(ctx);

        // Parent step with 2 sub-steps
        final PlaybookStep parentStep = new PlaybookStep("Locate promo code input and apply discount");

        final PlaybookStep subStep1 = new PlaybookStep("Type promo code");
        subStep1.setParent(parentStep);
        parentStep.getSubSteps().add(subStep1);

        final PlaybookStep subStep2 = new PlaybookStep("Assert that cart contains 'Free Bonus Gift' (bug)");
        subStep2.setParent(parentStep);
        parentStep.getSubSteps().add(subStep2);

        // Step starts
        bus.dispatch(new StepStartedEvent(parentStep, 0));

        // Sub-step 1 starts and succeeds
        bus.dispatch(new StepStartedEvent(subStep1, 0));
        bus.dispatch(new StepFinishedEvent(subStep1, PlaybookStepStatus.SUCCESS));

        // Sub-step 2 starts and fails
        bus.dispatch(new StepStartedEvent(subStep2, 1));
        subStep2.setStatus(PlaybookStepStatus.FAILED);
        subStep2.setFailureReason("AssertionError: Expected item 'Free Bonus Gift' not found");
        parentStep.setStatus(PlaybookStepStatus.FAILED);
        parentStep.setFailureReason(subStep2.getFailureReason());

        final String fakeBase64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==";
        final SutAttachment attachment = new SutAttachment("image/png", null, fakeBase64);
        final MockSutState failureState = new MockSutState("<html><body>Cart Table</body></html>", List.of(attachment), "hashFailure");

        // Dispatch failure state capture
        bus.dispatch(new StateCapturedEvent(failureState));

        // Sub-step 2 finishes with FAILED
        bus.dispatch(new StepFinishedEvent(subStep2, PlaybookStepStatus.FAILED));

        // Session finishes with failure
        bus.dispatch(new SessionFinishedEvent(1500, false));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertEquals("FAILED", report.getStatus());
        assertEquals(1, report.getSteps().size());

        final TestExecutionReport.ReportStepEntry parentEntry = report.getSteps().get(0);
        assertEquals("FAILED", parentEntry.getStatus());
        assertEquals(2, parentEntry.getSubSteps().size());

        // Verify sub-step 2 has the failure screenshot
        final TestExecutionReport.ReportStepEntry subEntry2 = parentEntry.getSubSteps().get(1);
        assertEquals("FAILED", subEntry2.getStatus());
        assertFalse(subEntry2.getScreenshots().isEmpty(), "Failing sub-step must have captured screenshot");
        assertEquals(fakeBase64, subEntry2.getScreenshots().get(0).getBase64Data());

        // Verify parent step ALSO has the failure screenshot
        assertFalse(parentEntry.getScreenshots().isEmpty(), "Parent step must register failure screenshot captured during sub-step failure");
        assertEquals(fakeBase64, parentEntry.getScreenshots().get(0).getBase64Data());

        // Verify JSON file on disk
        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");
        assertTrue(Files.exists(jsonPath));
        final ObjectMapper mapper = new ObjectMapper();
        final JsonNode rootNode = mapper.readTree(jsonPath.toFile());
        final JsonNode stepsNode = rootNode.get("steps");
        assertNotNull(stepsNode);
        assertTrue(stepsNode.isArray());
        final JsonNode parentStepNode = stepsNode.get(0);
        final JsonNode parentScreenshots = parentStepNode.get("screenshots");
        assertNotNull(parentScreenshots, "Parent step in JSON report must include screenshots");
        assertTrue(parentScreenshots.size() > 0, "Parent step in JSON report must contain at least 1 screenshot");
        assertEquals(fakeBase64, parentScreenshots.get(0).get("base64Data").asText());

        // Verify InteractiveStateBuilder serialization fallback
        final String stateJson = InteractiveStateBuilder.buildStateJson(
            null, ctx, "run-123", 0, "failed", null, report
        );
        assertNotNull(stateJson);
        final JsonNode interactiveRoot = mapper.readTree(stateJson);
        final JsonNode blocksNode = interactiveRoot.get("blocks");
        if (blocksNode != null && blocksNode.has("steps"))
        {
            final JsonNode interactiveSteps = blocksNode.get("steps");
            if (interactiveSteps.isArray() && interactiveSteps.size() > 0)
            {
                final JsonNode iParentStep = interactiveSteps.get(0);
                assertTrue(iParentStep.has("screenshots"), "Interactive state parent step must have screenshots");
                assertTrue(iParentStep.get("screenshots").size() > 0);
            }
        }
    }

    @Test
    @DisplayName("Verify that passing sub-step screenshots remain scoped to sub-steps and are not prematurely rolled up to the parent step")
    public void testPassingPlaybookSubStepScreenshotsNotRolledUpToParent() throws Exception
    {
        final Path reportDir = tempFolder.resolve("passing-substep-screenshot-report");
        Files.createDirectories(reportDir);

        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.JSON, DiskReportFormat.HTML), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(ctx);

        // Parent step with 2 sub-steps
        final PlaybookStep parentStep = new PlaybookStep("Navigate to cart and verify items");

        final PlaybookStep subStep1 = new PlaybookStep("Click cart icon");
        subStep1.setParent(parentStep);
        parentStep.getSubSteps().add(subStep1);

        final PlaybookStep subStep2 = new PlaybookStep("Verify cart total");
        subStep2.setParent(parentStep);
        parentStep.getSubSteps().add(subStep2);

        // Step starts
        bus.dispatch(new StepStartedEvent(parentStep, 0));

        // Sub-step 1 starts and captures state
        bus.dispatch(new StepStartedEvent(subStep1, 0));
        final String fakeBase64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==";
        final SutAttachment attachment = new SutAttachment("image/png", null, fakeBase64);
        final MockSutState state1 = new MockSutState("<html><body>Cart Loaded</body></html>", List.of(attachment), "hashCart");
        bus.dispatch(new StateCapturedEvent(state1));
        bus.dispatch(new StepFinishedEvent(subStep1, PlaybookStepStatus.SUCCESS));

        // Sub-step 2 starts and succeeds
        bus.dispatch(new StepStartedEvent(subStep2, 1));
        bus.dispatch(new StepFinishedEvent(subStep2, PlaybookStepStatus.SUCCESS));

        // Session finishes successfully
        bus.dispatch(new SessionFinishedEvent(2000, true));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertEquals("PASSED", report.getStatus());
        assertEquals(1, report.getSteps().size());

        final TestExecutionReport.ReportStepEntry parentEntry = report.getSteps().get(0);
        assertTrue("SUCCESS".equalsIgnoreCase(parentEntry.getStatus()) || "PASSED".equalsIgnoreCase(parentEntry.getStatus()));
        assertEquals(2, parentEntry.getSubSteps().size());

        // Verify sub-step 1 has its screenshot
        final TestExecutionReport.ReportStepEntry subEntry1 = parentEntry.getSubSteps().get(0);
        assertEquals("SUCCESS", subEntry1.getStatus());
        assertFalse(subEntry1.getScreenshots().isEmpty(), "Passing sub-step 1 must retain its captured screenshot");
        assertEquals(fakeBase64, subEntry1.getScreenshots().get(0).getBase64Data());

        // Verify parent step does NOT prematurely roll up passing sub-step screenshots
        assertTrue(parentEntry.getScreenshots().isEmpty(), "Parent step must NOT roll up screenshots when sub-steps pass cleanly");

        // Verify JSON report on disk
        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");
        assertTrue(Files.exists(jsonPath));
        final ObjectMapper mapper = new ObjectMapper();
        final JsonNode rootNode = mapper.readTree(jsonPath.toFile());
        final JsonNode parentStepNode = rootNode.get("steps").get(0);
        final JsonNode parentScreenshots = parentStepNode.get("screenshots");
        assertTrue(parentScreenshots == null || parentScreenshots.isEmpty(), "Parent step in JSON report must not contain screenshots on clean pass");

        // Verify InteractiveStateBuilder serialization does NOT roll up on pass
        final String stateJson = InteractiveStateBuilder.buildStateJson(
            null, ctx, "run-456", 0, "finished", null, report
        );
        assertNotNull(stateJson);
        final JsonNode interactiveRoot = mapper.readTree(stateJson);
        final JsonNode blocksNode = interactiveRoot.get("blocks");
        if (blocksNode != null && blocksNode.has("steps"))
        {
            final JsonNode interactiveSteps = blocksNode.get("steps");
            if (interactiveSteps.isArray() && interactiveSteps.size() > 0)
            {
                final JsonNode iParentStep = interactiveSteps.get(0);
                final JsonNode iScreenshots = iParentStep.get("screenshots");
                assertTrue(iScreenshots == null || iScreenshots.isEmpty(), "Passing parent step in interactive state must not roll up sub-step screenshots");

                // But sub-step 1 should have its screenshot
                final JsonNode iSubSteps = iParentStep.get("subSteps");
                assertNotNull(iSubSteps);
                assertTrue(iSubSteps.size() > 0);
                final JsonNode iSub1 = iSubSteps.get(0);
                assertTrue(iSub1.has("screenshots"), "Passing sub-step 1 must have its screenshots");
                assertEquals(1, iSub1.get("screenshots").size());
            }
        }
    }

    @Test
    @DisplayName("Verify that reconcileTestOutcome(true) converts a failed report to PASSED with expectedFailure=true while preserving diagnostics")
    public void testReconcileTestOutcome_expectedFailureConvertsFailedReportToPassedWithDiagnosticRetention() throws Exception
    {
        final Path reportDir = tempFolder.resolve("reconcile-expected-fail-report");
        Files.createDirectories(reportDir);

        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(ctx);

        final PlaybookStep failingStep = new PlaybookStep("Assert that #status has text 'Error'");
        failingStep.setStatus(PlaybookStepStatus.FAILED);
        ctx.getTransientData().put(ExecutionContext.KEY_LAST_EXECUTION_ERROR, new AssertionError("Expected 'Error' but found 'Success'"));
        bus.dispatch(new StepStartedEvent(failingStep, 0));
        bus.dispatch(new StepFinishedEvent(failingStep, PlaybookStepStatus.FAILED));
        bus.dispatch(new SessionFinishedEvent(100L, false, List.of()));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertEquals("FAILED", report.getStatus(), "Before reconciliation, report status must be FAILED");
        assertFalse(report.isSuccess(), "Before reconciliation, success must be false");
        assertEquals("Expected 'Error' but found 'Success'", report.getFailureReason());

        // Now simulate JUnit catching the AssertionError via assertThrows
        listener.reconcileTestOutcome(true, null);

        assertEquals("PASSED", report.getStatus(), "After reconciliation, report status must be PASSED");
        assertTrue(report.isSuccess(), "After reconciliation, success must be true");
        assertTrue(report.isExpectedFailure(), "After reconciliation, expectedFailure must be true");
        assertTrue(report.getSteps().get(0).isExpectedFailure(), "Failing step must be flagged with expectedFailure");
        assertEquals(0, report.getMetrics().getFailedSteps(), "Metric failedSteps must be 0 for expected failure");
        assertEquals("Expected 'Error' but found 'Success'", report.getFailureReason(), "Failure reason must be retained for diagnostics");

        // Verify JSON report on disk
        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");
        assertTrue(Files.exists(jsonPath), "JSON report file must exist");
        final ObjectMapper mapper = new ObjectMapper();
        final JsonNode rootNode = mapper.readTree(jsonPath.toFile());
        assertEquals("PASSED", rootNode.get("status").asText());
        assertTrue(rootNode.get("success").asBoolean());
        assertTrue(rootNode.get("expectedFailure").asBoolean());

        // Verify InteractiveStateBuilder reflects status: "passed" and expectedFailure: true
        final String stateJson = InteractiveStateBuilder.buildStateJson(
            null, ctx, "run-expected-fail", 0, "finished", null, report
        );
        assertNotNull(stateJson);
        final JsonNode interactiveRoot = mapper.readTree(stateJson);
        assertEquals("passed", interactiveRoot.get("status").asText(), "Interactive state status must be 'passed'");
        assertTrue(interactiveRoot.get("expectedFailure").asBoolean(), "Interactive state must have expectedFailure: true");
    }

    @Test
    @DisplayName("Verify that reconcileTestOutcome(false) converts a passed session to FAILED when trailing JUnit assertion fails")
    public void testReconcileTestOutcome_trailingJunitFailureReconcilesPassedSessionToFailed() throws Exception
    {
        final Path reportDir = tempFolder.resolve("reconcile-trailing-failure-report");
        Files.createDirectories(reportDir);

        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(ctx);

        final PlaybookStep passingStep = new PlaybookStep("Click #submit-btn");
        bus.dispatch(new StepStartedEvent(passingStep, 0));
        bus.dispatch(new StepFinishedEvent(passingStep, PlaybookStepStatus.SUCCESS));
        bus.dispatch(new SessionFinishedEvent(50L, true, List.of()));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertEquals("PASSED", report.getStatus());
        assertTrue(report.isSuccess());

        // Now simulate a post-session trailing JUnit assertion failure
        final AssertionError trailingError = new AssertionError("Post-session assertion failed: expected 42 but was 0");
        listener.reconcileTestOutcome(false, trailingError);

        assertEquals("FAILED", report.getStatus(), "After trailing failure, report status must be FAILED");
        assertFalse(report.isSuccess(), "After trailing failure, success must be false");
        assertFalse(report.isExpectedFailure());
        assertTrue(report.getFailureReason().contains("Post-session assertion failed"));

        // Verify JSON report on disk
        final Path jsonPath = reportDir.resolve(listener.getLastBaseFileName() + ".json");
        assertTrue(Files.exists(jsonPath));
        final ObjectMapper mapper = new ObjectMapper();
        final JsonNode rootNode = mapper.readTree(jsonPath.toFile());
        assertEquals("FAILED", rootNode.get("status").asText());
        assertFalse(rootNode.get("success").asBoolean());
    }

    @Test
    @DisplayName("Verify reconcileTestOutcome(true, null) does not re-flush disk report when report is already PASSED")
    public void testReconcileTestOutcome_doesNotReflushWhenPassedReportRemainsPassed(@TempDir final Path tempDir) throws Exception
    {
        final PreliminaryReportListener listener = new PreliminaryReportListener(tempDir, EnumSet.of(DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(ctx);

        final PlaybookStep passingStep = new PlaybookStep("Assert homepage banner is visible");
        bus.dispatch(new StepStartedEvent(passingStep, 0));
        bus.dispatch(new StepFinishedEvent(passingStep, PlaybookStepStatus.SUCCESS));
        bus.dispatch(new SessionFinishedEvent(100L, true, List.of()));

        assertEquals(1, listener.getFlushCount(), "Report must be flushed exactly once upon session finish");
        final String initialBaseName = listener.getLastBaseFileName();
        assertNotNull(initialBaseName);
        assertTrue(Files.exists(tempDir.resolve(initialBaseName + ".json")));

        // Calling reconcileTestOutcome with testPassed = true on already passed session
        listener.reconcileTestOutcome(true, null);

        assertEquals(1, listener.getFlushCount(), "Reconciling matching passed outcome must not trigger redundant flush");
    }

    @Test
    @DisplayName("Verify reconcileTestOutcome flushes when status changes from failed to passed (expected failure)")
    public void testReconcileTestOutcome_flushesWhenStatusChangesToExpectedFailure(@TempDir final Path tempDir) throws Exception
    {
        final PreliminaryReportListener listener = new PreliminaryReportListener(tempDir, EnumSet.of(DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(ctx);

        final PlaybookStep failingStep = new PlaybookStep("Assert element is present");
        bus.dispatch(new StepStartedEvent(failingStep, 0));
        bus.dispatch(new StepFinishedEvent(failingStep, PlaybookStepStatus.FAILED));
        bus.dispatch(new SessionFinishedEvent(100L, false, List.of()));

        assertEquals(1, listener.getFlushCount(), "Report flushed once upon session failure");

        // Status flips from FAILED to PASSED with expected failure
        listener.reconcileTestOutcome(true, null);

        assertEquals(2, listener.getFlushCount(), "Report must flush a second time when status flips to expected failure");
        assertTrue(listener.getReport().isExpectedFailure());
        assertEquals("PASSED", listener.getReport().getStatus());
    }

    @Test
    @DisplayName("Verify resolveUnfinishedSteps distinguishes unreached downstream steps as NOT RUN from intentionally SKIPPED steps")
    public void testResolveUnfinishedStepsDistinguishesNotRunFromSkipped(@TempDir final Path tempDir)
    {
        final PreliminaryReportListener listener = new PreliminaryReportListener(tempDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.MARKDOWN, DiskReportFormat.JSON), false);
        final TestExecutionReport report = listener.getReport();
        report.setStatus("FAILED");
        report.setSuccess(false);
        report.setFailureReason("Checkout button unclickable");

        final TestExecutionReport.ReportStepEntry step0 = new TestExecutionReport.ReportStepEntry(0, "Open homepage");
        step0.setStatus("SUCCESS");
        step0.setDurationMs(120);

        final TestExecutionReport.ReportStepEntry step1 = new TestExecutionReport.ReportStepEntry(1, "Optional cookie consent banner");
        step1.setStatus("SKIPPED");
        step1.setDurationMs(0);

        final TestExecutionReport.ReportStepEntry step2 = new TestExecutionReport.ReportStepEntry(2, "Click checkout button");
        step2.setStatus("FAILED");
        step2.setFailureReason("Checkout button unclickable");
        step2.setDurationMs(500);

        final TestExecutionReport.ReportStepEntry step3 = new TestExecutionReport.ReportStepEntry(3, "Enter payment information");
        step3.setStatus("PENDING");

        final TestExecutionReport.ReportStepEntry step4 = new TestExecutionReport.ReportStepEntry(4, "Confirm purchase");
        step4.setStatus(null);

        report.addStep(step0);
        report.addStep(step1);
        report.addStep(step2);
        report.addStep(step3);
        report.addStep(step4);

        listener.resolveUnfinishedSteps();
        listener.recalculateMetrics();

        // Step 0 must remain SUCCESS
        assertEquals("SUCCESS", step0.getStatus());
        assertNull(step0.getNotRunReason());

        // Step 1 must remain SKIPPED without notRunReason
        assertEquals("SKIPPED", step1.getStatus());
        assertNull(step1.getNotRunReason());

        // Step 2 is the failing step
        assertEquals("FAILED", step2.getStatus());
        assertNull(step2.getNotRunReason());

        // Downstream unreached steps 3 and 4 must become NOT RUN with explanation
        assertEquals("NOT RUN", step3.getStatus());
        assertTrue(step3.isNotRun());
        assertNotNull(step3.getNotRunReason());
        assertTrue(step3.getNotRunReason().contains("step #3 failed"));

        assertEquals("NOT RUN", step4.getStatus());
        assertTrue(step4.isNotRun());
        assertNotNull(step4.getNotRunReason());
        assertTrue(step4.getNotRunReason().contains("step #3 failed"));

        // Verify metrics separation
        final TestExecutionReport.ReportMetrics m = report.getMetrics();
        assertNotNull(m);
        assertEquals(5, m.getTotalSteps());
        assertEquals(1, m.getFailedSteps());
        assertEquals(1, m.getSkippedSteps());
        assertEquals(2, m.getNotRunSteps());
    }

    @Test
    @DisplayName("Verify compound step failure marks downstream sub-steps as NOT RUN with parent-relative step label #1.2")
    public void testCompoundStepFailureMarksDownstreamSubStepsNotRun(@TempDir final Path tempDir)
    {
        final PreliminaryReportListener listener = new PreliminaryReportListener(tempDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.MARKDOWN, DiskReportFormat.JSON), false);
        final TestExecutionReport report = listener.getReport();
        report.setStatus("FAILED");
        report.setSuccess(false);
        report.setFailureReason("Sub-step verification failed");

        final TestExecutionReport.ReportStepEntry root0 = new TestExecutionReport.ReportStepEntry(0, "Complex Checkout Flow");
        final TestExecutionReport.ReportStepEntry sub0 = new TestExecutionReport.ReportStepEntry(0, "Select address");
        sub0.setStatus("SUCCESS");
        sub0.setDurationMs(80);
        root0.addSubStep(sub0);

        final TestExecutionReport.ReportStepEntry sub1 = new TestExecutionReport.ReportStepEntry(1, "Select shipping method");
        sub1.setStatus("FAILED");
        sub1.setFailureReason("Standard shipping option not available");
        sub1.setDurationMs(300);
        root0.addSubStep(sub1);

        final TestExecutionReport.ReportStepEntry sub2 = new TestExecutionReport.ReportStepEntry(2, "Confirm order summary");
        sub2.setStatus("PENDING");
        root0.addSubStep(sub2);

        final TestExecutionReport.ReportStepEntry root1 = new TestExecutionReport.ReportStepEntry(1, "Verify order confirmation page");
        root1.setStatus("PENDING");

        report.addStep(root0);
        report.addStep(root1);

        listener.resolveUnfinishedSteps();
        listener.recalculateMetrics();

        // Sub-step 2 and root step 1 should both be marked NOT RUN mentioning #1.2
        assertEquals("NOT RUN", sub2.getStatus());
        assertNotNull(sub2.getNotRunReason());
        assertEquals("Not executed because step #1.2 failed.", sub2.getNotRunReason());

        assertEquals("NOT RUN", root1.getStatus());
        assertNotNull(root1.getNotRunReason());
        assertEquals("Not executed because step #1.2 failed.", root1.getNotRunReason());

        // Root 0 should have status FAILED due to sub-step failure
        assertEquals("FAILED", root0.getStatus());

        // Metrics verification
        final TestExecutionReport.ReportMetrics m = report.getMetrics();
        assertNotNull(m);
        assertEquals(2, m.getTotalSteps()); // 2 root steps
        assertEquals(1, m.getFailedSteps());
        assertEquals(1, m.getNotRunSteps());
    }

    @Test
    @DisplayName("Verify HTML, Markdown, and Index reports render NOT RUN pills, banners, and metrics")
    public void testHtmlAndMarkdownReportGeneratorsRenderNotRunPillsAndBanners(@TempDir final Path tempDir) throws Exception
    {
        final TestExecutionReport report = new TestExecutionReport();
        report.setTestClass("org.neodymium.ai.integration.CheckoutTest");
        report.setTestMethod("testCheckoutOrder");
        report.setStatus("FAILED");
        report.setSuccess(false);
        report.setFailureReason("Button disabled");
        report.setStartTimeMs(System.currentTimeMillis() - 5000);
        report.setEndTimeMs(System.currentTimeMillis());
        report.setDurationMs(5000);

        final TestExecutionReport.ReportStepEntry step0 = new TestExecutionReport.ReportStepEntry(0, "Open cart");
        step0.setStatus("SUCCESS");
        step0.setDurationMs(100);

        final TestExecutionReport.ReportStepEntry step1 = new TestExecutionReport.ReportStepEntry(1, "Click proceed");
        step1.setStatus("FAILED");
        step1.setFailureReason("Button disabled");
        step1.setDurationMs(400);

        final TestExecutionReport.ReportStepEntry step2 = new TestExecutionReport.ReportStepEntry(2, "Confirm order");
        step2.setStatus("NOT RUN");
        step2.setNotRunReason("Not executed because step #2 failed.");
        step2.setDurationMs(0);

        report.addStep(step0);
        report.addStep(step1);
        report.addStep(step2);

        final TestExecutionReport.ReportMetrics metrics = new TestExecutionReport.ReportMetrics();
        metrics.setTotalSteps(3);
        metrics.setFailedSteps(1);
        metrics.setNotRunSteps(1);
        metrics.setSkippedSteps(0);
        report.setMetrics(metrics);

        // 1. HTML Report Verification
        final String html = new HtmlReportGenerator().generate(report);
        assertTrue(html.contains("step-card-not-run"), "HTML report must contain step-card-not-run class");
        assertTrue(html.contains("pill-not-run"), "HTML report must contain pill-not-run class");
        assertTrue(html.contains("step-card-not-run-banner"), "HTML report must contain step-card-not-run-banner class");
        assertTrue(html.contains("Not executed because step #2 failed."), "HTML report must contain notRunReason text");
        assertTrue(html.contains("Not Run: 1"), "HTML report must display Not Run in step metrics");

        // 2. Markdown Report Verification
        final String md = new MarkdownReportGenerator().generate(report);
        assertTrue(md.contains("Not Run: 1"), "Markdown report must include Not Run count in summary table");
        assertTrue(md.contains("⏹️"), "Markdown report must use ⏹️ emoji for NOT RUN steps");
        assertTrue(md.contains("**Status:** `NOT RUN`"), "Markdown report must display NOT RUN status");
        assertTrue(md.contains("*Not executed because step #2 failed.*"), "Markdown report must render notRunReason note");

        // 3. Index Entry & Report Verification
        final HtmlIndexReportGenerator.IndexEntry entry = HtmlIndexReportGenerator.IndexEntry.fromReport(report, "CheckoutTest");
        assertEquals(1, entry.getNotRunSteps(), "IndexEntry must store notRunSteps");
        assertEquals(1, entry.getPassedSteps(), "IndexEntry must calculate passedSteps subtracting notRunSteps");

        final HtmlIndexReportGenerator indexGenerator = new HtmlIndexReportGenerator();
        indexGenerator.updateIndex(tempDir, report, "CheckoutTest");
        final Path indexPath = tempDir.resolve("index.html");
        assertTrue(Files.exists(indexPath));
        final String indexHtml = Files.readString(indexPath, StandardCharsets.UTF_8);
        assertTrue(indexHtml.contains("1 not run"), "Index HTML must display not run count in steps column");
        assertTrue(indexHtml.contains(".pill-not-run"), "Index HTML must include pill-not-run CSS style");
    }

    @Test
    @DisplayName("Verify StepFinishedEvent with NOT_RUN copies notRunReason and resolveUnfinishedSteps preserves it")
    public void testStepFinishedEventWithNotRunStatusPreservesNotRunReason(@TempDir final Path tempDir)
    {
        final PreliminaryReportListener listener = new PreliminaryReportListener(tempDir, EnumSet.of(DiskReportFormat.JSON), true);
        final TestExecutionReport report = listener.getReport();
        report.setStatus("FAILED");
        report.setSuccess(false);
        report.setFailureReason("Button disabled");

        final PlaybookStep pbStep1 = new PlaybookStep("Open home");
        final PlaybookStep pbStep2 = new PlaybookStep("Click button");
        final PlaybookStep pbStep3 = new PlaybookStep("Proceed to payment");
        pbStep3.setStatus(PlaybookStepStatus.NOT_RUN);
        pbStep3.setNotRunReason("Not executed because step #2 failed.");

        final TestExecutionReport.ReportStepEntry step1 = new TestExecutionReport.ReportStepEntry(0, "Open home");
        step1.setStatus("SUCCESS");
        final TestExecutionReport.ReportStepEntry step2 = new TestExecutionReport.ReportStepEntry(1, "Click button");
        step2.setStatus("FAILED");
        step2.setFailureReason("Button disabled");
        final TestExecutionReport.ReportStepEntry step3 = new TestExecutionReport.ReportStepEntry(2, "Proceed to payment");
        step3.setStatus("PENDING");

        report.addStep(step1);
        report.addStep(step2);
        report.addStep(step3);

        // Simulate StateMachineRunner dispatching StepFinishedEvent for unreached step 3
        listener.onEvent(new StepFinishedEvent(pbStep3, PlaybookStepStatus.NOT_RUN));

        assertEquals("NOT_RUN", step3.getStatus());
        assertEquals("Not executed because step #2 failed.", step3.getNotRunReason(),
            "onEvent(StepFinishedEvent) must copy notRunReason from PlaybookStep");

        // Now finalize via resolveUnfinishedSteps
        listener.resolveUnfinishedSteps();

        assertEquals("NOT RUN", step3.getStatus());
        assertEquals("Not executed because step #2 failed.", step3.getNotRunReason(),
            "resolveUnfinishedSteps must preserve existing notRunReason");
    }

    @Test
    @DisplayName("Verify composite step with SUCCESS and SKIPPED sub-steps remains SUCCESS when a downstream step fails")
    public void testCompositeStepWithPassedAndSkippedSubstepsRemainsSuccessWhenDownstreamStepFails(@TempDir final Path tempDir)
    {
        final PreliminaryReportListener listener = new PreliminaryReportListener(tempDir, EnumSet.of(DiskReportFormat.JSON), true);
        final TestExecutionReport report = listener.getReport();
        report.setStatus("FAILED");
        report.setSuccess(false);
        report.setFailureReason("Downstream step failed");

        final TestExecutionReport.ReportStepEntry root0 = new TestExecutionReport.ReportStepEntry(0, "Initialize Account");
        final TestExecutionReport.ReportStepEntry sub0 = new TestExecutionReport.ReportStepEntry(0, "Create profile");
        sub0.setStatus("SUCCESS");
        final TestExecutionReport.ReportStepEntry sub1 = new TestExecutionReport.ReportStepEntry(1, "Optional survey banner");
        sub1.setStatus("SKIPPED");
        root0.addSubStep(sub0);
        root0.addSubStep(sub1);

        final TestExecutionReport.ReportStepEntry root1 = new TestExecutionReport.ReportStepEntry(1, "Checkout");
        root1.setStatus("FAILED");
        root1.setFailureReason("Checkout service unavailable");

        final TestExecutionReport.ReportStepEntry root2 = new TestExecutionReport.ReportStepEntry(2, "Order Confirmation");
        root2.setStatus("PENDING");

        report.addStep(root0);
        report.addStep(root1);
        report.addStep(root2);

        listener.resolveUnfinishedSteps();
        listener.recalculateMetrics();

        // Root 0 completed before Root 1 failed, so it must remain SUCCESS, NOT NOT RUN
        assertEquals("SUCCESS", root0.getStatus(), "Completed composite step must be SUCCESS");
        assertNull(root0.getNotRunReason(), "Completed composite step must not have notRunReason");

        // Root 1 is the failing step
        assertEquals("FAILED", root1.getStatus());

        // Root 2 was unreached downstream
        assertEquals("NOT RUN", root2.getStatus());
        assertEquals("Not executed because step #2 failed.", root2.getNotRunReason());

        // Verify metrics
        final TestExecutionReport.ReportMetrics m = report.getMetrics();
        assertNotNull(m);
        assertEquals(3, m.getTotalSteps());
        assertEquals(1, m.getFailedSteps());
        assertEquals(1, m.getNotRunSteps());
        assertEquals(0, m.getSkippedSteps(), "Root steps skipped count should be 0");
    }

    @Test
    @DisplayName("Verify that LLM call thinking is recorded from response thinking")
    public void testLlmCallThinkingRecordedFromResponseThinking()
    {
        final Path reportDir = tempFolder.resolve("llm-thinking-report");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final LlmRequest req = new LlmRequest(List.of(ChatMessage.user("Navigate to site")), Collections.emptyList(), 0.0, 30, ReasoningEffort.LOW);
        final LlmResponse resp = new LlmResponse("Done", new TokenUsage(10, 5, 15, 0), "gemini-flash", Collections.emptyList(), "Thinking about how to navigate...");

        bus.dispatch(new LlmRequestSentEvent(req, "ACTION"));
        bus.dispatch(new LlmResponseReceivedEvent(req, resp, 120, "ACTION"));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertEquals(1, report.getLlmCalls().size());
        final TestExecutionReport.ReportLlmCallEntry entry = report.getLlmCalls().get(0);
        assertEquals("Thinking about how to navigate...", entry.getThinking());
    }

    @Test
    @DisplayName("Verify that LLM call thinking is extracted from complete_step tool call summary when native thinking is absent")
    public void testLlmCallThinkingRecordedFromCompleteStepSummary()
    {
        final Path reportDir = tempFolder.resolve("complete-step-summary-report");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final ObjectMapper mapper = new ObjectMapper();
        final ToolCall completeCall = new ToolCall("call_1", "complete_step", mapper.createObjectNode().put("summary", "Navigated to home page and dismissed cookies"));
        final LlmRequest req = new LlmRequest(List.of(ChatMessage.user("Open page")), Collections.emptyList(), 0.0, 30, ReasoningEffort.LOW);
        final LlmResponse resp = new LlmResponse(null, new TokenUsage(10, 5, 15, 0), "gemini-flash", List.of(completeCall), null);

        bus.dispatch(new LlmRequestSentEvent(req, "ACTION"));
        bus.dispatch(new LlmResponseReceivedEvent(req, resp, 120, "ACTION"));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertEquals(1, report.getLlmCalls().size());
        final TestExecutionReport.ReportLlmCallEntry entry = report.getLlmCalls().get(0);
        assertEquals("Navigated to home page and dismissed cookies", entry.getThinking());
    }

    @Test
    @DisplayName("Verify that LLM call thinking is extracted from JSON content thought or reasoning fields")
    public void testLlmCallThinkingRecordedFromJsonContent()
    {
        final Path reportDir = tempFolder.resolve("json-thought-report");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final LlmRequest req = new LlmRequest(List.of(ChatMessage.user("Click button")), Collections.emptyList(), 0.0, 30, ReasoningEffort.LOW);
        final String jsonContent = "{\"thought\": \"Deciding to click checkout button\", \"action\": \"CLICK\", \"target\": \"#checkout\"}";
        final LlmResponse resp = new LlmResponse(jsonContent, new TokenUsage(10, 5, 15, 0), "gemini-flash");

        bus.dispatch(new LlmRequestSentEvent(req, "ACTION"));
        bus.dispatch(new LlmResponseReceivedEvent(req, resp, 120, "ACTION"));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertEquals(1, report.getLlmCalls().size());
        final TestExecutionReport.ReportLlmCallEntry entry = report.getLlmCalls().get(0);
        assertEquals("Deciding to click checkout button", entry.getThinking());
    }

    @Test
    @DisplayName("Verify that LLM call thinking is extracted from markdown code fenced JSON content")
    public void testLlmCallThinkingRecordedFromMarkdownFencedJsonContent()
    {
        final Path reportDir = tempFolder.resolve("markdown-thought-report");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final LlmRequest req = new LlmRequest(List.of(ChatMessage.user("Click button")), Collections.emptyList(), 0.0, 30, ReasoningEffort.LOW);
        final String markdownContent = "Here is the next action:\n```json\n{\"thought\": \"Navigating to user profile page\", \"action\": \"CLICK\", \"target\": \"#profile\"}\n```";
        final LlmResponse resp = new LlmResponse(markdownContent, new TokenUsage(10, 5, 15, 0), "gemini-flash");

        bus.dispatch(new LlmRequestSentEvent(req, "ACTION"));
        bus.dispatch(new LlmResponseReceivedEvent(req, resp, 120, "ACTION"));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertEquals(1, report.getLlmCalls().size());
        final TestExecutionReport.ReportLlmCallEntry entry = report.getLlmCalls().get(0);
        assertEquals("Navigating to user profile page", entry.getThinking());
    }

    @Test
    @DisplayName("Verify that LLM call thinking is extracted from action array reasoning field")
    public void testLlmCallThinkingRecordedFromActionArrayReasoning()
    {
        final Path reportDir = tempFolder.resolve("action-array-thought-report");
        final PreliminaryReportListener listener = new PreliminaryReportListener(reportDir, EnumSet.of(DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final LlmRequest req = new LlmRequest(List.of(ChatMessage.user("Fill form")), Collections.emptyList(), 0.0, 30, ReasoningEffort.LOW);
        final String jsonContent = "{\"actions\": [{\"type\": \"TYPE\", \"target\": \"#email\", \"value\": \"user@example.com\", \"reasoning\": \"Entering user email address\"}]}";
        final LlmResponse resp = new LlmResponse(jsonContent, new TokenUsage(10, 5, 15, 0), "gemini-flash");

        bus.dispatch(new LlmRequestSentEvent(req, "ACTION"));
        bus.dispatch(new LlmResponseReceivedEvent(req, resp, 120, "ACTION"));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertEquals(1, report.getLlmCalls().size());
        final TestExecutionReport.ReportLlmCallEntry entry = report.getLlmCalls().get(0);
        assertEquals("Entering user email address", entry.getThinking());
    }

    @Test
    @DisplayName("Verify downstream unreached StepFinishedEvent with NOT_RUN does not clobber earlier completed identical steps")
    public void testDownstreamUnreachedStepFinishedEventDoesNotClobberEarlierCompletedIdenticalSteps(@TempDir final Path tempDir)
    {
        final PreliminaryReportListener listener = new PreliminaryReportListener(tempDir, EnumSet.of(DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        // 1. Step 1 (first include): "Open search field" -> executes and succeeds
        final PlaybookStep pbStep1 = new PlaybookStep("Open search field");
        bus.dispatch(new StepStartedEvent(pbStep1, 0));
        pbStep1.setStatus(PlaybookStepStatus.SUCCESS);
        bus.dispatch(new StepFinishedEvent(pbStep1, PlaybookStepStatus.SUCCESS));

        // 2. Step 2 (first include): "Type search term" -> executes and succeeds
        final PlaybookStep pbStep2 = new PlaybookStep("Type search term");
        bus.dispatch(new StepStartedEvent(pbStep2, 1));
        pbStep2.setStatus(PlaybookStepStatus.SUCCESS);
        bus.dispatch(new StepFinishedEvent(pbStep2, PlaybookStepStatus.SUCCESS));

        // 3. Step 3 (intermediate): "Set variable" -> executes and succeeds
        final PlaybookStep pbStep3 = new PlaybookStep("Set variable");
        bus.dispatch(new StepStartedEvent(pbStep3, 2));
        pbStep3.setStatus(PlaybookStepStatus.SUCCESS);
        bus.dispatch(new StepFinishedEvent(pbStep3, PlaybookStepStatus.SUCCESS));

        // 4. Step 4 (second include): "Open search field" -> executes and FAILS
        final PlaybookStep pbStep4 = new PlaybookStep("Open search field");
        bus.dispatch(new StepStartedEvent(pbStep4, 3));
        pbStep4.setStatus(PlaybookStepStatus.FAILED);
        pbStep4.setFailureReason("Token budget exceeded");
        bus.dispatch(new StepFinishedEvent(pbStep4, PlaybookStepStatus.FAILED));

        // 5. Step 5 (second include, unreached): "Type search term" -> NEVER started, marked NOT_RUN downstream
        final PlaybookStep pbStep5 = new PlaybookStep("Type search term");
        pbStep5.setStatus(PlaybookStepStatus.NOT_RUN);
        pbStep5.setNotRunReason("Not executed because step #4 failed.");
        bus.dispatch(new StepFinishedEvent(pbStep5, PlaybookStepStatus.NOT_RUN));

        // 6. Step 6 (unreached, identical instruction to failing Step 4): "Open search field" -> NEVER started, marked NOT_RUN downstream
        final PlaybookStep pbStep6 = new PlaybookStep("Open search field");
        pbStep6.setStatus(PlaybookStepStatus.NOT_RUN);
        pbStep6.setNotRunReason("Not executed because step #4 failed.");
        bus.dispatch(new StepFinishedEvent(pbStep6, PlaybookStepStatus.NOT_RUN));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertEquals(4, report.getSteps().size(), "Only steps that started should be present in report");

        final TestExecutionReport.ReportStepEntry reportStep1 = report.getSteps().get(0);
        assertEquals("SUCCESS", reportStep1.getStatus(), "Step 1 must remain SUCCESS");
        assertNull(reportStep1.getNotRunReason(), "Step 1 must not have notRunReason");

        final TestExecutionReport.ReportStepEntry reportStep2 = report.getSteps().get(1);
        assertEquals("SUCCESS", reportStep2.getStatus(), "Step 2 must remain SUCCESS and not be clobbered by downstream Step 5");
        assertNull(reportStep2.getNotRunReason(), "Step 2 must not have notRunReason");

        final TestExecutionReport.ReportStepEntry reportStep3 = report.getSteps().get(2);
        assertEquals("SUCCESS", reportStep3.getStatus(), "Step 3 must remain SUCCESS");
        assertNull(reportStep3.getNotRunReason(), "Step 3 must not have notRunReason");

        final TestExecutionReport.ReportStepEntry reportStep4 = report.getSteps().get(3);
        assertEquals("FAILED", reportStep4.getStatus(), "Step 4 must remain FAILED and not be clobbered by downstream Step 6");
        assertEquals("Token budget exceeded", reportStep4.getFailureReason(), "Step 4 failureReason must be preserved");
    }

    @Test
    @DisplayName("Verify concurrent threads flushing identical report metadata reserve unique names and preserve all index entries")
    public void testConcurrentIndexUpdatesAcrossThreadsPreserveAllEntries(@TempDir final Path reportDir) throws Exception
    {
        final int threadCount = 8;
        final long sharedStartTimeMs = 1_795_600_000_000L;
        final ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        final CountDownLatch readyLatch = new CountDownLatch(threadCount);
        final CountDownLatch startLatch = new CountDownLatch(1);

        try
        {
            final List<Callable<String>> tasks = new ArrayList<>();
            for (int i = 0; i < threadCount; i++)
            {
                final int workerIndex = i;
                tasks.add(() ->
                {
                    final PreliminaryReportListener listener = new PreliminaryReportListener(
                        reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON), true);
                    listener.getReport().setTestClass("org.neodymium.ai.integration.verla.checkout.normal.CheckoutTest");
                    listener.getReport().setTestMethod("live");
                    listener.getReport().setDatasetId("normal");
                    listener.getReport().setExecutionMode("FORCE_RECORDING");
                    listener.getReport().setStartTimeMs(sharedStartTimeMs);

                    final ExecutionEventBus bus = new ExecutionEventBus();
                    bus.registerListener(listener);
                    final PlaybookStep step = new PlaybookStep("Step for worker " + workerIndex);
                    bus.dispatch(new StepStartedEvent(step, 0));
                    bus.dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SUCCESS));

                    readyLatch.countDown();
                    assertTrue(startLatch.await(10, TimeUnit.SECONDS), "Timed out waiting for thread barrier");
                    bus.dispatch(new SessionFinishedEvent(250 + workerIndex, true));
                    return listener.getLastBaseFileName();
                });
            }

            final List<Future<String>> futures = new ArrayList<>();
            for (final Callable<String> task : tasks)
            {
                futures.add(executor.submit(task));
            }
            assertTrue(readyLatch.await(10, TimeUnit.SECONDS), "Threads did not become ready in time");
            startLatch.countDown();

            final Set<String> baseNames = new HashSet<>();
            for (final Future<String> future : futures)
            {
                final String baseName = future.get(30, TimeUnit.SECONDS);
                assertNotNull(baseName, "Base filename must be assigned");
                assertTrue(baseNames.add(baseName), "Duplicate base filename reserved across threads: " + baseName);
                assertTrue(Files.exists(reportDir.resolve(baseName + ".html")), "HTML report must exist for " + baseName);
                assertTrue(Files.exists(reportDir.resolve(baseName + ".json")), "JSON report must exist for " + baseName);
            }

            assertEquals(threadCount, baseNames.size());

            final JsonNode indexRoot = new ObjectMapper().readTree(Files.readString(reportDir.resolve("index-data.json")));
            assertEquals(threadCount, indexRoot.size(), "index-data.json must retain all concurrent entries");
            final Set<String> indexedNames = new HashSet<>();
            for (final JsonNode entry : indexRoot)
            {
                indexedNames.add(entry.get("baseFileName").asText());
            }
            assertEquals(baseNames, indexedNames, "Indexed entries must match all written reports");
            assertTrue(Files.exists(reportDir.resolve("index.html")), "index.html must exist");
        }
        finally
        {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("Verify concurrent child JVMs updating shared report directory preserve all entries without index corruption")
    public void testConcurrentIndexUpdatesAcrossProcessesPreserveAllEntries(@TempDir final Path reportDir) throws Exception
    {
        final int processCount = 4;
        final int reportsPerProcess = 3;
        final int expectedTotal = processCount * reportsPerProcess;
        final String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        final String classPath = System.getProperty("java.class.path");

        final List<Process> processes = new ArrayList<>();
        for (int p = 0; p < processCount; p++)
        {
            final ProcessBuilder pb = new ProcessBuilder(
                javaBin,
                "-cp",
                classPath,
                ParallelIndexWriterHelper.class.getName(),
                reportDir.toString(),
                String.valueOf(p),
                String.valueOf(reportsPerProcess)
            );
            pb.redirectErrorStream(true);
            processes.add(pb.start());
        }

        for (int p = 0; p < processCount; p++)
        {
            final Process proc = processes.get(p);
            final String output = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(proc.waitFor(60, TimeUnit.SECONDS), "Child JVM " + p + " timed out. Output:\n" + output);
            assertEquals(0, proc.exitValue(), "Child JVM " + p + " failed with exit code " + proc.exitValue() + ". Output:\n" + output);
        }

        final Path indexDataPath = reportDir.resolve("index-data.json");
        final Path indexHtmlPath = reportDir.resolve("index.html");
        assertTrue(Files.exists(indexDataPath), "index-data.json must exist after multi-process updates");
        assertTrue(Files.exists(indexHtmlPath), "index.html must exist after multi-process updates");

        final long reportJsonCount;
        try (final Stream<Path> paths = Files.list(reportDir))
        {
            reportJsonCount = paths
                .map(path -> path.getFileName().toString())
                .filter(name -> name.endsWith(".json") && !"index-data.json".equals(name) && !name.startsWith("."))
                .count();
        }
        assertEquals(expectedTotal, reportJsonCount, "All multi-process report JSON files must be preserved");

        final JsonNode indexRoot = new ObjectMapper().readTree(Files.readString(indexDataPath));
        assertEquals(expectedTotal, indexRoot.size(), "index-data.json must retain all multi-process entries");
        final String indexHtml = Files.readString(indexHtmlPath);
        assertTrue(indexHtml.contains("All (" + expectedTotal + ")"), "index.html summary must list all " + expectedTotal + " entries");
    }

    /**
     * Child-process entry point used by {@link #testConcurrentIndexUpdatesAcrossProcessesPreserveAllEntries(Path)}
     * to flush multiple AI reports concurrently from independent JVMs.
     */
    public static final class ParallelIndexWriterHelper
    {
        private ParallelIndexWriterHelper()
        {
        }

        /**
         * Writes {@code count} reports from a child JVM into {@code reportDir}.
         *
         * @param args {@code [reportDir, workerId, count]}
         */
        public static void main(final String[] args)
        {
            final Path reportDir = Path.of(args[0]);
            final int workerId = Integer.parseInt(args[1]);
            final int count = Integer.parseInt(args[2]);
            final long sharedStartTimeMs = 1_795_600_000_000L;

            for (int i = 0; i < count; i++)
            {
                final PreliminaryReportListener listener = new PreliminaryReportListener(
                    reportDir, EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON), true);
                listener.getReport().setTestClass("com.example.ForkCheckoutTest");
                listener.getReport().setTestMethod("live");
                listener.getReport().setDatasetId("normal");
                listener.getReport().setExecutionMode("FORCE_RECORDING");
                listener.getReport().setStartTimeMs(sharedStartTimeMs);

                final ExecutionEventBus bus = new ExecutionEventBus();
                bus.registerListener(listener);
                final PlaybookStep step = new PlaybookStep("Process " + workerId + " step " + i);
                bus.dispatch(new StepStartedEvent(step, 0));
                bus.dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SUCCESS));
                bus.dispatch(new SessionFinishedEvent(150 + i, true));
            }
        }
    }

    @Test
    @DisplayName("Verify passing SessionFinishedEvent does not repopulate failureReason from stale KEY_LAST_EXECUTION_ERROR")
    public void testSessionFinishedSuccessDoesNotRepopulateFailureFromStaleLastExecutionError(@TempDir final Path tempDir)
    {
        final PreliminaryReportListener listener = new PreliminaryReportListener(tempDir, EnumSet.of(DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final PlaybookStep healedStep = new PlaybookStep("Search on Wikipedia");
        bus.dispatch(new StepStartedEvent(healedStep, 0));
        healedStep.setStatus(PlaybookStepStatus.HEALED);
        bus.dispatch(new StepFinishedEvent(healedStep, PlaybookStepStatus.HEALED));

        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ctx.getTransientData().put(
            ExecutionContext.KEY_LAST_EXECUTION_ERROR,
            new HealingRequiredException("Replay step execution failed against SUT: Element not found {PlaywrightBy: #legacyQueryBox}"));
        ExecutionContext.setActiveContext(ctx);
        try
        {
            bus.dispatch(new SessionFinishedEvent(2500L, true));
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertTrue(report.isSuccess(), "Passing session report must remain successful");
        assertEquals("PASSED", report.getStatus(), "Passing session report status must be PASSED");
        assertNull(report.getFailureReason(), "Passing session report must not repopulate failureReason from stale KEY_LAST_EXECUTION_ERROR");
        assertNull(report.getFailureStackTrace(), "Passing session report must not repopulate failureStackTrace from stale KEY_LAST_EXECUTION_ERROR");
    }

    @Test
    @DisplayName("Verify failed steps containing an earlier healed action or sub-step are counted as FAILED, not HEALED")
    public void testFailedStepWithEarlierHealedActionAndSubStepCountsAsFailedNotHealed(@TempDir final Path tempDir)
    {
        final PreliminaryReportListener listener = new PreliminaryReportListener(tempDir, EnumSet.of(DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        // Step 0: single-action/multi-action step where Action 0 healed and Action 1 failed -> FAILED
        final PlaybookStep singleStep = new PlaybookStep("Fill search and click missing submit");
        bus.dispatch(new StepStartedEvent(singleStep, 0));

        final Action healedOrig = new Action("FILL", "#oldSearch", List.of("test"), "Type query", "");
        final Action healedResolved = new Action("FILL", "#newSearch", List.of("test"), "Type query", "");
        bus.dispatch(new ActionExecutedEvent(healedOrig, healedResolved, true, true));

        final Action failedClick = new Action("CLICK", "#missingSubmit", List.of(), "Click submit", "");
        bus.dispatch(new ActionExecutedEvent(failedClick, failedClick, false, "Element not found", false));

        singleStep.setStatus(PlaybookStepStatus.FAILED);
        singleStep.setFailureReason("Submit button not found");
        bus.dispatch(new StepFinishedEvent(singleStep, PlaybookStepStatus.FAILED));

        // Step 1: composite step where sub-step 0 healed and sub-step 1 failed -> FAILED
        final PlaybookStep compositeStep = new PlaybookStep("Composite checkout flow");
        final PlaybookStep sub0 = new PlaybookStep("Enter promo code");
        final PlaybookStep sub1 = new PlaybookStep("Confirm order");
        compositeStep.setSubSteps(List.of(sub0, sub1));

        bus.dispatch(new StepStartedEvent(compositeStep, 1));

        final Action sub0Orig = new Action("FILL", "#promoOld", List.of("SAVE"), "Enter promo", "");
        sub0Orig.setSubStepIndex(0);
        sub0Orig.setSubStepInstruction(sub0.getInstruction());
        final Action sub0Healed = new Action("FILL", "#promoNew", List.of("SAVE"), "Enter promo", "");
        sub0Healed.setSubStepIndex(0);
        sub0Healed.setSubStepInstruction(sub0.getInstruction());
        bus.dispatch(new ActionExecutedEvent(sub0Orig, sub0Healed, true, true));

        final Action sub1Failed = new Action("CLICK", "#confirmOrder", List.of(), "Click confirm", "");
        sub1Failed.setSubStepIndex(1);
        sub1Failed.setSubStepInstruction(sub1.getInstruction());
        bus.dispatch(new ActionExecutedEvent(sub1Failed, sub1Failed, false, "Confirm disabled", false));

        sub0.setStatus(PlaybookStepStatus.HEALED);
        sub1.setStatus(PlaybookStepStatus.FAILED);
        sub1.setFailureReason("Confirm disabled");
        compositeStep.setStatus(PlaybookStepStatus.FAILED);
        compositeStep.setFailureReason("Confirm disabled");
        bus.dispatch(new StepFinishedEvent(compositeStep, PlaybookStepStatus.FAILED));

        bus.dispatch(new SessionFinishedEvent(900L, false));

        final TestExecutionReport report = listener.getReport();
        assertNotNull(report);
        assertFalse(report.isSuccess(), "Report must be unsuccessful");
        assertEquals("FAILED", report.getStatus());
        assertEquals(2, report.getSteps().size());

        final TestExecutionReport.ReportStepEntry rep0 = report.getSteps().get(0);
        assertEquals("FAILED", rep0.getStatus());
        assertFalse(rep0.isHealed(), "FAILED step with earlier healed action must return isHealed() == false");

        final TestExecutionReport.ReportStepEntry rep1 = report.getSteps().get(1);
        assertEquals("FAILED", rep1.getStatus());
        assertFalse(rep1.isHealed(), "FAILED composite step with earlier healed sub-step must return isHealed() == false");

        assertEquals(2, report.getMetrics().getFailedSteps(), "Both failed steps must be counted in failedSteps");
        assertEquals(0, report.getMetrics().getHealedSteps(), "Failed steps must NEVER be counted in healedSteps");
    }

    @Test
    @DisplayName("Verify sub-step healing prunes failed actions, preserves HEALED status, and keeps cleared failureReason")
    public void testSubStepHealingPrunesFailedActionsRetainsHealedStatusAndClearsStaleFailureReason(@TempDir final Path tempDir)
    {
        final PreliminaryReportListener listener = new PreliminaryReportListener(tempDir, EnumSet.of(DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final PlaybookStep compositeStep = new PlaybookStep("Composite login macro");
        final PlaybookStep sub0 = new PlaybookStep("Click sign in");
        compositeStep.setSubSteps(List.of(sub0));

        bus.dispatch(new StepStartedEvent(compositeStep, 0));

        final Action initialFailed = new Action("CLICK", "#oldLoginBtn", List.of(), "Click sign in", "");
        initialFailed.setSubStepIndex(0);
        initialFailed.setSubStepInstruction(sub0.getInstruction());
        bus.dispatch(new ActionExecutedEvent(initialFailed, initialFailed, false, "Element not found", false));

        final Action healedCanon = new Action("CLICK", "#oldLoginBtn", List.of(), "Click sign in", "");
        healedCanon.setSubStepIndex(0);
        healedCanon.setSubStepInstruction(sub0.getInstruction());
        final Action healedResolved = new Action("CLICK", "#newLoginBtn", List.of(), "Click sign in", "");
        healedResolved.setSubStepIndex(0);
        healedResolved.setSubStepInstruction(sub0.getInstruction());
        bus.dispatch(new ActionExecutedEvent(healedCanon, healedResolved, true, true));

        final Action followUpAction = new Action("WAIT", "100", List.of(), "Settle UI", "");
        followUpAction.setSubStepIndex(0);
        followUpAction.setSubStepInstruction(sub0.getInstruction());
        bus.dispatch(new ActionExecutedEvent(followUpAction, followUpAction, true, false));

        // Simulate stale failureReason lingering on PlaybookStep when StepFinishedEvent fires with HEALED
        sub0.setStatus(PlaybookStepStatus.HEALED);
        compositeStep.setStatus(PlaybookStepStatus.HEALED);
        compositeStep.setFailureReason("Stale replay error that must not overwrite cleared failureReason");
        bus.dispatch(new StepFinishedEvent(compositeStep, PlaybookStepStatus.HEALED));
        bus.dispatch(new SessionFinishedEvent(400L, true));

        final TestExecutionReport report = listener.getReport();
        final TestExecutionReport.ReportStepEntry stepEntry = report.getSteps().get(0);
        assertEquals("HEALED", stepEntry.getStatus());
        assertNull(stepEntry.getFailureReason(), "Successful HEALED step must not restore stale pbStep.failureReason");
        assertEquals(2, stepEntry.getActions().size(), "Failed action must be pruned from parent step");
        assertTrue(stepEntry.getActions().stream().allMatch(TestExecutionReport.ReportActionEntry::isSuccess));

        final TestExecutionReport.ReportStepEntry subEntry = stepEntry.getSubSteps().get(0);
        assertEquals("HEALED", subEntry.getStatus(), "Healed sub-step status must be HEALED and not downgraded to SUCCESS by subsequent actions");
        assertNull(subEntry.getFailureReason(), "Healed sub-step failureReason must be null");
        assertEquals(2, subEntry.getActions().size(), "Failed action must also be pruned from subEntry");
        assertTrue(subEntry.getActions().stream().allMatch(TestExecutionReport.ReportActionEntry::isSuccess));
    }

    @Test
    @DisplayName("Verify grouped compound step online healing prunes sub-step failed action and backfills healed action with full metadata")
    public void testGroupedCompoundStepOnlineHealingPrunesSubStepFailedActionAndBackfillsHealedAction(@TempDir final Path tempDir)
    {
        final PreliminaryReportListener listener = new PreliminaryReportListener(tempDir, EnumSet.of(DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final PlaybookStep compositeStep = new PlaybookStep("Complete checkout form");
        final PlaybookStep sub0 = new PlaybookStep("Enter username");
        final PlaybookStep sub1 = new PlaybookStep("Click submit");
        compositeStep.setSubSteps(List.of(sub0, sub1));

        bus.dispatch(new StepStartedEvent(compositeStep, 0));

        // Replay: sub-step 0 succeeds, sub-step 1 fails
        final Action sub0Replay = new Action("FILL", "#username", List.of("alice"), "Enter username", "");
        sub0Replay.setSubStepIndex(0);
        sub0Replay.setSubStepInstruction(sub0.getInstruction());
        bus.dispatch(new ActionExecutedEvent(sub0Replay, sub0Replay, true, false));

        final Action sub1Failed = new Action("CLICK", "#oldSubmitBtn", List.of(), "Click submit", "");
        sub1Failed.setSubStepIndex(1);
        sub1Failed.setSubStepInstruction(sub1.getInstruction());
        bus.dispatch(new ActionExecutedEvent(sub1Failed, sub1Failed, false, "Element not found", false));

        // Online LLM healing emits healed action without subStepIndex (partitioning happens later in endHookStep)
        final Action healedCanon = new Action("CLICK", "#newSubmitBtn", List.of(), "Click submit", "Healed submit button");
        healedCanon.setExpectedTarget("#oldSubmitBtn");
        healedCanon.setHealed(true);
        final Action healedResolved = new Action("CLICK", "#newSubmitBtn", List.of(), "Click submit", "Healed submit button");
        healedResolved.setExpectedTarget("#oldSubmitBtn");
        healedResolved.setHealed(true);
        bus.dispatch(new ActionExecutedEvent(healedCanon, healedResolved, true, null, true));

        // endHookStep partitions actions onto pbStep and sub-steps, then dispatches StepFinishedEvent(HEALED)
        final Action partitionedSub0 = new Action("FILL", "#username", List.of("alice"), "Enter username", "");
        partitionedSub0.setSubStepIndex(0);
        partitionedSub0.setSubStepInstruction(sub0.getInstruction());
        final Action partitionedSub1 = new Action("CLICK", "#newSubmitBtn", List.of(), "Click submit", "Healed submit button");
        partitionedSub1.setSubStepIndex(1);
        partitionedSub1.setSubStepInstruction(sub1.getInstruction());
        partitionedSub1.setExpectedTarget("#oldSubmitBtn");
        partitionedSub1.setHealed(true);

        sub0.setActions(List.of(partitionedSub0));
        sub0.setStatus(PlaybookStepStatus.SUCCESS);
        sub1.setActions(List.of(partitionedSub1));
        sub1.setStatus(PlaybookStepStatus.HEALED);
        compositeStep.setActions(List.of(partitionedSub0, partitionedSub1));
        compositeStep.setStatus(PlaybookStepStatus.HEALED);

        bus.dispatch(new StepFinishedEvent(compositeStep, PlaybookStepStatus.HEALED));
        bus.dispatch(new SessionFinishedEvent(500L, true));

        final TestExecutionReport report = listener.getReport();
        assertTrue(report.isSuccess());
        assertEquals(1, report.getMetrics().getHealedSteps());
        assertEquals(0, report.getMetrics().getFailedSteps());

        final TestExecutionReport.ReportStepEntry stepEntry = report.getSteps().get(0);
        assertEquals("HEALED", stepEntry.getStatus());
        assertTrue(stepEntry.isHealed());

        final TestExecutionReport.ReportStepEntry subEntry1 = stepEntry.getSubSteps().get(1);
        assertEquals("HEALED", subEntry1.getStatus());
        assertNull(subEntry1.getFailureReason());
        assertEquals(1, subEntry1.getActions().size(), "Aborted failed replay action must be pruned and replaced with healed action");
        final TestExecutionReport.ReportActionEntry healedEntry = subEntry1.getActions().get(0);
        assertTrue(healedEntry.isSuccess(), "Backfilled sub-step action must be successful");
        assertTrue(healedEntry.isHealed(), "Backfilled sub-step action must retain healed=true metadata");
        assertEquals("#newSubmitBtn", healedEntry.getResolvedTarget(), "Backfilled sub-step action must retain resolvedTarget");
        assertEquals("#oldSubmitBtn", healedEntry.getExpectedTarget(), "Backfilled sub-step action must retain expectedTarget");
    }

    @Test
    @DisplayName("Verify optional sub-step failure is preserved when sibling heals in online LLM healing")
    public void testOptionalSubStepFailurePreservedWhenSiblingHeals(@TempDir final Path tempDir)
    {
        final PreliminaryReportListener listener = new PreliminaryReportListener(tempDir, EnumSet.of(DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final PlaybookStep compositeStep = new PlaybookStep("Dismiss banner and submit");
        final PlaybookStep sub0 = new PlaybookStep("Dismiss optional cookie banner");
        sub0.setOptional(true);
        sub0.setParent(compositeStep);
        final PlaybookStep sub1 = new PlaybookStep("Click submit");
        sub1.setParent(compositeStep);
        compositeStep.setSubSteps(List.of(sub0, sub1));

        bus.dispatch(new StepStartedEvent(compositeStep, 0));

        // Optional sub-step 0 runs, fails, and finishes FAILED
        bus.dispatch(new StepStartedEvent(sub0, 0));
        final Action sub0Failed = new Action("CLICK", "#cookieAccept", List.of(), "Dismiss banner", "");
        bus.dispatch(new ActionExecutedEvent(sub0Failed, sub0Failed, false, "Banner absent", false));
        sub0.setStatus(PlaybookStepStatus.FAILED);
        sub0.setFailureReason("Banner absent");
        bus.dispatch(new StepFinishedEvent(sub0, PlaybookStepStatus.FAILED));

        // Sub-step 1 fails replay, then heals online and finishes HEALED
        bus.dispatch(new StepStartedEvent(sub1, 1));
        final Action sub1Failed = new Action("CLICK", "#oldSubmit", List.of(), "Click submit", "");
        bus.dispatch(new ActionExecutedEvent(sub1Failed, sub1Failed, false, "Old submit missing", false));

        final Action healedCanon = new Action("CLICK", "#newSubmit", List.of(), "Click submit", "Healed submit");
        healedCanon.setExpectedTarget("#oldSubmit");
        healedCanon.setHealed(true);
        bus.dispatch(new ActionExecutedEvent(healedCanon, healedCanon, true, null, true));

        sub1.setActions(List.of(healedCanon));
        sub1.setStatus(PlaybookStepStatus.HEALED);
        bus.dispatch(new StepFinishedEvent(sub1, PlaybookStepStatus.HEALED));

        compositeStep.setActions(List.of(healedCanon));
        compositeStep.setStatus(PlaybookStepStatus.HEALED);

        bus.dispatch(new StepFinishedEvent(compositeStep, PlaybookStepStatus.HEALED));
        bus.dispatch(new SessionFinishedEvent(450L, true));

        final TestExecutionReport report = listener.getReport();
        assertTrue(report.isSuccess());
        assertEquals(1, report.getMetrics().getHealedSteps());
        assertEquals(0, report.getMetrics().getFailedSteps());

        final TestExecutionReport.ReportStepEntry stepEntry = report.getSteps().get(0);
        assertEquals("HEALED", stepEntry.getStatus());

        final TestExecutionReport.ReportStepEntry subEntry0 = stepEntry.getSubSteps().get(0);
        assertEquals("FAILED", subEntry0.getStatus(), "Optional sub-step must retain its genuine FAILED status");
        assertEquals("Banner absent", subEntry0.getFailureReason(), "Optional sub-step must retain its failureReason");
        assertEquals(1, subEntry0.getActions().size(), "Optional sub-step must retain its failed action");
        assertFalse(subEntry0.getActions().get(0).isSuccess());

        final TestExecutionReport.ReportStepEntry subEntry1 = stepEntry.getSubSteps().get(1);
        assertEquals("HEALED", subEntry1.getStatus());
        assertEquals(1, subEntry1.getActions().size());
        assertTrue(subEntry1.getActions().get(0).isSuccess());
        assertTrue(subEntry1.getActions().get(0).isHealed());
    }

    @Test
    @DisplayName("Verify full compound-step re-execution during online healing aligns trailing healed actions to correct sub-steps")
    public void testGroupedCompoundStepFullReExecutionHealingAlignsTrailingHealedActionsToSubSteps(@TempDir final Path tempDir)
    {
        final PreliminaryReportListener listener = new PreliminaryReportListener(tempDir, EnumSet.of(DiskReportFormat.JSON), true);
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final PlaybookStep compositeStep = new PlaybookStep("Fill form and submit");
        final PlaybookStep sub0 = new PlaybookStep("Enter email");
        final PlaybookStep sub1 = new PlaybookStep("Click submit");
        compositeStep.setSubSteps(List.of(sub0, sub1));

        bus.dispatch(new StepStartedEvent(compositeStep, 0));

        // Partial replay: sub-step 0 succeeds, sub-step 1 fails
        final Action sub0Replay = new Action("FILL", "#email", List.of("a@b.com"), "Enter email", "");
        sub0Replay.setSubStepIndex(0);
        sub0Replay.setSubStepInstruction(sub0.getInstruction());
        bus.dispatch(new ActionExecutedEvent(sub0Replay, sub0Replay, true, false));

        final Action sub1Failed = new Action("CLICK", "#oldSubmit", List.of(), "Click submit", "");
        sub1Failed.setSubStepIndex(1);
        sub1Failed.setSubStepInstruction(sub1.getInstruction());
        bus.dispatch(new ActionExecutedEvent(sub1Failed, sub1Failed, false, "Element not found", false));

        // Online LLM healing re-executes BOTH sub-steps (2 healed actions with subStepIndex == null)
        final Action healed0 = new Action("FILL", "#emailV2", List.of("a@b.com"), "Enter email", "Re-entered email");
        healed0.setExpectedTarget("#email");
        healed0.setHealed(true);
        bus.dispatch(new ActionExecutedEvent(healed0, healed0, true, null, true));

        final Action healed1 = new Action("CLICK", "#newSubmit", List.of(), "Click submit", "Healed submit");
        healed1.setExpectedTarget("#oldSubmit");
        healed1.setHealed(true);
        bus.dispatch(new ActionExecutedEvent(healed1, healed1, true, null, true));

        // endHookStep partitions the 2 healed actions onto pbStep and its sub-steps
        final Action p0 = new Action("FILL", "#emailV2", List.of("a@b.com"), "Enter email", "Re-entered email");
        p0.setSubStepIndex(0);
        p0.setSubStepInstruction(sub0.getInstruction());
        p0.setExpectedTarget("#email");
        p0.setHealed(true);

        final Action p1 = new Action("CLICK", "#newSubmit", List.of(), "Click submit", "Healed submit");
        p1.setSubStepIndex(1);
        p1.setSubStepInstruction(sub1.getInstruction());
        p1.setExpectedTarget("#oldSubmit");
        p1.setHealed(true);

        sub0.setActions(List.of(p0));
        sub0.setStatus(PlaybookStepStatus.HEALED);
        sub1.setActions(List.of(p1));
        sub1.setStatus(PlaybookStepStatus.HEALED);
        compositeStep.setActions(List.of(p0, p1));
        compositeStep.setStatus(PlaybookStepStatus.HEALED);

        bus.dispatch(new StepFinishedEvent(compositeStep, PlaybookStepStatus.HEALED));
        bus.dispatch(new SessionFinishedEvent(600L, true));

        final TestExecutionReport.ReportStepEntry stepEntry = listener.getReport().getSteps().get(0);
        final TestExecutionReport.ReportStepEntry subEntry1 = stepEntry.getSubSteps().get(1);
        assertEquals("HEALED", subEntry1.getStatus());
        assertEquals(1, subEntry1.getActions().size());
        assertEquals("CLICK", subEntry1.getActions().get(0).getType(), "Sub-step 1 must receive healed1 (CLICK), not misaligned healed0 (FILL)");
        assertEquals("#newSubmit", subEntry1.getActions().get(0).getResolvedTarget());
        assertEquals("#oldSubmit", subEntry1.getActions().get(0).getExpectedTarget());
    }

    @Test
    @DisplayName("Verify concurrent multi-thread report flushes preserve every report file and index entry without races")
    public void testConcurrentMultiThreadFlushPreservesAllReportFilesAndIndexEntries() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("concurrent-thread-reports");
        final int threadCount = 16;
        final long fixedTimestamp = 1765370000000L;
        final ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        try
        {
            final List<Callable<String>> tasks = new ArrayList<>();
            for (int i = 0; i < threadCount; i++)
            {
                final int idx = i;
                tasks.add(() -> {
                    final PreliminaryReportListener listener = new PreliminaryReportListener(
                        reportDir,
                        EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON),
                        true
                    );
                    listener.getReport().setTestClass("org.neodymium.ai.ConcurrentThreadTest");
                    listener.getReport().setTestMethod("verifyCheckout");
                    listener.getReport().setDatasetId("ds-" + idx);
                    listener.getReport().setStartTimeMs(fixedTimestamp);
                    listener.getReport().setDurationMs(100L + idx);
                    final ExecutionEventBus bus = new ExecutionEventBus();
                    bus.registerListener(listener);
                    final PlaybookStep step = new PlaybookStep("Step " + idx);
                    bus.dispatch(new StepStartedEvent(step, 0));
                    bus.dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SUCCESS));
                    bus.dispatch(new SessionFinishedEvent(100L + idx, true));
                    return listener.getLastBaseFileName();
                });
            }

            final List<Future<String>> futures = pool.invokeAll(tasks);
            final Set<String> generatedBases = new HashSet<>();
            for (final Future<String> f : futures)
            {
                final String base = f.get(15, TimeUnit.SECONDS);
                assertNotNull(base);
                assertTrue(generatedBases.add(base), "Each concurrent report flush must receive a unique base filename: " + base);
                assertTrue(Files.exists(reportDir.resolve(base + ".html")));
                assertTrue(Files.exists(reportDir.resolve(base + ".json")));
            }
            assertEquals(threadCount, generatedBases.size());

            final JsonNode indexData = new ObjectMapper().readTree(Files.readString(reportDir.resolve("index-data.json")));
            assertEquals(threadCount, indexData.size(), "index-data.json must retain all concurrent thread entries");
            final String indexHtml = Files.readString(reportDir.resolve("index.html"));
            for (final String base : generatedBases)
            {
                assertTrue(indexHtml.contains("href=\"" + base + ".html\""), "index.html missing link for " + base);
            }
        }
        finally
        {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("Verify concurrent multi-JVM processes updating index.html and index-data.json preserve all entries")
    public void testConcurrentMultiJvmReportIndexUpdatesPreserveAllEntries() throws Exception
    {
        final Path reportDir = this.tempFolder.resolve("concurrent-jvm-reports");
        final int processCount = 4;
        final int reportsPerProcess = 4;
        final long fixedTimestamp = 1765370000000L;

        final String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        final String classpath = System.getProperty("java.class.path");

        final List<Process> processes = new ArrayList<>();
        try
        {
            for (int pIdx = 0; pIdx < processCount; pIdx++)
            {
                final Process proc = new ProcessBuilder(
                    javaBin,
                    "-cp", classpath,
                    "-Dsurefire.forkNumber=" + (pIdx + 1),
                    MultiJvmReportWorker.class.getName(),
                    reportDir.toString(),
                    String.valueOf(fixedTimestamp),
                    String.valueOf(pIdx),
                    String.valueOf(reportsPerProcess)
                ).redirectErrorStream(true).start();
                processes.add(proc);
            }

            for (int pIdx = 0; pIdx < processes.size(); pIdx++)
            {
                final Process proc = processes.get(pIdx);
                assertTrue(proc.waitFor(30, TimeUnit.SECONDS), "Child JVM " + pIdx + " timed out");
                final String output = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                assertEquals(0, proc.exitValue(), "Child JVM " + pIdx + " failed: " + output);
            }
        }
        finally
        {
            for (final Process proc : processes)
            {
                proc.destroyForcibly();
            }
        }

        final int expectedTotal = processCount * reportsPerProcess;
        final JsonNode indexData = new ObjectMapper().readTree(Files.readString(reportDir.resolve("index-data.json")));
        assertEquals(expectedTotal, indexData.size(), "All multi-JVM report entries must be preserved in index-data.json");

        final String indexHtml = Files.readString(reportDir.resolve("index.html"));
        assertTrue(indexHtml.contains("All (" + expectedTotal + ")"), "index.html must show total execution count " + expectedTotal);
        final Set<String> indexedBases = new HashSet<>();
        for (final JsonNode entry : indexData)
        {
            final String base = entry.path("baseFileName").asText();
            assertTrue(indexedBases.add(base), "Duplicate baseFileName in index-data.json: " + base);
            assertTrue(Files.exists(reportDir.resolve(base + ".html")));
            assertTrue(Files.exists(reportDir.resolve(base + ".json")));
            assertTrue(indexHtml.contains("href=\"" + base + ".html\""), "index.html missing link for " + base);
        }
        assertEquals(expectedTotal, indexedBases.size());
    }

    @Test
    @DisplayName("Verify ActionExecutedEvent preserves Action.frame in ReportActionEntry and InteractiveStateBuilder JSON")
    public void testActionFramePropagatesToReportEntryAndConsoleJson() throws Exception
    {
        final PreliminaryReportListener listener = new PreliminaryReportListener(
            this.tempFolder,
            EnumSet.noneOf(DiskReportFormat.class),
            true
        );
        final ExecutionEventBus bus = new ExecutionEventBus();
        bus.registerListener(listener);

        final ExecutionContext ctx = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(ctx);

        final PlaybookStep step = new PlaybookStep("Enter credit card number");
        ctx.getTransientData().put("playbook.steps", List.of(step));
        bus.dispatch(new StepStartedEvent(step, 0));

        final Action action = new Action("TYPE", "input", List.of("4111111111111111"), "Type card number", "");
        action.setFrame("span[data-cse=\"encryptedCardNumber\"] iframe");
        bus.dispatch(new ActionExecutedEvent(action, action, true, null, false));
        bus.dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SUCCESS));

        final List<TestExecutionReport.ReportStepEntry> steps = listener.getReport().getSteps();
        assertEquals(1, steps.size());
        assertEquals(1, steps.get(0).getActions().size());
        assertEquals("span[data-cse=\"encryptedCardNumber\"] iframe", steps.get(0).getActions().get(0).getFrame(),
            "ReportActionEntry must preserve Action.frame");

        final String consoleJson = InteractiveStateBuilder.buildStateJson(
            null, ctx, "run-frame-test", 0, "passed", null, listener.getReport());
        final JsonNode root = new ObjectMapper().readTree(consoleJson);
        final JsonNode actionsNode = root.path("blocks").path("steps").get(0).path("actions");
        assertEquals(1, actionsNode.size());
        assertEquals("span[data-cse=\"encryptedCardNumber\"] iframe", actionsNode.get(0).path("frame").asText(),
            "InteractiveStateBuilder console JSON must serialize action frame from ReportActionEntry");

        // Also verify direct PlaybookStep.getActions() serialization when no TestExecutionReport is supplied
        step.setActions(List.of(action));
        final String stepOnlyJson = InteractiveStateBuilder.buildStateJson(
            null, ctx, "run-frame-test", 0, "passed", null, null);
        final JsonNode stepOnlyActions = new ObjectMapper().readTree(stepOnlyJson).path("blocks").path("steps").get(0).path("actions");
        assertEquals(1, stepOnlyActions.size());
        assertEquals("span[data-cse=\"encryptedCardNumber\"] iframe", stepOnlyActions.get(0).path("frame").asText(),
            "InteractiveStateBuilder console JSON must serialize action frame directly from PlaybookStep.getActions()");
    }

    /**
     * Standalone child JVM entrypoint used by {@link #testConcurrentMultiJvmReportIndexUpdatesPreserveAllEntries}.
     */
    public static final class MultiJvmReportWorker
    {
        public static void main(final String[] args)
        {
            final Path reportDir = Path.of(args[0]);
            final long startTs = Long.parseLong(args[1]);
            final int workerIdx = Integer.parseInt(args[2]);
            final int count = Integer.parseInt(args[3]);

            for (int i = 0; i < count; i++)
            {
                final PreliminaryReportListener listener = new PreliminaryReportListener(
                    reportDir,
                    EnumSet.of(DiskReportFormat.HTML, DiskReportFormat.JSON),
                    true
                );
                listener.getReport().setTestClass("org.neodymium.ai.MultiJvmIndexTest");
                listener.getReport().setTestMethod("runCase");
                listener.getReport().setDatasetId("worker" + workerIdx + "_case" + i);
                listener.getReport().setStartTimeMs(startTs + i);
                listener.getReport().setDurationMs(150L + i);
                final ExecutionEventBus bus = new ExecutionEventBus();
                bus.registerListener(listener);
                final PlaybookStep step = new PlaybookStep("Worker " + workerIdx + " step " + i);
                bus.dispatch(new StepStartedEvent(step, 0));
                bus.dispatch(new StepFinishedEvent(step, PlaybookStepStatus.SUCCESS));
                bus.dispatch(new SessionFinishedEvent(150L + i, true));
            }
        }
    }
}
