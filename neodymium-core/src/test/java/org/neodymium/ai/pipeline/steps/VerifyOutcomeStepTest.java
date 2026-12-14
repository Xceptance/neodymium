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

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import javax.imageio.ImageIO;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.neodymium.ai.action.Action;
import org.neodymium.ai.client.LlmRegistry;
import org.neodymium.ai.client.LlmResponse;
import org.neodymium.ai.client.MockLlmProvider;
import org.neodymium.ai.client.SutAttachment;
import org.neodymium.ai.client.TokenUsage;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.event.ExecutionEventBus;
import org.neodymium.ai.executor.MockSutState;
import org.neodymium.ai.executor.MockTargetExecutor;
import org.neodymium.ai.model.ContextLevel;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ConclusiveFailureException;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.pipeline.VerificationFailureException;
import org.neodymium.ai.prompt.VerificationIssue;
import org.neodymium.ai.prompt.VerificationResult;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.util.ScreenshotHasher;

/**
 * Unit test suite for {@link VerifyOutcomeStep}.
 * Tests semantic verification handling, missing session/executor checks, replay mode bypasses,
 * and JSON verification response parsing logic.
 *
 * @author AI-generated: Gemini 3.6 Flash
 * @author Xceptance GmbH 2026
 */
public class VerifyOutcomeStepTest
{
    private ExecutionContext context;
    private MockTargetExecutor targetExecutor;
    private MockLlmProvider mockLlmProvider;
    private AiSession session;

