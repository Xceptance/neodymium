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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.codeborne.selenide.WebDriverRunner;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.client.SutAttachment;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.event.ExecutionEventBus;
import org.neodymium.ai.executor.MockSutState;
import org.neodymium.ai.executor.MockTargetExecutor;
import org.neodymium.ai.model.ContextLevel;
import org.neodymium.ai.model.DomFeatureVector;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.DivergenceException;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.pipeline.HealingRequiredException;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.util.ScreenshotHasher;
import org.neodymium.util.Neodymium;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;

/**
 * Unit tests for {@link VisualBaselineGateStep}.
 *
 * @author AI-generated: Gemini 3.7 Flash
 * @author Xceptance GmbH 2026
 */
public class VisualBaselineGateStepTest
{
    @AfterEach
    public void tearDown()
    {
        try
        {
            if (WebDriverRunner.hasWebDriverStarted())
            {
                WebDriverRunner.closeWebDriver();
            }
        }
        finally
        {
            System.clearProperty(AiConfiguration.PROP_COORDINATE_SSIM_MIN_SCORE);
            ExecutionContext.setActiveContext(null);
            Neodymium.clearThreadContext();
            AiConfiguration.resetInstance();
        }
    }

    @Test
    public void testNonReplayModeBypassesCheck()
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.LLM_ONLY);

        final PlaybookStep step = new PlaybookStep("Verify logo is visible");
        step.setScreenshotHash("a1b2c3d4e5f6");

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(step, session);
        assertDoesNotThrow(() -> gateStep.execute(context));
    }

    @Test
    public void testReplayWithMatchingVisualBaseline() throws IOException
    {
        final BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = img.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 200, 200);
        g.dispose();

        final String base64Png = encodeToBase64(img);
        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState state = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Png)),
            "content_hash");
        executor.enqueueState(state);
        executor.enqueueState(state);

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final String hash = ScreenshotHasher.computeSsimMatrix(base64Png);
        final PlaybookStep step = new PlaybookStep("Verify logo (visual: full)");
        step.setScreenshotHash(hash);

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(step, session);
        assertDoesNotThrow(() -> gateStep.execute(context));

        assertNotNull(step.getSsimScore());
        assertEquals(1.0, step.getSsimScore(), 0.001);
        assertNotNull(step.getBaselineMatrixPng());
        assertNotNull(step.getReplayMatrixPng());
        assertEquals(128, step.getScreenshotHashDim());
    }

    @Test
    public void testReplayWithDivergentVisualBaseline_throwsDivergenceException() throws IOException
    {
        final BufferedImage img1 = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g1 = img1.createGraphics();
        g1.setColor(Color.WHITE);
        g1.fillRect(0, 0, 200, 200);
        g1.dispose();

        final BufferedImage img2 = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g2 = img2.createGraphics();
        g2.setColor(Color.BLACK);
        g2.fillRect(0, 0, 200, 200);
        g2.dispose();

        final String base64Png1 = encodeToBase64(img1);
        final String base64Png2 = encodeToBase64(img2);

        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState state2 = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Png2)),
            "content_hash");
        for (int i = 0; i < 6; i++)
        {
            executor.enqueueState(state2);
        }

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final String hash1 = ScreenshotHasher.computeSsimMatrix(base64Png1);
        final PlaybookStep step = new PlaybookStep("Verify logo (visual: full)");
        step.setScreenshotHash(hash1);

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(step, session);
        assertThrows(DivergenceException.class, () -> gateStep.execute(context));

        assertNotNull(step.getSsimScore());
        assertTrue(step.getSsimScore() < 0.99);
        assertNotNull(step.getBaselineMatrixPng());
        assertNotNull(step.getReplayMatrixPng());
    }

    @Test
    public void testReplayWithDivergentVisualBaseline_withAssertAction_throwsDivergenceException() throws IOException
    {
        final BufferedImage img1 = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g1 = img1.createGraphics();
        g1.setColor(Color.WHITE);
        g1.fillRect(0, 0, 200, 200);
        g1.dispose();

        final BufferedImage img2 = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g2 = img2.createGraphics();
        g2.setColor(Color.BLACK);
        g2.fillRect(0, 0, 200, 200);
        g2.dispose();

        final String base64Png1 = encodeToBase64(img1);
        final String base64Png2 = encodeToBase64(img2);

        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState state2 = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Png2)),
            "content_hash");
        for (int i = 0; i < 6; i++)
        {
            executor.enqueueState(state2);
        }

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final String hash1 = ScreenshotHasher.computeSsimMatrix(base64Png1);
        final PlaybookStep step = new PlaybookStep("Verify logo (visual)");
        step.setScreenshotHash(hash1);
        final Action assertAction = new Action("ASSERT", "#logo", "visible");
        step.getActions().add(assertAction);

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(step, session);
        assertThrows(DivergenceException.class, () -> gateStep.execute(context));

        assertNotNull(step.getSsimScore());
        assertTrue(step.getSsimScore() < 0.99);
    }

    @Test
    public void testReplayWithMatchingVisualBaseline_withAssertAction_shortCircuits() throws IOException
    {
        final BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = img.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 200, 200);
        g.dispose();

        final String base64Png = encodeToBase64(img);
        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState state = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Png)),
            "content_hash");
        executor.enqueueState(state);
        executor.enqueueState(state);

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final String hash = ScreenshotHasher.computeSsimMatrix(base64Png);
        final PlaybookStep step = new PlaybookStep("Verify logo (visual)");
        step.setScreenshotHash(hash);
        final Action assertAction = new Action("ASSERT", "#logo", "visible");
        step.getActions().add(assertAction);

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(step, session);
        assertDoesNotThrow(() -> gateStep.execute(context));

        assertNotNull(step.getSsimScore());
        assertEquals(1.0, step.getSsimScore(), 0.001);
    }

    @Test
    public void testReplayWithMatchingVisualBaseline_withFullPageProperty_withoutInstructionTag() throws IOException
    {
        final BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = img.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, 200, 200);
        g.dispose();

        final String base64Png = encodeToBase64(img);
        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState state = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Png)),
            "content_hash");
        executor.enqueueState(state);
        executor.enqueueState(state);

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final String hash = ScreenshotHasher.computeSsimMatrix(base64Png);
        final PlaybookStep step = new PlaybookStep("Verify logo");
        step.setFullPage(true);
        step.setScreenshotHash(hash);
        final Action assertAction = new Action("ASSERT", "#logo", "visible");
        step.getActions().add(assertAction);

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(step, session);
        assertDoesNotThrow(() -> gateStep.execute(context));

        assertNotNull(step.getSsimScore());
        assertEquals(1.0, step.getSsimScore(), 0.001);
    }

    @Test
    public void testReplayWithMutatingAction_preActionGateDoesNotThrowDivergence() throws IOException
    {
        final BufferedImage img1 = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g1 = img1.createGraphics();
        g1.setColor(Color.WHITE);
        g1.fillRect(0, 0, 200, 200);
        g1.dispose();

        final BufferedImage img2 = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g2 = img2.createGraphics();
        g2.setColor(Color.BLACK);
        g2.fillRect(0, 0, 200, 200);
        g2.dispose();

        final String base64Png1 = encodeToBase64(img1);
        final String base64Png2 = encodeToBase64(img2);

        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState state2 = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Png2)),
            "content_hash");
        executor.enqueueState(state2);

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final String hash1 = ScreenshotHasher.computeSsimMatrix(base64Png1);
        final PlaybookStep step = new PlaybookStep("Scroll and verify filter (visual)");
        step.setScreenshotHash(hash1);
        final Action scrollAction = new Action("SCROLL", "", "down");
        step.getActions().add(scrollAction);

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(step, session);
        assertFalse(gateStep.isPureVerification());
        final boolean bypassed = assertDoesNotThrow(() -> gateStep.executeGate(context));
        assertFalse(bypassed);
    }

    @Test
    public void testReplayWithMutatingCoordinateAction_preActionGateDefersAndDoesNotThrowDivergence() throws IOException
    {
        final BufferedImage img1 = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g1 = img1.createGraphics();
        g1.setColor(Color.WHITE);
        g1.fillRect(0, 0, 200, 200);
        g1.dispose();

        final BufferedImage img2 = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g2 = img2.createGraphics();
        g2.setColor(Color.BLACK);
        g2.fillRect(0, 0, 200, 200);
        g2.dispose();

        final String base64Png1 = encodeToBase64(img1);
        final String base64Png2 = encodeToBase64(img2);

        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState state2 = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Png2)),
            "content_hash");
        executor.enqueueState(state2);

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        // Baseline tile SSIM hash from post-action state
        final String tileHash1 = ScreenshotHasher.computeTileSsimMatrix(base64Png1, 100, 100, 32);
        final PlaybookStep step = new PlaybookStep("Locate third card and add to cart");
        step.setScreenshotHash(tileHash1);
        step.setScreenshotHashDim(ScreenshotHasher.TILE_SSIM_MATRIX_DIM);
        final Action coordClickAction = new Action("CLICK", "coord:100,100", null);
        step.getActions().add(coordClickAction);

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(step, session);
        assertFalse(gateStep.isPureVerification());
        // Must defer and NOT throw DivergenceException pre-action despite pre-action state being black (different from baseline white)
        final boolean bypassed = assertDoesNotThrow(() -> gateStep.executeGate(context));
        assertFalse(bypassed);
    }

    @Test
    public void testReplayWithMutatingCoordinateAction_postActionCheckWithMatchingBaseline_succeeds() throws IOException
    {
        final BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 200, 200);
        g.dispose();

        final String base64Png = encodeToBase64(img);

        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState state = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Png)),
            "content_hash");
        executor.enqueueState(state);

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_POST_ACTION_STATE, state);

        final String tileHash = ScreenshotHasher.computeTileSsimMatrix(base64Png, 100, 100, 32);
        final PlaybookStep step = new PlaybookStep("Locate third card and add to cart");
        step.setScreenshotHash(tileHash);
        step.setScreenshotHashDim(ScreenshotHasher.TILE_SSIM_MATRIX_DIM);
        final Action coordClickAction = new Action("CLICK", "coord:100,100", null);
        step.getActions().add(coordClickAction);

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(step, session);
        assertDoesNotThrow(() -> gateStep.executePostActionCheck(context));
        assertNotNull(step.getSsimScore());
        assertTrue(step.getSsimScore() >= 0.95);
    }

    @Test
    public void testReplayWithMutatingAction_postActionCheckWithMatchingBaseline_succeeds() throws IOException
    {
        final BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = img.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 200, 200);
        g.dispose();

        final String base64Png = encodeToBase64(img);
        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState postState = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Png)),
            "content_hash");

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_POST_ACTION_STATE, postState);

        final String hash = ScreenshotHasher.computeSsimMatrix(base64Png);
        final PlaybookStep step = new PlaybookStep("Scroll and verify filter (visual)");
        step.setScreenshotHash(hash);
        final Action scrollAction = new Action("SCROLL", "", "down");
        step.getActions().add(scrollAction);

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(step, session);
        assertDoesNotThrow(() -> gateStep.executePostActionCheck(context));

        assertNotNull(step.getSsimScore());
        assertEquals(1.0, step.getSsimScore(), 0.001);
        assertNotNull(step.getBaselineMatrixPng());
        assertNotNull(step.getReplayMatrixPng());
    }

    @Test
    public void testReplayWithMutatingAction_postActionCheckWithDivergentBaseline_throwsDivergenceException() throws IOException
    {
        final BufferedImage img1 = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g1 = img1.createGraphics();
        g1.setColor(Color.WHITE);
        g1.fillRect(0, 0, 200, 200);
        g1.dispose();

        final BufferedImage img2 = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g2 = img2.createGraphics();
        g2.setColor(Color.BLACK);
        g2.fillRect(0, 0, 200, 200);
        g2.dispose();

        final String base64Png1 = encodeToBase64(img1);
        final String base64Png2 = encodeToBase64(img2);

        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState postState = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Png2)),
            "content_hash");

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_POST_ACTION_STATE, postState);

        final String hash1 = ScreenshotHasher.computeSsimMatrix(base64Png1);
        final PlaybookStep step = new PlaybookStep("Scroll and verify filter (visual)");
        step.setScreenshotHash(hash1);
        final Action scrollAction = new Action("SCROLL", "", "down");
        step.getActions().add(scrollAction);

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(step, session);
        assertThrows(DivergenceException.class, () -> gateStep.executePostActionCheck(context));

        assertNotNull(step.getSsimScore());
        assertTrue(step.getSsimScore() < 0.99);
    }

    @Test
    public void testReplayWithMutatingAction_postActionCheck_supportsHealing_throwsHealingRequiredException() throws IOException
    {
        final BufferedImage img1 = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g1 = img1.createGraphics();
        g1.setColor(Color.WHITE);
        g1.fillRect(0, 0, 200, 200);
        g1.dispose();

        final BufferedImage img2 = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g2 = img2.createGraphics();
        g2.setColor(Color.BLACK);
        g2.fillRect(0, 0, 200, 200);
        g2.dispose();

        final String base64Png1 = encodeToBase64(img1);
        final String base64Png2 = encodeToBase64(img2);

        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState postState = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Png2)),
            "content_hash");

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_WITH_HEALING);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_POST_ACTION_STATE, postState);

        final String hash1 = ScreenshotHasher.computeSsimMatrix(base64Png1);
        final PlaybookStep step = new PlaybookStep("Scroll and verify filter (visual)");
        step.setScreenshotHash(hash1);
        final Action scrollAction = new Action("SCROLL", "", "down");
        step.getActions().add(scrollAction);

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(step, session);
        assertThrows(HealingRequiredException.class, () -> gateStep.executePostActionCheck(context));

        assertNotNull(step.getSsimScore());
        assertTrue(step.getSsimScore() < 0.99);
    }

    @Test
    public void testReplayWithCustomStepThreshold_passesBelowDefaultThreshold() throws IOException
    {
        final BufferedImage img1 = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g1 = img1.createGraphics();
        g1.setColor(Color.WHITE);
        g1.fillRect(0, 0, 200, 200);
        g1.dispose();

        final BufferedImage img2 = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g2 = img2.createGraphics();
        g2.setColor(Color.WHITE);
        g2.fillRect(0, 0, 200, 200);
        g2.setColor(Color.LIGHT_GRAY);
        g2.fillRect(10, 10, 30, 30);
        g2.dispose();

        final String base64Png1 = encodeToBase64(img1);
        final String base64Png2 = encodeToBase64(img2);

        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState state2 = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Png2)),
            "content_hash");
        for (int i = 0; i < 6; i++)
        {
            executor.enqueueState(state2);
        }

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final String hash1 = ScreenshotHasher.computeSsimMatrix(base64Png1);

        // 1. First verify default (visual) throws DivergenceException because SSIM < 0.99
        final PlaybookStep defaultStep = new PlaybookStep("Verify subtle difference (visual)");
        defaultStep.setScreenshotHash(hash1);
        final VisualBaselineGateStep defaultGate = new VisualBaselineGateStep(defaultStep, session);
        assertThrows(DivergenceException.class, () -> defaultGate.execute(context));
        assertNull(defaultStep.getSsimMinScore(), "Default (visual) must keep ssimMinScore null");

        // 2. Step with lowered threshold passes
        for (int i = 0; i < 6; i++)
        {
            executor.enqueueState(state2);
        }
        final PlaybookStep customStep = new PlaybookStep("Verify subtle difference (visual: threshold=0.85)");
        customStep.setScreenshotHash(hash1);
        final VisualBaselineGateStep customGate = new VisualBaselineGateStep(customStep, session);
        assertDoesNotThrow(() -> customGate.execute(context));
        assertEquals(0.85, customStep.getSsimMinScore(), 0.001, "Custom threshold must be retained");
        assertTrue(customStep.getSsimScore() < 0.99, "Score must be < 0.99 to prove override had effect");
        assertTrue(customStep.getSsimScore() >= 0.85, "Score must be >= custom threshold 0.85");
    }

    @Test
    public void testReplayLayoutStep_passesOnMatchingLayout() throws Exception
    {
        final BufferedImage img1 = new BufferedImage(300, 300, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g1 = img1.createGraphics();
        g1.setColor(Color.WHITE);
        g1.fillRect(0, 0, 300, 300);
        g1.setColor(new Color(37, 99, 235)); // Header
        g1.fillRect(0, 0, 300, 60);
        g1.setColor(Color.LIGHT_GRAY);
        g1.fillRect(20, 80, 120, 100);
        g1.fillRect(160, 80, 120, 100);
        g1.dispose();

        // Replay has subtle internal variation (e.g. wireframed text bar slightly different)
        final BufferedImage img2 = new BufferedImage(300, 300, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g2 = img2.createGraphics();
        g2.setColor(Color.WHITE);
        g2.fillRect(0, 0, 300, 300);
        g2.setColor(new Color(37, 99, 235));
        g2.fillRect(0, 0, 300, 60);
        g2.setColor(Color.LIGHT_GRAY);
        g2.fillRect(20, 80, 120, 100);
        g2.fillRect(160, 80, 125, 100);
        g2.dispose();

        final String base64Png1 = encodeToBase64(img1);
        final String base64Png2 = encodeToBase64(img2);

        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState state = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Png2)),
            "content_hash");
        for (int i = 0; i < 6; i++)
        {
            executor.enqueueState(state);
        }

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final String colorMatrix = ScreenshotHasher.computeColorSsimMatrix(base64Png1);
        final PlaybookStep layoutStep = new PlaybookStep("Check category page (layout)");
        layoutStep.setScreenshotHash(colorMatrix);

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(layoutStep, session);
        final boolean matched = gateStep.executeGate(context);

        assertTrue(matched, "Layout step matching baseline must pass visual gate");
        assertEquals(0.92, layoutStep.getSsimMinScore(), 0.001, "Default layout threshold must be 0.92");
        assertNotNull(layoutStep.getSsimScore());
        assertTrue(layoutStep.getSsimScore() >= 0.92, "Score must meet or exceed 0.92 threshold");
        assertTrue(executor.getWireframeAppliedCount() >= 1, "applyColorWireframe must be invoked");
        assertTrue(executor.getWireframeRemovedCount() >= 1, "removeColorWireframe must be invoked");
        assertEquals(executor.getWireframeAppliedCount(), executor.getWireframeRemovedCount(), "Wireframe must be cleaned up");
    }

    @Test
    public void testReplayLayoutStep_failsOnStructuralCollapse() throws IOException
    {
        // 3-column layout baseline
        final BufferedImage imgColumns = new BufferedImage(300, 300, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g1 = imgColumns.createGraphics();
        g1.setColor(Color.WHITE);
        g1.fillRect(0, 0, 300, 300);
        g1.setColor(Color.DARK_GRAY);
        g1.fillRect(10, 10, 80, 280);
        g1.fillRect(110, 10, 80, 280);
        g1.fillRect(210, 10, 80, 280);
        g1.dispose();

        // Collapsed layout
        final BufferedImage imgCollapsed = new BufferedImage(300, 300, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g2 = imgCollapsed.createGraphics();
        g2.setColor(Color.WHITE);
        g2.fillRect(0, 0, 300, 300);
        g2.setColor(Color.DARK_GRAY);
        g2.fillRect(10, 10, 280, 50);
        g2.dispose();

        final String base64Col = encodeToBase64(imgColumns);
        final String base64Collapse = encodeToBase64(imgCollapsed);

        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState state = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Collapse)),
            "content_hash");
        for (int i = 0; i < 6; i++)
        {
            executor.enqueueState(state);
        }

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final String colorMatrix = ScreenshotHasher.computeColorSsimMatrix(base64Col);
        final PlaybookStep layoutStep = new PlaybookStep("Check category grid (layout)");
        layoutStep.setScreenshotHash(colorMatrix);

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(layoutStep, session);
        final DivergenceException ex = assertThrows(DivergenceException.class, () -> gateStep.execute(context));
        assertTrue(ex.getMessage().contains("Layout SSIM score below threshold"), "Message must mention layout SSIM: " + ex.getMessage());
        assertTrue(executor.getWireframeAppliedCount() >= 1);
        assertEquals(executor.getWireframeAppliedCount(), executor.getWireframeRemovedCount(), "Wireframe must be safely removed even on failure");
    }

    @Test
    public void testReplayLayoutStep_failsOnBrandColorShift() throws IOException
    {
        // Blue themed wireframe page
        final BufferedImage imgBlue = new BufferedImage(300, 300, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g1 = imgBlue.createGraphics();
        g1.setColor(Color.WHITE);
        g1.fillRect(0, 0, 300, 300);
        g1.setColor(new Color(37, 99, 235));
        g1.fillRect(0, 0, 300, 60);
        g1.fillRect(20, 100, 100, 40);
        g1.fillRect(140, 100, 100, 40);
        g1.dispose();

        // Red themed wireframe page (identical geometry, brand color regression)
        final BufferedImage imgRed = new BufferedImage(300, 300, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g2 = imgRed.createGraphics();
        g2.setColor(Color.WHITE);
        g2.fillRect(0, 0, 300, 300);
        g2.setColor(new Color(220, 38, 38));
        g2.fillRect(0, 0, 300, 60);
        g2.fillRect(20, 100, 100, 40);
        g2.fillRect(140, 100, 100, 40);
        g2.dispose();

        final String base64Blue = encodeToBase64(imgBlue);
        final String base64Red = encodeToBase64(imgRed);

        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState state = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Red)),
            "content_hash");
        for (int i = 0; i < 6; i++)
        {
            executor.enqueueState(state);
        }

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final String colorMatrix = ScreenshotHasher.computeColorSsimMatrix(base64Blue);
        final PlaybookStep layoutStep = new PlaybookStep("Check category page styling (layout)");
        layoutStep.setScreenshotHash(colorMatrix);

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(layoutStep, session);
        final DivergenceException ex = assertThrows(DivergenceException.class, () -> gateStep.execute(context));
        assertTrue(ex.getMessage().contains("Layout SSIM score below threshold"));
    }

    @Test
    public void testMarkerCoordinateStep_preActionGateAbortsOnTileMismatch() throws IOException
    {
        final BufferedImage img1 = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g1 = img1.createGraphics();
        g1.setColor(Color.WHITE);
        g1.fillRect(0, 0, 200, 200);
        g1.dispose();

        final BufferedImage img2 = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g2 = img2.createGraphics();
        g2.setColor(Color.BLACK);
        g2.fillRect(0, 0, 200, 200);
        g2.dispose();

        final String base64Png1 = encodeToBase64(img1);
        final String base64Png2 = encodeToBase64(img2);

        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState state2 = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Png2)),
            "content_hash");
        for (int i = 0; i < 6; i++)
        {
            executor.enqueueState(state2);
        }

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final String tileHash1 = ScreenshotHasher.computeTileSsimMatrix(base64Png1, 100, 100, 32);
        final PlaybookStep step = new PlaybookStep("Click custom canvas icon (marker)");
        step.setMarker(true);
        step.setScreenshotHash(tileHash1);
        step.setScreenshotHashDim(ScreenshotHasher.TILE_SSIM_MATRIX_DIM);
        step.getActions().add(new Action("CLICK", "coord:100,100", null));

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(step, session);
        final DivergenceException ex = assertThrows(DivergenceException.class, () -> gateStep.executeGate(context));
        assertTrue(ex.getMessage().contains("Aborting coordinate click to prevent blind misclick"));
    }

    @Test
    public void testMarkerCoordinateStep_preActionGateProceedsOnTileMatch() throws IOException
    {
        final BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 200, 200);
        g.dispose();

        final String base64Png = encodeToBase64(img);

        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState state = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Png)),
            "content_hash");
        for (int i = 0; i < 4; i++)
        {
            executor.enqueueState(state);
        }

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);

        final String tileHash = ScreenshotHasher.computeTileSsimMatrix(base64Png, 100, 100, 32);
        final PlaybookStep step = new PlaybookStep("Click custom canvas icon (marker)");
        step.setMarker(true);
        step.setScreenshotHash(tileHash);
        step.setScreenshotHashDim(ScreenshotHasher.TILE_SSIM_MATRIX_DIM);
        step.getActions().add(new Action("CLICK", "coord:100,100", null));

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(step, session);
        final boolean bypassed = assertDoesNotThrow(() -> gateStep.executeGate(context));
        assertFalse(bypassed, "Interactive marker step must still execute its action after pre-click tile check passes");
        assertNotNull(step.getSsimScore());
        assertTrue(step.getSsimScore() >= 0.95);
    }

    @Test
    public void testExecutePostActionCheckRecapturesWhenPostActionStateFullPageMismatches() throws IOException
    {
        final BufferedImage viewportImg = new BufferedImage(1500, 857, BufferedImage.TYPE_INT_RGB);
        final Graphics2D gv = viewportImg.createGraphics();
        gv.setColor(Color.WHITE);
        gv.fillRect(0, 0, 1500, 857);
        gv.setColor(Color.BLUE);
        gv.fillRect(40, 20, 1420, 80);
        gv.dispose();

        final BufferedImage fullPageImg = new BufferedImage(1500, 2125, BufferedImage.TYPE_INT_RGB);
        final Graphics2D gf = fullPageImg.createGraphics();
        gf.setColor(Color.WHITE);
        gf.fillRect(0, 0, 1500, 2125);
        gf.setColor(Color.BLUE);
        gf.fillRect(40, 20, 1420, 80);
        gf.setColor(Color.DARK_GRAY);
        gf.fillRect(40, 1100, 1420, 400);
        gf.dispose();

        final String viewportBase64 = encodeToBase64(viewportImg);
        final String fullPageBase64 = encodeToBase64(fullPageImg);
        final String expectedHash = ScreenshotHasher.computeSsimMatrix(viewportBase64);

        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState fullPagePostState = new MockSutState(
            "<html>full</html>",
            List.of(new SutAttachment("image/png", "full.png", fullPageBase64)),
            "full_hash",
            Boolean.TRUE);
        final MockSutState freshViewportState = new MockSutState(
            "<html>vp</html>",
            List.of(new SutAttachment("image/png", "vp.png", viewportBase64)),
            "vp_hash",
            Boolean.FALSE);
        executor.enqueueState(freshViewportState);

        final SessionData sessionData = new SessionData();
        final AiSession session = AiSession.mock(sessionData, null, new ExecutionEventBus(), executor);
        final ExecutionContext context = session.getExecutionContext();
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        context.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, executor);
        context.getTransientData().put(ExecutionContext.KEY_POST_ACTION_STATE, fullPagePostState);

        final PlaybookStep step = new PlaybookStep("Click and verify header flag (visual)");
        step.setFullPage(false);
        step.setScreenshotHash(expectedHash);
        step.getActions().add(new Action("CLICK", "#flag-btn", null));

        final VisualBaselineGateStep gateStep = new VisualBaselineGateStep(step, session);
        assertDoesNotThrow(() -> gateStep.executePostActionCheck(context));

        assertEquals(List.of(false), executor.getCapturedFullPageFlags());
        assertEquals(List.of(ContextLevel.VISUAL), executor.getCapturedContextLevels());
        assertNotNull(step.getSsimScore());
        assertTrue(step.getSsimScore() >= 0.99);
    }

    @Test
    public void testMarkerCoordinateStepWithStrongDomIdentity_allowsHoverTintAndRejectsSevereDivergence() throws IOException
    {
        final String baselinePng = createSolidPng(250, 250, 250);
        final String hoverTintedPng = createSolidPng(172, 172, 172);
        final String divergedPng = createSolidPng(102, 102, 102);

        final String tileHash = ScreenshotHasher.computeTileSsimMatrix(baselinePng, 100, 100, 32);
        final String hoverTile = ScreenshotHasher.computeTileSsimMatrix(hoverTintedPng, 100, 100, 32);
        final String divergedTile = ScreenshotHasher.computeTileSsimMatrix(divergedPng, 100, 100, 32);
        final double hoverSsim = ScreenshotHasher.calculateSsim(tileHash, hoverTile);
        final double divergedSsim = ScreenshotHasher.calculateSsim(tileHash, divergedTile);
        assertTrue(hoverSsim >= 0.91 && hoverSsim < 0.95,
            "Expected hover-tinted SSIM in [0.91, 0.95), got " + hoverSsim);
        assertTrue(divergedSsim < 0.85, "Expected diverged SSIM < 0.85, got " + divergedSsim);

        WebDriverRunner.setWebDriver(createMockPointDriver(Map.of(
            "selector", ".add-btn",
            "tagName", "div",
            "text", "Add",
            "relX", 15,
            "relY", 15
        )));

        final DomFeatureVector recordedAddBtn = new DomFeatureVector(
            "div",
            "Add",
            Set.of("add-btn"),
            Map.of(),
            "",
            "Add",
            "div",
            2
        );

        final MockTargetExecutor hoverExecutor = createRepeatingExecutor(hoverTintedPng, 4);
        final AiSession hoverSession = AiSession.mock(new SessionData(), null, new ExecutionEventBus(), hoverExecutor);
        final ExecutionContext hoverContext = hoverSession.getExecutionContext();
        hoverContext.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        hoverContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, hoverExecutor);

        final PlaybookStep hoverStep = new PlaybookStep("Click first product Add button (marker)");
        hoverStep.setMarker(true);
        hoverStep.setScreenshotHash(tileHash);
        hoverStep.setScreenshotHashDim(ScreenshotHasher.TILE_SSIM_MATRIX_DIM);
        final Action hoverAction = new Action("CLICK", "coord:100,100", null);
        hoverAction.setDomFeatureVector(recordedAddBtn);
        hoverStep.getActions().add(hoverAction);

        final VisualBaselineGateStep hoverGate = new VisualBaselineGateStep(hoverStep, hoverSession);
        final boolean bypassed = assertDoesNotThrow(() -> hoverGate.executeGate(hoverContext));
        assertFalse(bypassed);
        assertNotNull(hoverStep.getSsimScore());
        assertTrue(hoverStep.getSsimScore() >= 0.90 && hoverStep.getSsimScore() < 0.95);
        assertNull(hoverStep.getSsimMinScore(), "Unconfigured step ssimMinScore must remain null");

        final MockTargetExecutor divergedExecutor = createRepeatingExecutor(divergedPng, 6);
        final AiSession divergedSession = AiSession.mock(new SessionData(), null, new ExecutionEventBus(), divergedExecutor);
        final ExecutionContext divergedContext = divergedSession.getExecutionContext();
        divergedContext.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        divergedContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, divergedExecutor);

        final PlaybookStep divergedStep = new PlaybookStep("Click first product Add button (marker)");
        divergedStep.setMarker(true);
        divergedStep.setScreenshotHash(tileHash);
        divergedStep.setScreenshotHashDim(ScreenshotHasher.TILE_SSIM_MATRIX_DIM);
        final Action divergedAction = new Action("CLICK", "coord:100,100", null);
        divergedAction.setDomFeatureVector(recordedAddBtn);
        divergedStep.getActions().add(divergedAction);

        final VisualBaselineGateStep divergedGate = new VisualBaselineGateStep(divergedStep, divergedSession);
        final DivergenceException ex = assertThrows(DivergenceException.class, () -> divergedGate.executeGate(divergedContext));
        assertTrue(ex.getMessage().contains("< 0.90"), ex.getMessage());
    }

    @Test
    public void testMarkerCoordinateStepWithoutStrongDomIdentity_enforcesStrictThreshold() throws IOException
    {
        final String baselinePng = createSolidPng(250, 250, 250);
        final String hoverTintedPng = createSolidPng(172, 172, 172);
        final String tileHash = ScreenshotHasher.computeTileSsimMatrix(baselinePng, 100, 100, 32);

        // Case A: Textless icon button must stay at strict 0.95
        WebDriverRunner.setWebDriver(createMockPointDriver(Map.of(
            "selector", "button.icon-btn",
            "tagName", "button",
            "text", "",
            "attributes", Map.of("aria-label", "Edit", "data-graphic-sig", "svg:0 0 24 24|p:M3 17"),
            "accessibleName", "Edit",
            "parentTag", "div",
            "siblingIndex", 0,
            "relX", 15,
            "relY", 15
        )));
        final DomFeatureVector recordedIcon = new DomFeatureVector(
            "button",
            "",
            Set.of("icon-btn"),
            Map.of("aria-label", "Edit", "data-graphic-sig", "svg:0 0 24 24|p:M3 17"),
            "button",
            "Edit",
            "div",
            0
        );
        final MockTargetExecutor iconExecutor = createRepeatingExecutor(hoverTintedPng, 6);
        final AiSession iconSession = AiSession.mock(new SessionData(), null, new ExecutionEventBus(), iconExecutor);
        final ExecutionContext iconContext = iconSession.getExecutionContext();
        iconContext.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        iconContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, iconExecutor);

        final PlaybookStep iconStep = new PlaybookStep("Click icon button (marker)");
        iconStep.setMarker(true);
        iconStep.setScreenshotHash(tileHash);
        iconStep.setScreenshotHashDim(ScreenshotHasher.TILE_SSIM_MATRIX_DIM);
        final Action iconAction = new Action("CLICK", "coord:100,100", null);
        iconAction.setDomFeatureVector(recordedIcon);
        iconStep.getActions().add(iconAction);

        final VisualBaselineGateStep iconGate = new VisualBaselineGateStep(iconStep, iconSession);
        final DivergenceException iconEx = assertThrows(DivergenceException.class, () -> iconGate.executeGate(iconContext));
        assertTrue(iconEx.getMessage().contains("< 0.95"), iconEx.getMessage());

        // Case B: Canvas element even with fallback text must stay at strict 0.95
        WebDriverRunner.setWebDriver(createMockPointDriver(Map.of(
            "selector", "#chart-canvas",
            "tagName", "canvas",
            "text", "Canvas Fallback",
            "attributes", Map.of("id", "chart-canvas"),
            "relX", 20,
            "relY", 20
        )));
        final DomFeatureVector recordedCanvas = new DomFeatureVector(
            "canvas",
            "Canvas Fallback",
            Set.of(),
            Map.of("id", "chart-canvas"),
            "img",
            "Canvas Fallback",
            "div",
            0
        );
        final MockTargetExecutor canvasExecutor = createRepeatingExecutor(hoverTintedPng, 6);
        final AiSession canvasSession = AiSession.mock(new SessionData(), null, new ExecutionEventBus(), canvasExecutor);
        final ExecutionContext canvasContext = canvasSession.getExecutionContext();
        canvasContext.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        canvasContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, canvasExecutor);

        final PlaybookStep canvasStep = new PlaybookStep("Click canvas chart (marker)");
        canvasStep.setMarker(true);
        canvasStep.setScreenshotHash(tileHash);
        canvasStep.setScreenshotHashDim(ScreenshotHasher.TILE_SSIM_MATRIX_DIM);
        final Action canvasAction = new Action("CLICK", "coord:100,100", null);
        canvasAction.setDomFeatureVector(recordedCanvas);
        canvasStep.getActions().add(canvasAction);

        final VisualBaselineGateStep canvasGate = new VisualBaselineGateStep(canvasStep, canvasSession);
        final DivergenceException canvasEx = assertThrows(DivergenceException.class, () -> canvasGate.executeGate(canvasContext));
        assertTrue(canvasEx.getMessage().contains("< 0.95"), canvasEx.getMessage());

        // Case C: Missing DomFeatureVector without WebDriver must fall back to strict 0.95
        WebDriverRunner.closeWebDriver();
        final MockTargetExecutor noVecExecutor = createRepeatingExecutor(hoverTintedPng, 6);
        final AiSession noVecSession = AiSession.mock(new SessionData(), null, new ExecutionEventBus(), noVecExecutor);
        final ExecutionContext noVecContext = noVecSession.getExecutionContext();
        noVecContext.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        noVecContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, noVecExecutor);

        final PlaybookStep noVecStep = new PlaybookStep("Click coordinate without vector (marker)");
        noVecStep.setMarker(true);
        noVecStep.setScreenshotHash(tileHash);
        noVecStep.setScreenshotHashDim(ScreenshotHasher.TILE_SSIM_MATRIX_DIM);
        noVecStep.getActions().add(new Action("CLICK", "coord:100,100", null));

        final VisualBaselineGateStep noVecGate = new VisualBaselineGateStep(noVecStep, noVecSession);
        final DivergenceException noVecEx = assertThrows(DivergenceException.class, () -> noVecGate.executeGate(noVecContext));
        assertTrue(noVecEx.getMessage().contains("< 0.95"), noVecEx.getMessage());
    }

    @Test
    public void testCoordinateSsimPropertyOverrideHonoredInPreAndPostActionChecks() throws IOException
    {
        final String baselinePng = createSolidPng(250, 250, 250);
        final String hoverTintedPng = createSolidPng(172, 172, 172);
        final String tileHash = ScreenshotHasher.computeTileSsimMatrix(baselinePng, 100, 100, 32);

        WebDriverRunner.setWebDriver(createMockPointDriver(Map.of(
            "selector", ".add-btn",
            "tagName", "div",
            "text", "Add",
            "relX", 15,
            "relY", 15
        )));
        final DomFeatureVector recordedAddBtn = new DomFeatureVector(
            "div",
            "Add",
            Set.of("add-btn"),
            Map.of(),
            "",
            "Add",
            "div",
            2
        );

        System.setProperty(AiConfiguration.PROP_COORDINATE_SSIM_MIN_SCORE, "0.97");
        AiConfiguration.resetInstance();
        final MockTargetExecutor preExecutor = createRepeatingExecutor(hoverTintedPng, 6);
        final AiSession preSession = AiSession.mock(new SessionData(), null, new ExecutionEventBus(), preExecutor);
        final ExecutionContext preContext = preSession.getExecutionContext();
        preContext.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        preContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, preExecutor);

        final PlaybookStep preStep = new PlaybookStep("Click Add button with strict override (marker)");
        preStep.setMarker(true);
        preStep.setScreenshotHash(tileHash);
        preStep.setScreenshotHashDim(ScreenshotHasher.TILE_SSIM_MATRIX_DIM);
        final Action preAction = new Action("CLICK", "coord:100,100", null);
        preAction.setDomFeatureVector(recordedAddBtn);
        preStep.getActions().add(preAction);

        final VisualBaselineGateStep preGate = new VisualBaselineGateStep(preStep, preSession);
        final DivergenceException preEx = assertThrows(DivergenceException.class, () -> preGate.executeGate(preContext));
        assertTrue(preEx.getMessage().contains("< 0.97"), preEx.getMessage());

        // Post-action check defaults to strict 0.95 for coordinate targets, then honors lower override 0.90
        System.clearProperty(AiConfiguration.PROP_COORDINATE_SSIM_MIN_SCORE);
        AiConfiguration.resetInstance();

        final MockSutState postState = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", hoverTintedPng)),
            "post_hash");

        final MockTargetExecutor postExecutor = new MockTargetExecutor();
        final AiSession postSession = AiSession.mock(new SessionData(), null, new ExecutionEventBus(), postExecutor);
        final ExecutionContext postContext = postSession.getExecutionContext();
        postContext.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, ExecutionMode.REPLAY_STRICT);
        postContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, postExecutor);
        postContext.getTransientData().put(ExecutionContext.KEY_POST_ACTION_STATE, postState);

        final PlaybookStep postStepStrict = new PlaybookStep("Click coordinate and verify visually (visual)");
        postStepStrict.setScreenshotHash(tileHash);
        postStepStrict.setScreenshotHashDim(ScreenshotHasher.TILE_SSIM_MATRIX_DIM);
        postStepStrict.getActions().add(new Action("CLICK", "coord:100,100", null));

        final VisualBaselineGateStep postGateStrict = new VisualBaselineGateStep(postStepStrict, postSession);
        final DivergenceException postEx = assertThrows(
            DivergenceException.class,
            () -> postGateStrict.executePostActionCheck(postContext));
        assertTrue(postEx.getMessage().contains("< 0.95"), postEx.getMessage());

        System.setProperty(AiConfiguration.PROP_COORDINATE_SSIM_MIN_SCORE, "0.90");
        AiConfiguration.resetInstance();

        final PlaybookStep postStepRelaxed = new PlaybookStep("Click coordinate and verify visually (visual)");
        postStepRelaxed.setScreenshotHash(tileHash);
        postStepRelaxed.setScreenshotHashDim(ScreenshotHasher.TILE_SSIM_MATRIX_DIM);
        postStepRelaxed.getActions().add(new Action("CLICK", "coord:100,100", null));

        final VisualBaselineGateStep postGateRelaxed = new VisualBaselineGateStep(postStepRelaxed, postSession);
        assertDoesNotThrow(() -> postGateRelaxed.executePostActionCheck(postContext));
    }

    private static MockTargetExecutor createRepeatingExecutor(final String base64Png, final int count)
    {
        final MockTargetExecutor executor = new MockTargetExecutor();
        final MockSutState state = new MockSutState(
            "<html></html>",
            List.of(new SutAttachment("image/png", "screenshot.png", base64Png)),
            "content_hash");
        for (int i = 0; i < count; i++)
        {
            executor.enqueueState(state);
        }
        return executor;
    }

    private static WebDriver createMockPointDriver(final Map<String, Object> scriptResult)
    {
        return (WebDriver) Proxy.newProxyInstance(
            VisualBaselineGateStepTest.class.getClassLoader(),
            new Class<?>[] { WebDriver.class, JavascriptExecutor.class },
            (proxy, method, args) -> {
                if ("equals".equals(method.getName()))
                {
                    return args != null && args.length == 1 && proxy == args[0];
                }
                if ("hashCode".equals(method.getName()))
                {
                    return System.identityHashCode(proxy);
                }
                if ("toString".equals(method.getName()))
                {
                    return "MockPointWebDriver";
                }
                if ("executeScript".equals(method.getName()))
                {
                    return scriptResult;
                }
                return null;
            }
        );
    }

    private static String createSolidPng(final int red, final int green, final int blue) throws IOException
    {
        final BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = img.createGraphics();
        g.setColor(new Color(red, green, blue));
        g.fillRect(0, 0, 200, 200);
        g.dispose();
        return encodeToBase64(img);
    }

    private static String encodeToBase64(final BufferedImage image) throws IOException
    {
        try (final ByteArrayOutputStream baos = new ByteArrayOutputStream())
        {
            ImageIO.write(image, "png", baos);
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        }
    }
}