    @BeforeEach
    public void setUp()
    {
        final SessionData sessionData = new SessionData(new HashMap<>());
        targetExecutor = new MockTargetExecutor();
        mockLlmProvider = new MockLlmProvider();
        final LlmRegistry registry = new LlmRegistry();
        registry.setDefaultProvider(mockLlmProvider);
        registry.registerProvider(mockLlmProvider);
        final ExecutionEventBus eventBus = new ExecutionEventBus();

        session = AiSession.mock(sessionData, registry, eventBus, targetExecutor);
        context = session.getExecutionContext();

        context.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, targetExecutor);
        context.getTransientData().put("semanticVerification.enabled", true);
    }

    /**
     * Goal: Verifies that {@link VerifyOutcomeStep#execute} throws a {@link ConclusiveFailureException}
     * when no active {@link AiSession} is present in the context transient map.
     */
    @Test
    public void testMissingSessionThrowsException()
    {
        final ExecutionContext emptyContext = new ExecutionContext(new SessionData(new HashMap<>()));
        emptyContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, targetExecutor);
        emptyContext.getTransientData().put("semanticVerification.enabled", true);
        final VerifyOutcomeStep step = new VerifyOutcomeStep();

        // Expect exception when session key is missing
        Assertions.assertThrows(ConclusiveFailureException.class, () ->
        {
            step.execute(emptyContext);
        });
    }

    /**
     * Goal: Verifies that {@link VerifyOutcomeStep#execute} throws a {@link ConclusiveFailureException}
     * when no active {@link MockTargetExecutor} is present in the context transient map.
     */
    @Test
    public void testMissingExecutorThrowsException()
    {
        final ExecutionContext emptyContext = new ExecutionContext(new SessionData(new HashMap<>()));
        emptyContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
        emptyContext.getTransientData().put("semanticVerification.enabled", true);
        final VerifyOutcomeStep step = new VerifyOutcomeStep();

        // Expect exception when executor key is missing
        Assertions.assertThrows(ConclusiveFailureException.class, () ->
        {
            step.execute(emptyContext);
        });
    }

    /**
     * Goal: Verifies that semantic outcome verification is skipped when running in strict replay mode.
     */
    @Test
    public void testVerificationSkippedInReplayMode() throws Exception
    {
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        final PlaybookStep playbookStep = new PlaybookStep("Click sign in");
        context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);

        final VerifyOutcomeStep step = new VerifyOutcomeStep();

        // Expect execution in REPLAY_STRICT mode to complete without error or LLM calls
        Assertions.assertDoesNotThrow(() ->
        {
            step.execute(context);
        });
    }

    /**
     * Goal: Verifies that a valid JSON multi-rubric verification response passing all criteria
     * completes cleanly without recording any verification warnings.
     */
    @Test
    public void testSuccessfulOutcomeVerification() throws Exception
    {
        System.setProperty("neodymium.ai.semanticVerificationEnabled", "true");
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);
        final PlaybookStep playbookStep = new PlaybookStep("Click sign in");
        context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);

        final String jsonResponse = """
            {
              "rubrics": {
                "intentMatch": { "analysis": "Clicked sign in button", "score": "PASS" },
                "visualDelta": { "analysis": "Login form displayed", "score": "PASS" },
                "absenceOfErrors": { "analysis": "No visual errors", "score": "PASS" }
              },
              "overallVerdict": { "passed": true, "summary": "Step execution verified" }
            }
            """;
        mockLlmProvider.addResponse(new LlmResponse(jsonResponse, new TokenUsage(10, 10, 20), "mock-model"));

        final VerifyOutcomeStep step = new VerifyOutcomeStep();
        step.execute(context);

        @SuppressWarnings("unchecked")
        final List<String> warnings = (List<String>) context.getTransientData().get("verificationWarnings");
        // Assert no verification warnings recorded for passing outcome
        Assertions.assertTrue(warnings == null || warnings.isEmpty());
        Assertions.assertNotNull(playbookStep.getVerificationResult(), "Verification result must be stored on PlaybookStep");
        Assertions.assertTrue(playbookStep.getVerificationResult().passed());
        Assertions.assertEquals("Step execution verified", playbookStep.getVerificationResult().getOverallVerdict().summary());
        Assertions.assertEquals("PASS", playbookStep.getVerificationResult().getRubrics().intentMatch().score());
    }

    /**
     * Goal: Verifies that a failing verification rubric response throws a VerificationFailureException
     * when failOnError is true (default), marks the step FAILED, and records structured verification result.
     */
    @Test
    public void testFailedOutcomeVerificationThrowsException() throws Exception
    {
        System.setProperty("neodymium.ai.semanticVerificationEnabled", "true");
        System.setProperty("neodymium.ai.semanticVerification.failOnError", "true");
        try
        {
            context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);
            final PlaybookStep playbookStep = new PlaybookStep("Click sign in");
            context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);

            final String jsonResponse = """
                {
                  "rubrics": {
                    "intentMatch": { "analysis": "Sign in button was disabled", "score": "FAIL" },
                    "visualDelta": { "analysis": "Page state did not change", "score": "FAIL" },
                    "absenceOfErrors": { "analysis": "Error prompt visible", "score": "FAIL" }
                  },
                  "overallVerdict": { "passed": false, "summary": "Sign in button was disabled" }
                }
                """;
            mockLlmProvider.addResponse(new LlmResponse(jsonResponse, new TokenUsage(10, 10, 20), "mock-model"));

            final VerifyOutcomeStep step = new VerifyOutcomeStep();
            final VerificationFailureException thrown = Assertions.assertThrows(VerificationFailureException.class, () ->
            {
                step.execute(context);
            });

            Assertions.assertTrue(thrown.getMessage().contains("Sign in button was disabled"));
            Assertions.assertEquals(PlaybookStepStatus.FAILED, playbookStep.getStatus());
            Assertions.assertNotNull(playbookStep.getVerificationResult(), "Verification result must be stored on PlaybookStep");
            Assertions.assertFalse(playbookStep.getVerificationResult().passed());
            Assertions.assertEquals("FAIL", playbookStep.getVerificationResult().getRubrics().intentMatch().score());

            @SuppressWarnings("unchecked")
            final List<Object> warnings = (List<Object>) context.getTransientData().get("verificationWarnings");
            Assertions.assertNotNull(warnings);
            Assertions.assertEquals(1, warnings.size());
            Assertions.assertTrue(warnings.get(0).toString().contains("Sign in button was disabled"));
        }
        finally
        {
            System.clearProperty("neodymium.ai.semanticVerification.failOnError");
        }
    }

    /**
     * Goal: Verifies that when failOnError is explicitly disabled (false), failing verification
     * does not throw an exception, but records a diagnostic warning.
     */
    @Test
    public void testFailedOutcomeVerificationDiagnosticWarningMode() throws Exception
    {
        System.setProperty("neodymium.ai.semanticVerificationEnabled", "true");
        System.setProperty("neodymium.ai.semanticVerification.failOnError", "false");
        try
        {
            context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);
            final PlaybookStep playbookStep = new PlaybookStep("Click sign in");
            context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);

            final String jsonResponse = """
                {
                  "rubrics": {
                    "intentMatch": { "analysis": "Sign in button was disabled", "score": "FAIL" },
                    "visualDelta": { "analysis": "Page state did not change", "score": "FAIL" },
                    "absenceOfErrors": { "analysis": "Error prompt visible", "score": "FAIL" }
                  },
                  "overallVerdict": { "passed": false, "summary": "Sign in button was disabled" }
                }
                """;
            mockLlmProvider.addResponse(new LlmResponse(jsonResponse, new TokenUsage(10, 10, 20), "mock-model"));

            final VerifyOutcomeStep step = new VerifyOutcomeStep();
            step.execute(context);

            @SuppressWarnings("unchecked")
            final List<Object> warnings = (List<Object>) context.getTransientData().get("verificationWarnings");
            Assertions.assertNotNull(warnings);
            Assertions.assertEquals(1, warnings.size());
            Assertions.assertTrue(warnings.get(0).toString().contains("Sign in button was disabled"));
            Assertions.assertNotNull(playbookStep.getVerificationResult(), "Verification result must be stored on PlaybookStep");
            Assertions.assertFalse(playbookStep.getVerificationResult().passed());
        }
        finally
        {
            System.clearProperty("neodymium.ai.semanticVerification.failOnError");
        }
    }

    /**
     * Goal: Verifies that secret variable values are masked before LlmRequest is dispatched to provider during outcome verification.
     */
    @Test
    public void testVerifyOutcomeStepSecretMaskingInProvider() throws Exception
    {
        System.setProperty("neodymium.ai.semanticVerificationEnabled", "true");
        context.getSessionData().putDynamic("api_key", "SecretKey999!", true);
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);

        final PlaybookStep playbookStep = new PlaybookStep("Verify key SecretKey999! is active");
        context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
        context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Verify key SecretKey999! is active");

        final String jsonResponse = """
            {
              "rubrics": {
                "intentMatch": { "analysis": "Key verified", "score": "PASS" },
                "visualDelta": { "analysis": "UI match", "score": "PASS" },
                "absenceOfErrors": { "analysis": "No errors", "score": "PASS" }
              },
              "overallVerdict": { "passed": true, "summary": "Key verified" }
            }
            """;
        mockLlmProvider.addResponse(new LlmResponse(jsonResponse, new TokenUsage(10, 10, 20), "mock-model"));

        final VerifyOutcomeStep step = new VerifyOutcomeStep();
        try
        {
            ExecutionContext.setActiveContext(context);
            step.execute(context);
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }

        Assertions.assertNotNull(mockLlmProvider.getLastRequest(), "LlmRequest should be recorded by provider.");
        final String userMessage = mockLlmProvider.getLastRequest().userMessage();
        Assertions.assertTrue(userMessage.contains("[MASKED_VAR_api_key]"), "Outbound verification request user prompt should contain masked variable placeholder.");
        Assertions.assertFalse(userMessage.contains("SecretKey999!"), "Outbound verification request user prompt should NOT contain raw secret key.");
    }

    /**
     * Goal: Verifies that pure visual verification steps with empty actions do NOT consume
     * stale `KEY_POST_ACTION_STATE` from preceding action steps, and instead record their
     * visual baseline hash from the active `KEY_LAST_STATE` viewport capture.
     */
    @Test
    public void testVisualStepDoesNotConsumeStalePostActionState() throws Exception
    {
        final BufferedImage staleImg = new BufferedImage(1500, 2117, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g1 = staleImg.createGraphics();
        g1.setColor(Color.RED);
        g1.fillRect(0, 0, 1500, 2117);
        g1.dispose();

        final BufferedImage viewportImg = new BufferedImage(1500, 857, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g2 = viewportImg.createGraphics();
        g2.setColor(Color.GREEN);
        g2.fillRect(0, 0, 1500, 857);
        g2.dispose();

        final String staleBase64;
        try (final ByteArrayOutputStream baos = new ByteArrayOutputStream())
        {
            ImageIO.write(staleImg, "png", baos);
            staleBase64 = Base64.getEncoder().encodeToString(baos.toByteArray());
        }

        final String viewportBase64;
        try (final ByteArrayOutputStream baos = new ByteArrayOutputStream())
        {
            ImageIO.write(viewportImg, "png", baos);
            viewportBase64 = Base64.getEncoder().encodeToString(baos.toByteArray());
        }

        final MockSutState staleState = new MockSutState(
            "<html>stale</html>",
            List.of(new SutAttachment("image/png", "stale.png", staleBase64)),
            "stale_hash",
            Boolean.TRUE);

        final MockSutState viewportState = new MockSutState(
            "<html>viewport</html>",
            List.of(new SutAttachment("image/png", "viewport.png", viewportBase64)),
            "viewport_hash",
            Boolean.FALSE);

        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);
        context.getTransientData().put(ExecutionContext.KEY_POST_ACTION_STATE, staleState);
        context.getTransientData().put(ExecutionContext.KEY_LAST_STATE, viewportState);

        final PlaybookStep pureVisualStep = new PlaybookStep("Verify page header (visual)");
        context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, pureVisualStep);
        context.getTransientData().put("semanticVerification.enabled", false);

        final VerifyOutcomeStep step = new VerifyOutcomeStep();
        step.execute(context);

        final String expectedViewportHash = ScreenshotHasher.computeSsimMatrix(viewportBase64);
        final String expectedStaleHash = ScreenshotHasher.computeSsimMatrix(staleBase64);

        Assertions.assertNotNull(pureVisualStep.getScreenshotHash(), "Screenshot hash should be recorded.");
        Assertions.assertEquals(expectedViewportHash, pureVisualStep.getScreenshotHash(), "Baseline hash MUST match active viewport state, NOT stale full-page action state.");
        Assertions.assertNotEquals(expectedStaleHash, pureVisualStep.getScreenshotHash(), "Baseline hash must NOT match stale action state.");
        Assertions.assertNull(context.getTransientData().get(ExecutionContext.KEY_POST_ACTION_STATE), "KEY_POST_ACTION_STATE must be removed.");
    }

    /**
     * Goal: Verifies that semantic outcome verification includes both pre-action and post-action
     * image attachments when KEY_PRE_ACTION_STATE and KEY_POST_ACTION_STATE are populated.
     */
    @Test
    public void testOutcomeVerificationIncludesPreAndPostActionAttachments() throws Exception
    {
        final String preBase64 = Base64.getEncoder().encodeToString("pre_img".getBytes(StandardCharsets.UTF_8));
        final String postBase64 = Base64.getEncoder().encodeToString("post_img".getBytes(StandardCharsets.UTF_8));

        final MockSutState preState = new MockSutState(
            "<html>pre</html>",
            List.of(new SutAttachment("image/png", "pre.png", preBase64)),
            "pre_hash");
        final MockSutState postState = new MockSutState(
            "<html>post</html>",
            List.of(new SutAttachment("image/png", "post.png", postBase64)),
            "post_hash");

        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);
        context.getTransientData().put(ExecutionContext.KEY_PRE_ACTION_STATE, preState);
        context.getTransientData().put(ExecutionContext.KEY_POST_ACTION_STATE, postState);
        context.getTransientData().put("semanticVerification.enabled", true);

        final PlaybookStep step = new PlaybookStep("Click purchase");
        context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);

        final String jsonResponse = """
            {
              "rubrics": {
                "intentMatch": { "analysis": "Clicked purchase", "score": "PASS" },
                "visualDelta": { "analysis": "Confirmation shown", "score": "PASS" },
                "absenceOfErrors": { "analysis": "No errors", "score": "PASS" }
              },
              "overallVerdict": { "passed": true, "summary": "Order placed successfully" }
            }
            """;
        mockLlmProvider.addResponse(new LlmResponse(jsonResponse, new TokenUsage(10, 10, 20), "mock-model"));

        final VerifyOutcomeStep verifyOutcomeStep = new VerifyOutcomeStep();
        verifyOutcomeStep.execute(context);

        Assertions.assertNotNull(mockLlmProvider.getLastRequest(), "LLM request must have been sent.");
        Assertions.assertEquals(2, mockLlmProvider.getLastRequest().attachments().size(), "Both pre-action and post-action screenshots must be passed.");
        Assertions.assertEquals(preBase64, mockLlmProvider.getLastRequest().attachments().get(0).base64Data());
        Assertions.assertEquals(postBase64, mockLlmProvider.getLastRequest().attachments().get(1).base64Data());
    }

    /**
     * Verifies that for a visual step with full-page requirements (visual: full) and empty actions,
     * KEY_POST_ACTION_STATE is preserved and used to compute the baseline hash rather than being
     * discarded in favor of an active viewport KEY_LAST_STATE.
     */
    @Test
    public void testVisualStepWithFullPagePreservesPostActionState() throws Exception
    {
        final BufferedImage fullPageImg = new BufferedImage(1500, 2117, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g1 = fullPageImg.createGraphics();
        g1.setColor(Color.RED);
        g1.fillRect(0, 0, 1500, 2117);
        g1.dispose();

        final BufferedImage viewportImg = new BufferedImage(1500, 857, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g2 = viewportImg.createGraphics();
        g2.setColor(Color.GREEN);
        g2.fillRect(0, 0, 1500, 857);
        g2.dispose();

        final String fullPageBase64;
        try (final ByteArrayOutputStream baos = new ByteArrayOutputStream())
        {
            ImageIO.write(fullPageImg, "png", baos);
            fullPageBase64 = Base64.getEncoder().encodeToString(baos.toByteArray());
        }

        final String viewportBase64;
        try (final ByteArrayOutputStream baos = new ByteArrayOutputStream())
        {
            ImageIO.write(viewportImg, "png", baos);
            viewportBase64 = Base64.getEncoder().encodeToString(baos.toByteArray());
        }

        final MockSutState postActionState = new MockSutState(
            "<html>fullpage</html>",
            List.of(new SutAttachment("image/png", "fullpage.png", fullPageBase64)),
            "fullpage_hash");

        final MockSutState lastState = new MockSutState(
            "<html>viewport</html>",
            List.of(new SutAttachment("image/png", "viewport.png", viewportBase64)),
            "viewport_hash");

        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);
        context.getTransientData().put(ExecutionContext.KEY_POST_ACTION_STATE, postActionState);
        context.getTransientData().put(ExecutionContext.KEY_LAST_STATE, lastState);

        final PlaybookStep fullPageVisualStep = new PlaybookStep("Verify checkmark on page (visual: full)");
        context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, fullPageVisualStep);
        context.getTransientData().put("semanticVerification.enabled", false);

        final VerifyOutcomeStep step = new VerifyOutcomeStep();
        step.execute(context);

        final String expectedFullPageHash = ScreenshotHasher.computeSsimMatrix(fullPageBase64);
        final String expectedViewportHash = ScreenshotHasher.computeSsimMatrix(viewportBase64);

        Assertions.assertNotNull(fullPageVisualStep.getScreenshotHash(), "Screenshot hash should be recorded.");
        Assertions.assertEquals(expectedFullPageHash, fullPageVisualStep.getScreenshotHash(), "Baseline hash MUST match full-page state from KEY_POST_ACTION_STATE.");
        Assertions.assertNotEquals(expectedViewportHash, fullPageVisualStep.getScreenshotHash(), "Baseline hash must NOT match viewport state.");
        Assertions.assertTrue(fullPageVisualStep.isFullPage(), "Step must be marked as fullPage.");
    }

    /**
     * Verifies that when a playbook step executes a coordinate action (e.g. coord:.container@10,20),
     * VerifyOutcomeStep forces fullPage to false and does not serialize fullPage=true even if
     * context level is VISUAL_LEAN.
     */
    @Test
    public void testCoordinateStepEnforcesViewportScreenshotAndClearsFullPage() throws Exception
    {
        final BufferedImage img = new BufferedImage(300, 300, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = img.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 300, 300);
        g.dispose();

        final String base64;
        try (final ByteArrayOutputStream baos = new ByteArrayOutputStream())
        {
            ImageIO.write(img, "png", baos);
            base64 = Base64.getEncoder().encodeToString(baos.toByteArray());
        }

        final MockSutState state = new MockSutState(
            "<html><body><button class='btn'>Add</button></body></html>",
            List.of(new SutAttachment("image/png", "viewport.png", base64)),
            "content_hash");

        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);
        context.getTransientData().put(ExecutionContext.KEY_POST_ACTION_STATE, state);
        context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.VISUAL_LEAN);

        final PlaybookStep coordStep = new PlaybookStep("Click add to cart button via coordinate");
        coordStep.setFullPage(true);
        final Action clickAction = new Action("CLICK", "coord:.container@50,50", List.of(), "Add to cart", "");
        coordStep.setActions(List.of(clickAction));

        context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, coordStep);
        context.getTransientData().put("semanticVerification.enabled", false);

        final VerifyOutcomeStep step = new VerifyOutcomeStep();
        step.execute(context);

        Assertions.assertNotNull(coordStep.getScreenshotHash(), "Screenshot hash should be recorded.");
        Assertions.assertEquals(ScreenshotHasher.TILE_SSIM_MATRIX_DIM, coordStep.getScreenshotHashDim(), "Coordinate target must use tile SSIM dimension (32).");
        Assertions.assertFalse(coordStep.isFullPage(), "Coordinate step must explicitly enforce fullPage=false.");
    }

    /**
     * Verifies that when an interactive step with selector-based actions escalates to VISUAL_LEAN during
     * live execution, VerifyOutcomeStep does NOT record a visual baseline hash or set fullPage=true.
     */
    @Test
    public void testInteractiveStepEscalatingToVisualLeanDoesNotRecordBaselineOrSetFullPage() throws Exception
    {
        final BufferedImage img = new BufferedImage(1500, 857, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = img.createGraphics();
        g.setColor(Color.LIGHT_GRAY);
        g.fillRect(0, 0, 1500, 857);
        g.dispose();

        final String base64;
        try (final ByteArrayOutputStream baos = new ByteArrayOutputStream())
        {
            ImageIO.write(img, "png", baos);
            base64 = Base64.getEncoder().encodeToString(baos.toByteArray());
        }

        final MockSutState state = new MockSutState(
            "<html><body><button id='add-btn'>Add to Cart</button></body></html>",
            List.of(new SutAttachment("image/png", "viewport.png", base64)),
            "content_hash");

        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);
        context.getTransientData().put(ExecutionContext.KEY_POST_ACTION_STATE, state);
        context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.VISUAL_LEAN);

        final PlaybookStep interactiveStep = new PlaybookStep("Locate the first product card: Click Add to Cart");
        final Action clickAction = new Action("CLICK", "#add-btn", List.of(), "Click Add to Cart", "");
        interactiveStep.setActions(List.of(clickAction));

        context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, interactiveStep);
        context.getTransientData().put("semanticVerification.enabled", false);

        final VerifyOutcomeStep step = new VerifyOutcomeStep();
        step.execute(context);

        Assertions.assertNull(interactiveStep.getScreenshotHash(), "Interactive selector step must NOT record a visual baseline hash.");
        Assertions.assertFalse(Boolean.TRUE.equals(interactiveStep.isFullPage()), "Interactive step must NOT be marked fullPage.");
    }

    /**
     * Verifies that a viewport-scoped visual step (visual) evaluated while context level is VISUAL_LEAN
     * records a viewport baseline hash and explicitly enforces fullPage=false rather than inheriting fullPage=true.
     */
    @Test
    public void testViewportVisualStepEscalatingToVisualLeanEnforcesViewportFullPageFalse() throws Exception
    {
        final BufferedImage img = new BufferedImage(1500, 857, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = img.createGraphics();
        g.setColor(Color.ORANGE);
        g.fillRect(0, 0, 1500, 857);
        g.dispose();

        final String base64;
        try (final ByteArrayOutputStream baos = new ByteArrayOutputStream())
        {
            ImageIO.write(img, "png", baos);
            base64 = Base64.getEncoder().encodeToString(baos.toByteArray());
        }

        final MockSutState state = new MockSutState(
            "<html><body><div>Header banner</div></body></html>",
            List.of(new SutAttachment("image/png", "viewport.png", base64)),
            "content_hash");

        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);
        context.getTransientData().put(ExecutionContext.KEY_LAST_STATE, state);
        context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.VISUAL_LEAN);

        final PlaybookStep visualStep = new PlaybookStep("Verify header banner matches design (visual)");
        context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, visualStep);
        context.getTransientData().put("semanticVerification.enabled", false);

        final VerifyOutcomeStep step = new VerifyOutcomeStep();
        step.execute(context);

        Assertions.assertNotNull(visualStep.getScreenshotHash(), "Viewport visual step must record a screenshot hash.");
        Assertions.assertEquals(ScreenshotHasher.DEFAULT_SSIM_MATRIX_DIM, visualStep.getScreenshotHashDim());
        Assertions.assertFalse(visualStep.isFullPage(), "Viewport visual step must enforce fullPage=false even at VISUAL_LEAN.");
    }

    /**
     * Regression test for GitLab #172: Verifies that a pure (visual) verification step with empty actions
     * and fullPage=false hashes the matching viewport KEY_POST_ACTION_STATE instead of discarding it and
     * falling back to a full-page KEY_LAST_STATE captured during an escalated multi-turn loop, and that
     * strict replay passes via VisualBaselineGateStep.
     */
    @Test
    public void testPureViewportVisualStepUsesViewportPostActionStateOverFullPageLastState() throws Exception
    {
        final String fullPageBase64 = renderPatternImageBase64(1500, 2125, Color.WHITE, Color.BLUE, true);
        final String viewportBase64 = renderPatternImageBase64(1500, 857, Color.WHITE, Color.GREEN, false);

        final MockSutState fullPageLastState = new MockSutState(
            "<html>fullpage</html>",
            List.of(new SutAttachment("image/png", "fullpage.png", fullPageBase64)),
            "fullpage_hash",
            Boolean.TRUE);

        final MockSutState viewportPostState = new MockSutState(
            "<html>viewport</html>",
            List.of(new SutAttachment("image/png", "viewport.png", viewportBase64)),
            "viewport_hash",
            Boolean.FALSE);

        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_RECORDING);
        context.getTransientData().put(ExecutionContext.KEY_LAST_STATE, fullPageLastState);
        context.getTransientData().put(ExecutionContext.KEY_POST_ACTION_STATE, viewportPostState);
        context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.VISUAL_LEAN);
        context.getTransientData().put("semanticVerification.enabled", false);

        final PlaybookStep visualStep = new PlaybookStep("Die gezeigte Landesflagge ist die Flagge von \"Germany\" (visual).");
        context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, visualStep);

        final VerifyOutcomeStep step = new VerifyOutcomeStep();
        step.execute(context);

        final String expectedViewportHash = ScreenshotHasher.computeSsimMatrix(viewportBase64);
        final String expectedFullPageHash = ScreenshotHasher.computeSsimMatrix(fullPageBase64);

        Assertions.assertEquals(expectedViewportHash, visualStep.getScreenshotHash(),
            "Pure viewport (visual) step must hash the viewport KEY_POST_ACTION_STATE, not full-page KEY_LAST_STATE.");
        Assertions.assertNotEquals(expectedFullPageHash, visualStep.getScreenshotHash(),
            "Baseline hash must not come from full-page KEY_LAST_STATE.");
        Assertions.assertFalse(visualStep.isFullPage(), "Step must be recorded with fullPage=false.");

        final MockTargetExecutor replayExecutor = new MockTargetExecutor();
        replayExecutor.enqueueState(viewportPostState);
        replayExecutor.enqueueState(viewportPostState);

        final AiSession replaySession = AiSession.mock(new SessionData(new HashMap<>()), session.getLlmRegistry(), new ExecutionEventBus(), replayExecutor);
        final ExecutionContext replayContext = replaySession.getExecutionContext();
        replayContext.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        replayContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, replayExecutor);

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(visualStep, replaySession);
        final boolean matched = Assertions.assertDoesNotThrow(() -> gateStep.executeGate(replayContext));
        Assertions.assertTrue(matched, "Strict replay of recorded pure viewport visual step must pass and short-circuit.");
        Assertions.assertEquals(List.of(false), replayExecutor.getCapturedFullPageFlags());
    }

    /**
     * Verifies that when KEY_POST_ACTION_STATE is absent for a pure (visual) step (fullPage=false)
     * and KEY_LAST_STATE holds a full-page capture under an escalated VISUAL_LEAN context level,
     * VerifyOutcomeStep rejects the mismatched KEY_LAST_STATE and captures a fresh viewport state
     * using ContextLevel.VISUAL and isFullPage=false.
     */
    @Test
    public void testPureViewportVisualStepWithoutPostActionStateRejectsFullPageLastStateAndCapturesFreshViewport() throws Exception
    {
        final String fullPageBase64 = renderPatternImageBase64(1500, 2125, Color.WHITE, Color.BLUE, true);
        final String viewportBase64 = renderPatternImageBase64(1500, 857, Color.WHITE, Color.GREEN, false);

        final MockSutState fullPageLastState = new MockSutState(
            "<html>fullpage</html>",
            List.of(new SutAttachment("image/png", "fullpage.png", fullPageBase64)),
            "fullpage_hash",
            Boolean.TRUE);

        final MockSutState freshViewportState = new MockSutState(
            "<html>viewport</html>",
            List.of(new SutAttachment("image/png", "viewport.png", viewportBase64)),
            "viewport_hash",
            Boolean.FALSE);
        targetExecutor.enqueueState(freshViewportState);

        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);
        context.getTransientData().put(ExecutionContext.KEY_LAST_STATE, fullPageLastState);
        context.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, ContextLevel.VISUAL_LEAN);
        context.getTransientData().put("semanticVerification.enabled", false);

        final PlaybookStep visualStep = new PlaybookStep("Die gezeigte Landesflagge ist die Flagge von \"Germany\" (visual).");
        context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, visualStep);

        final VerifyOutcomeStep step = new VerifyOutcomeStep();
        step.execute(context);

        final String expectedViewportHash = ScreenshotHasher.computeSsimMatrix(viewportBase64);
        Assertions.assertEquals(List.of(false), targetExecutor.getCapturedFullPageFlags(),
            "Fallback capture must request isFullPage=false.");
        Assertions.assertEquals(List.of(ContextLevel.VISUAL), targetExecutor.getCapturedContextLevels(),
            "Fallback viewport capture must use ContextLevel.VISUAL, not escalated VISUAL_LEAN.");
        Assertions.assertEquals(expectedViewportHash, visualStep.getScreenshotHash(),
            "Baseline hash must match freshly captured viewport screenshot.");
        Assertions.assertFalse(visualStep.isFullPage(), "Step must be marked fullPage=false.");
    }

    /**
     * Verifies that when KEY_POST_ACTION_STATE is absent for a (visual: full) step
     * and KEY_LAST_STATE holds a viewport-only capture, VerifyOutcomeStep rejects the
     * mismatched KEY_LAST_STATE and captures a fresh full-page state using ContextLevel.VISUAL_LEAN.
     */
    @Test
    public void testPureFullPageVisualStepWithoutPostActionStateRejectsViewportLastStateAndCapturesFreshFullPage() throws Exception
    {
        final String viewportBase64 = renderPatternImageBase64(1500, 857, Color.WHITE, Color.GREEN, false);
        final String fullPageBase64 = renderPatternImageBase64(1500, 2125, Color.WHITE, Color.BLUE, true);

        final MockSutState viewportLastState = new MockSutState(
            "<html>viewport</html>",
            List.of(new SutAttachment("image/png", "viewport.png", viewportBase64)),
            "viewport_hash",
            Boolean.FALSE);

        final MockSutState freshFullPageState = new MockSutState(
            "<html>fullpage</html>",
            List.of(new SutAttachment("image/png", "fullpage.png", fullPageBase64)),
            "fullpage_hash",
            Boolean.TRUE);
        targetExecutor.enqueueState(freshFullPageState);

        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);
        context.getTransientData().put(ExecutionContext.KEY_LAST_STATE, viewportLastState);
        context.getTransientData().put("semanticVerification.enabled", false);

        final PlaybookStep fullPageStep = new PlaybookStep("Verify full page summary (visual: full)");
        context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, fullPageStep);

        final VerifyOutcomeStep step = new VerifyOutcomeStep();
        step.execute(context);

        final String expectedFullPageHash = ScreenshotHasher.computeSsimMatrix(fullPageBase64);
        Assertions.assertEquals(List.of(true), targetExecutor.getCapturedFullPageFlags(),
            "Fallback capture for (visual: full) must request isFullPage=true.");
        Assertions.assertEquals(List.of(ContextLevel.VISUAL_LEAN), targetExecutor.getCapturedContextLevels(),
            "Fallback full-page capture must use ContextLevel.VISUAL_LEAN.");
        Assertions.assertEquals(expectedFullPageHash, fullPageStep.getScreenshotHash(),
            "Baseline hash must match freshly captured full-page screenshot.");
        Assertions.assertTrue(fullPageStep.isFullPage(), "Step must be marked fullPage=true.");
    }

    /**
     * Goal: Verifies that diagnostic warning mode masks sensitive dynamic variables in both the
     * recorded {@link VerificationIssue} instruction and verdict summary without exposing raw secrets.
     */
    @Test
    public void testFailedOutcomeVerificationDiagnosticModeMasksSensitiveVariables() throws Exception
    {
        System.setProperty("neodymium.ai.semanticVerificationEnabled", "true");
        System.setProperty("neodymium.ai.semanticVerification.failOnError", "false");
        try
        {
            context.getSessionData().putDynamic("api_key", "SecretKey999!", true);
            context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);

            final PlaybookStep playbookStep = new PlaybookStep("Verify ${api_key} worked");
            context.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, playbookStep);
            context.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Verify ${api_key} worked");

            final String jsonResponse = """
                {
                  "rubrics": {
                    "intentMatch": { "analysis": "Checked SecretKey999! in response", "score": "FAIL" },
                    "visualDelta": { "analysis": "State unchanged for SecretKey999!", "score": "FAIL" },
                    "absenceOfErrors": { "analysis": "Error visible: SecretKey999!", "score": "FAIL" }
                  },
                  "overallVerdict": { "passed": false, "summary": "Action for SecretKey999! failed" }
                }
                """;
            mockLlmProvider.addResponse(new LlmResponse(jsonResponse, new TokenUsage(10, 10, 20), "mock-model"));

            final VerifyOutcomeStep step = new VerifyOutcomeStep();
            step.execute(context);

            final Object rawWarnings = context.getTransientData().get(ExecutionContext.KEY_VERIFICATION_WARNINGS);
            final List<?> warnings = Assertions.assertInstanceOf(List.class, rawWarnings);
            Assertions.assertEquals(1, warnings.size());

            final VerificationIssue issue = Assertions.assertInstanceOf(VerificationIssue.class, warnings.get(0));
            Assertions.assertTrue(
                issue.instruction().contains("${api_key}") || issue.instruction().contains("[MASKED_VAR_api_key]"),
                "Recorded instruction must preserve masked variable placeholder rather than secret value");
            Assertions.assertFalse(issue.instruction().contains("SecretKey999!"),
                "Recorded instruction must not leak raw secret value");
            Assertions.assertFalse(issue.summary().contains("SecretKey999!"),
                "Recorded verdict summary must not leak raw secret value");
            Assertions.assertTrue(issue.summary().contains("[MASKED_VAR_api_key]"),
                "Recorded verdict summary must mask echoed secret values");
            Assertions.assertFalse(issue.intentAnalysis().contains("SecretKey999!"),
                "Recorded intent analysis must not leak raw secret value");
            Assertions.assertFalse(issue.visualAnalysis().contains("SecretKey999!"),
                "Recorded visual analysis must not leak raw secret value");
            Assertions.assertFalse(issue.errorAnalysis().contains("SecretKey999!"),
                "Recorded error analysis must not leak raw secret value");

            final VerificationResult recordedResult = playbookStep.getVerificationResult();
            Assertions.assertNotNull(recordedResult, "PlaybookStep must retain sanitized verificationResult");
            Assertions.assertFalse(recordedResult.getOverallVerdict().summary().contains("SecretKey999!"),
                "PlaybookStep verificationResult summary must not leak raw secret value");
            Assertions.assertTrue(recordedResult.getOverallVerdict().summary().contains("[MASKED_VAR_api_key]"),
                "PlaybookStep verificationResult summary must mask echoed secret values");
            Assertions.assertFalse(recordedResult.getRubrics().intentMatch().analysis().contains("SecretKey999!"),
                "PlaybookStep intentMatch analysis must not leak raw secret value");
            Assertions.assertTrue(recordedResult.getRubrics().intentMatch().analysis().contains("[MASKED_VAR_api_key]"),
                "PlaybookStep intentMatch analysis must mask echoed secret values");
            Assertions.assertFalse(recordedResult.getRubrics().visualDelta().analysis().contains("SecretKey999!"),
                "PlaybookStep visualDelta analysis must not leak raw secret value");
            Assertions.assertFalse(recordedResult.getRubrics().absenceOfErrors().analysis().contains("SecretKey999!"),
                "PlaybookStep absenceOfErrors analysis must not leak raw secret value");
        }
        finally
        {
            System.clearProperty("neodymium.ai.semanticVerification.failOnError");
        }
    }

    private static String renderPatternImageBase64(
        final int width,
        final int height,
        final Color bgColor,
        final Color accentColor,
        final boolean includeLowerSection
    ) throws Exception
    {
        final BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = img.createGraphics();
        g.setColor(bgColor);
        g.fillRect(0, 0, width, height);
        g.setColor(accentColor);
        g.fillRect(40, 20, Math.max(10, width - 80), 80);
        if (includeLowerSection && height > 1200)
        {
            g.setColor(Color.DARK_GRAY);
            g.fillRect(40, 1100, Math.max(10, width - 80), 400);
        }
        g.dispose();

        try (final ByteArrayOutputStream baos = new ByteArrayOutputStream())
        {
            ImageIO.write(img, "png", baos);
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        }
    }
}
