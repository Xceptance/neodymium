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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.codeborne.selenide.WebDriverRunner;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.model.DomFeatureVector;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.tool.AiTool;
import org.neodymium.ai.tool.SimpleToolContext;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolContext;
import org.neodymium.ai.tool.ToolDefinition;
import org.neodymium.ai.tool.ToolRegistry;
import org.neodymium.ai.tool.ToolResult;
import org.neodymium.ai.tool.browser.ReanchoringBridge;
import org.neodymium.ai.util.ScreenshotHasher;
import org.neodymium.util.Neodymium;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.WebDriver;

/**
 * Unit tests validating {@link PlaybookToolReplayer} coordinate click guards,
 * {@link DomFeatureVector} identity validation, and coordinate-to-selector self-healing.
 *
 * @author AI-generated: Gemini 3.8 Flash
 * @author Xceptance GmbH 2026
 */
public class CoordinateReplayGuardTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ToolRegistry registry;
    private SimpleToolContext context;
    private List<ToolCall> executedCalls;

    @BeforeEach
    public void setUp()
    {
        this.registry = new ToolRegistry();
        this.context = new SimpleToolContext(this.registry);
        this.executedCalls = new ArrayList<>();

        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        this.registry.register(new AiTool()
        {
            private final ToolDefinition def = new ToolDefinition("browser_click", "Clicks target", schema);

            @Override
            public ToolDefinition getDefinition()
            {
                return this.def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext ctx)
            {
                CoordinateReplayGuardTest.this.executedCalls.add(call);
                return ToolResult.success(call.callId(), "Clicked " + call.arguments().path("target").asText());
            }
        });
    }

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
    public void testCoordinateClickHealingWithDomFeatureVectorToSelector() throws Exception
    {
        final PlaybookStep step = new PlaybookStep("Click submit order button via visual coordinate");

        final DomFeatureVector recordedVector = new DomFeatureVector(
            "button",
            "Submit Order",
            Set.of("btn", "btn-primary"),
            Map.of("type", "submit", "name", "order"),
            "button",
            "Submit Order",
            "form",
            0,
            150,
            250,
            120,
            40
        );

        final ObjectNode clickArgs = MAPPER.createObjectNode();
        clickArgs.put("target", "coord: 210,270");
        clickArgs.put("x", 210);
        clickArgs.put("y", 270);
        clickArgs.set("domFeatureVector", MAPPER.valueToTree(recordedVector));

        step.addToolCall(new ToolCall("call-coord-1", "browser_click", clickArgs));

        final DomFeatureVector liveCandidate = new DomFeatureVector(
            "button",
            "Submit Order",
            Set.of("redesigned-btn"),
            Map.of("id", "submit-order", "type", "submit"),
            "button",
            "Submit Order",
            "form",
            0,
            300,
            450,
            140,
            44
        );

        this.context.setVariable("liveCandidates", List.of(liveCandidate));

        final ToolResult result = PlaybookToolReplayer.replayStep(step, this.registry, this.context);

        assertEquals(ToolResult.Status.SUCCESS, result.status());
        assertEquals(PlaybookStepStatus.HEALED, step.getStatus());
        assertEquals(1, this.executedCalls.size());

        final ToolCall executed = this.executedCalls.get(0);
        assertEquals("#submit-order", executed.arguments().path("target").asText());
        assertEquals("#submit-order", executed.arguments().path("selector").asText());
        assertFalse(executed.arguments().hasNonNull("x"), "Coordinates must be removed when healed to a selector");
        assertFalse(executed.arguments().hasNonNull("y"), "Coordinates must be removed when healed to a selector");
    }

    @Test
    public void testCoordinateClickHealingRelocatesCoordinatesWhenNoSelectorDerivable() throws Exception
    {
        final PlaybookStep step = new PlaybookStep("Click canvas tool icon via visual coordinate");

        final DomFeatureVector recordedVector = new DomFeatureVector(
            "div",
            "",
            Set.of("w-1/2", "hover:opacity-80"),
            Map.of("data-canvas-item", "brush-1"),
            "",
            "",
            "div",
            0,
            100,
            200,
            40,
            40
        );

        final ObjectNode clickArgs = MAPPER.createObjectNode();
        clickArgs.put("target", "coord: 120,220");
        clickArgs.put("x", 120);
        clickArgs.put("y", 220);
        clickArgs.set("domFeatureVector", MAPPER.valueToTree(recordedVector));

        step.addToolCall(new ToolCall("call-coord-2", "browser_click", clickArgs));

        final DomFeatureVector liveCandidate = new DomFeatureVector(
            "div",
            "",
            Set.of("w-1/2", "hover:opacity-80"),
            Map.of("data-canvas-item", "brush-1"),
            "",
            "",
            "div",
            0,
            400,
            500,
            60,
            40
        );

        this.context.setVariable("liveCandidates", List.of(liveCandidate));

        final ToolResult result = PlaybookToolReplayer.replayStep(step, this.registry, this.context);

        assertEquals(ToolResult.Status.SUCCESS, result.status());
        assertEquals(PlaybookStepStatus.HEALED, step.getStatus());
        assertEquals(1, this.executedCalls.size());

        final ToolCall executed = this.executedCalls.get(0);
        assertEquals("coord: 430,520", executed.arguments().path("target").asText());
        assertEquals(430, executed.arguments().path("x").asInt());
        assertEquals(520, executed.arguments().path("y").asInt());
    }

    @Test
    public void testMatchesRecordedIdentityLogic()
    {
        final DomFeatureVector recorded = new DomFeatureVector(
            "button",
            "Checkout Now",
            Set.of("btn"),
            Map.of("id", "co"),
            "button",
            "Checkout Now",
            "div",
            0
        );

        final ReanchoringBridge.ReanchoredElement matching = new ReanchoringBridge.ReanchoredElement(
            "#co",
            "button",
            "Checkout Now",
            10,
            10,
            Map.of()
        );
        assertTrue(PlaybookToolReplayer.matchesRecordedIdentity(matching, recorded));

        final ReanchoringBridge.ReanchoredElement partialTextMatch = new ReanchoringBridge.ReanchoredElement(
            "#co",
            "button",
            "Checkout",
            10,
            10,
            Map.of()
        );
        assertTrue(PlaybookToolReplayer.matchesRecordedIdentity(partialTextMatch, recorded));

        final ReanchoringBridge.ReanchoredElement tagMismatch = new ReanchoringBridge.ReanchoredElement(
            "div.container",
            "div",
            "Checkout Now",
            10,
            10,
            Map.of()
        );
        assertFalse(PlaybookToolReplayer.matchesRecordedIdentity(tagMismatch, recorded));

        final ReanchoringBridge.ReanchoredElement textMismatch = new ReanchoringBridge.ReanchoredElement(
            "#cancel",
            "button",
            "Cancel Order",
            10,
            10,
            Map.of()
        );
        assertFalse(PlaybookToolReplayer.matchesRecordedIdentity(textMismatch, recorded));

        assertFalse(PlaybookToolReplayer.matchesRecordedIdentity(null, recorded));
    }

    @Test
    public void testReanchoringBridgePopulatesTagClassesAttributes()
    {
        final Map<String, Object> scriptResult = new LinkedHashMap<>();
        scriptResult.put("selector", "#submit");
        scriptResult.put("tagName", "button");
        scriptResult.put("text", "Submit");
        scriptResult.put("classes", List.of("btn", "btn-primary"));
        scriptResult.put("attributes", Map.of("id", "submit", "type", "submit"));
        scriptResult.put("relX", 15);
        scriptResult.put("relY", 10);
        scriptResult.put("x", 100);
        scriptResult.put("y", 200);
        scriptResult.put("width", 80);
        scriptResult.put("height", 35);

        final WebDriver mockDriver = (WebDriver) Proxy.newProxyInstance(
            CoordinateReplayGuardTest.class.getClassLoader(),
            new Class<?>[] { WebDriver.class, JavascriptExecutor.class },
            (proxy, method, args) -> {
                if ("executeScript".equals(method.getName()))
                {
                    return scriptResult;
                }
                return null;
            }
        );

        final ReanchoringBridge.ReanchoredElement reanchored = ReanchoringBridge.resolveElementAtPoint(mockDriver, 115, 210);

        assertNotNull(reanchored);
        assertEquals("button", reanchored.tagName());
        assertEquals("Submit", reanchored.text());

        final Map<String, Object> vectorMap = reanchored.domFeatureVector();
        assertEquals("button", vectorMap.get("tag"));
        assertEquals("button", vectorMap.get("tagName"));
        assertNotNull(vectorMap.get("classes"));
        assertNotNull(vectorMap.get("attributes"));

        final DomFeatureVector deserialized = MAPPER.convertValue(vectorMap, DomFeatureVector.class);
        assertNotNull(deserialized);
        assertEquals("button", deserialized.getTag());
        assertEquals("Submit", deserialized.getText());
        assertTrue(deserialized.getClasses().contains("btn"));
        assertEquals("submit", deserialized.getAttributes().get("id"));
    }

    @Test
    public void testExtractCoordinateAndVectorHelpers()
    {
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("target", "coord: 240,360");
        args.put("x", 240);
        args.put("y", 360);

        assertEquals(240, PlaybookToolReplayer.extractCoordinate(args, "x", "coord: 240,360", 0));
        assertEquals(360, PlaybookToolReplayer.extractCoordinate(args, "y", "coord: 240,360", 1));

        final ObjectNode argsWithoutXY = MAPPER.createObjectNode();
        argsWithoutXY.put("target", "coord: 125,450");
        assertEquals(125, PlaybookToolReplayer.extractCoordinate(argsWithoutXY, "x", "coord: 125,450", 0));
        assertEquals(450, PlaybookToolReplayer.extractCoordinate(argsWithoutXY, "y", "coord: 125,450", 1));

        final DomFeatureVector vector = new DomFeatureVector("a", "Link", Set.of(), Map.of(), "link", "Link", "div", 0);
        final PlaybookStep step = new PlaybookStep("Step");
        final Action action = new Action("CLICK", "a.link", List.of(), "Link", "");
        action.setDomFeatureVector(vector);
        step.setActions(List.of(action));

        final DomFeatureVector extracted = PlaybookToolReplayer.extractRecordedVector(args, step, 0);
        assertNotNull(extracted);
        assertEquals("a", extracted.getTag());
        assertEquals("Link", extracted.getText());
    }

    @Test
    public void testMatchesRecordedIdentityForTextlessElements()
    {
        final DomFeatureVector recordedIcon = new DomFeatureVector(
            "button",
            "",
            Set.of("icon-btn"),
            Map.of("type", "button", "data-graphic-sig", "svg:0 0 24 24|p:M3 17"),
            "button",
            "Edit Item",
            "div",
            1
        );

        final ReanchoringBridge.ReanchoredElement matchingIcon = new ReanchoringBridge.ReanchoredElement(
            "button",
            "button",
            "",
            10,
            10,
            Map.of(
                "tag", "button",
                "attributes", Map.of("type", "button", "data-graphic-sig", "svg:0 0 24 24|p:M3 17"),
                "accessibleName", "Edit Item",
                "parentTag", "div",
                "siblingIndex", 1
            )
        );
        assertTrue(PlaybookToolReplayer.matchesRecordedIdentity(matchingIcon, recordedIcon));

        final ReanchoringBridge.ReanchoredElement differentSvgIcon = new ReanchoringBridge.ReanchoredElement(
            "button",
            "button",
            "",
            10,
            10,
            Map.of(
                "tag", "button",
                "attributes", Map.of("type", "button", "data-graphic-sig", "svg:0 0 24 24|p:M6 19"),
                "accessibleName", "Edit Item",
                "parentTag", "div",
                "siblingIndex", 1
            )
        );
        assertFalse(PlaybookToolReplayer.matchesRecordedIdentity(differentSvgIcon, recordedIcon),
                "Mismatched SVG graphic signature must fail identity check");

        final ReanchoringBridge.ReanchoredElement nowHasText = new ReanchoringBridge.ReanchoredElement(
            "button",
            "button",
            "Delete",
            10,
            10,
            Map.of()
        );
        assertFalse(PlaybookToolReplayer.matchesRecordedIdentity(nowHasText, recordedIcon),
                "Live element with text must not match recorded textless element");
    }

    @Test
    public void testCoordinateClickHealingPreservesContainerAnchor() throws Exception
    {
        final PlaybookStep step = new PlaybookStep("Click canvas tool inside Starter Plan card");

        final DomFeatureVector recordedVector = new DomFeatureVector(
            "div",
            "",
            Set.of("w-1/2"),
            Map.of("data-canvas-item", "brush-1"),
            "",
            "",
            "article",
            0,
            120,
            220,
            40,
            40
        );

        final ObjectNode clickArgs = MAPPER.createObjectNode();
        clickArgs.put("target", "coord:article:has-text(\"Starter Plan\")@40,40");
        clickArgs.put("selector", "article:has-text(\"Starter Plan\")");
        clickArgs.put("x", 40);
        clickArgs.put("y", 40);
        clickArgs.set("domFeatureVector", MAPPER.valueToTree(recordedVector));

        step.addToolCall(new ToolCall("call-coord-anchor", "browser_click", clickArgs));

        final DomFeatureVector liveCandidate = new DomFeatureVector(
            "div",
            "",
            Set.of("w-1/2"),
            Map.of("data-canvas-item", "brush-1"),
            "",
            "",
            "article",
            0,
            350,
            460,
            40,
            40
        );

        this.context.setVariable("liveCandidates", List.of(liveCandidate));
        this.context.setVariable("anchorBounds", new int[] { 300, 400 });

        final ToolResult result = PlaybookToolReplayer.replayStep(step, this.registry, this.context);

        assertEquals(ToolResult.Status.SUCCESS, result.status());
        assertEquals(PlaybookStepStatus.HEALED, step.getStatus());
        assertEquals(1, this.executedCalls.size());

        final ToolCall executed = this.executedCalls.get(0);
        assertEquals("coord:article:has-text(\"Starter Plan\")@70,80", executed.arguments().path("target").asText());
        assertEquals("article:has-text(\"Starter Plan\")", executed.arguments().path("selector").asText());
        assertEquals(70, executed.arguments().path("x").asInt());
        assertEquals(80, executed.arguments().path("y").asInt());
    }

    @Test
    public void testResolveMarkedElementExtractsFullDomFeatureVector()
    {
        final Map<String, Object> scriptResult = new LinkedHashMap<>();
        scriptResult.put("selector", "button[aria-label=\"Add to Wishlist\"]");
        scriptResult.put("tagName", "button");
        scriptResult.put("text", "");
        scriptResult.put("classes", List.of("wishlist-btn"));
        scriptResult.put("attributes", Map.of("aria-label", "Add to Wishlist", "data-graphic-sig", "svg:0 0 24 24|p:M12 21.35"));
        scriptResult.put("role", "button");
        scriptResult.put("accessibleName", "Add to Wishlist");
        scriptResult.put("parentTag", "article");
        scriptResult.put("siblingIndex", 2);
        scriptResult.put("relX", 16);
        scriptResult.put("relY", 16);
        scriptResult.put("x", 200);
        scriptResult.put("y", 300);
        scriptResult.put("width", 32);
        scriptResult.put("height", 32);

        final WebDriver mockDriver = (WebDriver) Proxy.newProxyInstance(
            CoordinateReplayGuardTest.class.getClassLoader(),
            new Class<?>[] { WebDriver.class, JavascriptExecutor.class },
            (proxy, method, args) -> {
                if ("executeScript".equals(method.getName()))
                {
                    return scriptResult;
                }
                return null;
            }
        );

        final ReanchoringBridge.ReanchoredElement reanchored = ReanchoringBridge.resolveMarkedElement(mockDriver, "marker:5");
        assertNotNull(reanchored);
        assertEquals("button[aria-label=\"Add to Wishlist\"]", reanchored.selector());

        final DomFeatureVector deserialized = MAPPER.convertValue(reanchored.domFeatureVector(), DomFeatureVector.class);
        assertNotNull(deserialized);
        assertEquals("button", deserialized.getRole());
        assertEquals("Add to Wishlist", deserialized.getAccessibleName());
        assertEquals("article", deserialized.getParentTag());
        assertEquals(2, deserialized.getSiblingIndex());
        assertEquals("svg:0 0 24 24|p:M12 21.35", deserialized.getAttributes().get("data-graphic-sig"));
    }

    @Test
    public void testHasVerifiedStrongDomIdentityClassification()
    {
        final DomFeatureVector recordedCartLink = new DomFeatureVector(
            "a",
            "CART 1",
            Set.of("rounded-lg"),
            Map.of("id", "cart-btn-anchor", "data-graphic-sig", "svg:0 0 24 24|p:M3 8"),
            "link",
            "Shopping Cart with 1 items",
            "div",
            0
        );
        final ReanchoringBridge.ReanchoredElement matchingCartLink = new ReanchoringBridge.ReanchoredElement(
            "#cart-btn-anchor",
            "a",
            "CART 1",
            20,
            15,
            Map.of("tag", "a", "text", "CART 1")
        );
        assertTrue(PlaybookToolReplayer.hasVerifiedStrongDomIdentity(matchingCartLink, recordedCartLink),
            "Texted link with matching live DOM identity should qualify as strong DOM identity even with decorative child SVG");

        final ReanchoringBridge.ReanchoredElement driftedLink = new ReanchoringBridge.ReanchoredElement(
            "#home-link",
            "a",
            "HOME",
            20,
            15,
            Map.of("tag", "a", "text", "HOME")
        );
        assertFalse(PlaybookToolReplayer.hasVerifiedStrongDomIdentity(driftedLink, recordedCartLink));

        final DomFeatureVector recordedTextlessIcon = new DomFeatureVector(
            "button",
            "",
            Set.of("icon-btn"),
            Map.of("aria-label", "Edit", "data-graphic-sig", "svg:0 0 24 24|p:M3 17"),
            "button",
            "Edit",
            "div",
            0
        );
        final ReanchoringBridge.ReanchoredElement matchingTextlessIcon = new ReanchoringBridge.ReanchoredElement(
            "button.icon-btn",
            "button",
            "",
            12,
            12,
            Map.of(
                "tag", "button",
                "attributes", Map.of("aria-label", "Edit", "data-graphic-sig", "svg:0 0 24 24|p:M3 17"),
                "accessibleName", "Edit",
                "parentTag", "div",
                "siblingIndex", 0
            )
        );
        assertFalse(PlaybookToolReplayer.hasVerifiedStrongDomIdentity(matchingTextlessIcon, recordedTextlessIcon),
            "Textless icon buttons must not relax the coordinate SSIM threshold");

        final DomFeatureVector recordedCanvas = new DomFeatureVector(
            "canvas",
            "Fallback canvas text",
            Set.of("drawing-surface"),
            Map.of("id", "paint-canvas"),
            "img",
            "Fallback canvas text",
            "div",
            0
        );
        final ReanchoringBridge.ReanchoredElement matchingCanvas = new ReanchoringBridge.ReanchoredElement(
            "#paint-canvas",
            "canvas",
            "Fallback canvas text",
            100,
            100,
            Map.of("tag", "canvas", "text", "Fallback canvas text")
        );
        assertFalse(PlaybookToolReplayer.hasVerifiedStrongDomIdentity(matchingCanvas, recordedCanvas),
            "Canvas targets must always stay on the strict coordinate SSIM threshold");

        final DomFeatureVector recordedSvg = new DomFeatureVector(
            "svg",
            "Logo",
            Set.of(),
            Map.of(),
            "img",
            "Logo",
            "div",
            0
        );
        final ReanchoringBridge.ReanchoredElement matchingSvg = new ReanchoringBridge.ReanchoredElement(
            "svg",
            "svg",
            "Logo",
            10,
            10,
            Map.of("tag", "svg", "text", "Logo")
        );
        assertFalse(PlaybookToolReplayer.hasVerifiedStrongDomIdentity(matchingSvg, recordedSvg),
            "SVG targets must always stay on the strict coordinate SSIM threshold");

        assertFalse(PlaybookToolReplayer.hasVerifiedStrongDomIdentity(null, recordedCartLink));
        assertFalse(PlaybookToolReplayer.hasVerifiedStrongDomIdentity(matchingCartLink, null));
    }

    @Test
    public void testReplayStrictSeparatesDomIdentityDriftFromVisualTileMismatch() throws Exception
    {
        final String baselinePng = createSolidPngBase64(250, 250, 250);
        final String divergedPng = createSolidPngBase64(102, 102, 102);
        final String baselineTile = ScreenshotHasher.computeTileSsimMatrix(baselinePng, 120, 30, 32);
        final String divergedTile = ScreenshotHasher.computeTileSsimMatrix(divergedPng, 120, 30, 32);
        final double divergedSsim = ScreenshotHasher.calculateSsim(baselineTile, divergedTile);
        assertTrue(divergedSsim < 0.85, "Expected diverged synthetic tile SSIM < 0.85, got " + divergedSsim);

        final DomFeatureVector recordedVector = new DomFeatureVector(
            "a",
            "CART 1",
            Set.of("hover:bg-sand-50"),
            Map.of("id", "cart-btn-anchor", "data-graphic-sig", "svg:0 0 24 24|p:M3 8"),
            "link",
            "Shopping Cart with 1 items",
            "div",
            0,
            100,
            10,
            80,
            36,
            "",
            baselineTile
        );

        final PlaybookStep driftStep = createCoordinateClickStep("Click cart link", 120, 30, recordedVector);
        final Map<String, Object> driftedDomResult = Map.of(
            "selector", "#home-link",
            "tagName", "a",
            "text", "HOME",
            "relX", 20,
            "relY", 20
        );
        WebDriverRunner.setWebDriver(createMockPointDriver(driftedDomResult, baselinePng));

        this.context.setVariable("neodymium.executionMode", ExecutionMode.REPLAY_STRICT);
        final AssertionError driftError = assertThrows(
            AssertionError.class,
            () -> PlaybookToolReplayer.replayStep(driftStep, this.registry, this.context)
        );
        assertTrue(driftError.getMessage().contains("Coordinate click target drifted in REPLAY_STRICT at (120, 30)"),
            "Unexpected drift error: " + driftError.getMessage());
        assertTrue(driftError.getMessage().contains("expected a ['CART 1'], but found a ['HOME'] on the live page"),
            "Unexpected drift error: " + driftError.getMessage());
        assertFalse(driftError.getMessage().contains("SSIM"),
            "DOM drift message must not claim SSIM failure: " + driftError.getMessage());

        final PlaybookStep tileMismatchStep = createCoordinateClickStep("Click cart link", 120, 30, recordedVector);
        final Map<String, Object> matchedDomResult = Map.of(
            "selector", "#cart-btn-anchor",
            "tagName", "a",
            "text", "CART 1",
            "relX", 20,
            "relY", 20
        );
        WebDriverRunner.setWebDriver(createMockPointDriver(matchedDomResult, divergedPng));

        final AssertionError tileError = assertThrows(
            AssertionError.class,
            () -> PlaybookToolReplayer.replayStep(tileMismatchStep, this.registry, this.context)
        );
        final String expectedScore = String.format(Locale.ROOT, "%.4f", divergedSsim);
        assertTrue(tileError.getMessage().contains("Coordinate visual tile SSIM mismatch in REPLAY_STRICT at (120, 30)"),
            "Unexpected tile mismatch error: " + tileError.getMessage());
        assertTrue(tileError.getMessage().contains("a ['CART 1']"),
            "Tile mismatch error should identify matched live element: " + tileError.getMessage());
        assertTrue(tileError.getMessage().contains("score: " + expectedScore + " < 0.90"),
            "Tile mismatch error should report actual score and calibrated 0.90 threshold: " + tileError.getMessage());
        assertTrue(tileError.getMessage().contains("strongDomIdentity=true"),
            "Tile mismatch error should record strongDomIdentity state: " + tileError.getMessage());
        assertFalse(tileError.getMessage().contains("Coordinate click target drifted"),
            "Visual tile mismatch must not throw DOM drift message: " + tileError.getMessage());
        assertFalse(tileError.getMessage().contains("expected a ['CART 1'], but found a ['CART 1']"),
            "Visual tile mismatch must never report contradictory expected/found identity: " + tileError.getMessage());
        assertEquals(0, this.executedCalls.size(), "Strict guard failure must abort before executing click tool");
    }

    @Test
    public void testVerifiedStrongDomIdentityAllowsHoverTintedTileAndAvoidsProactiveHealing() throws Exception
    {
        final String baselinePng = createSolidPngBase64(250, 250, 250);
        final String hoverTintedPng = createSolidPngBase64(172, 172, 172);
        final String baselineTile = ScreenshotHasher.computeTileSsimMatrix(baselinePng, 128, 30, 32);
        final String hoverTile = ScreenshotHasher.computeTileSsimMatrix(hoverTintedPng, 128, 30, 32);
        final double hoverSsim = ScreenshotHasher.calculateSsim(baselineTile, hoverTile);
        assertTrue(hoverSsim >= 0.91 && hoverSsim < 0.95,
            "Expected hover-tinted synthetic tile SSIM in [0.91, 0.95), got " + hoverSsim);

        final DomFeatureVector recordedVector = new DomFeatureVector(
            "a",
            "CART 1",
            Set.of("hover:bg-sand-50", "hover:text-terracotta-500"),
            Map.of("id", "cart-btn-anchor", "data-graphic-sig", "svg:0 0 24 24|p:M3 8"),
            "link",
            "Shopping Cart with 1 items",
            "div",
            0,
            100,
            10,
            80,
            36,
            "",
            baselineTile
        );
        final Map<String, Object> matchedDomResult = Map.of(
            "selector", "#cart-btn-anchor",
            "tagName", "a",
            "text", "CART 1",
            "relX", 28,
            "relY", 20
        );
        WebDriverRunner.setWebDriver(createMockPointDriver(matchedDomResult, hoverTintedPng));

        final PlaybookStep strictStep = createCoordinateClickStep("Click mini cart link", 128, 30, recordedVector);
        this.context.setVariable("neodymium.executionMode", ExecutionMode.REPLAY_STRICT);
        final ToolResult strictResult = PlaybookToolReplayer.replayStep(strictStep, this.registry, this.context);
        assertEquals(ToolResult.Status.SUCCESS, strictResult.status());
        assertEquals(PlaybookStepStatus.SUCCESS, strictStep.getStatus());
        assertEquals(1, this.executedCalls.size());

        final PlaybookStep healingStep = createCoordinateClickStep("Click mini cart link", 128, 30, recordedVector);
        final DomFeatureVector alternateCartCandidate = new DomFeatureVector(
            "a",
            "CART 1",
            Set.of("hover:bg-sand-50", "hover:text-terracotta-500"),
            Map.of("id", "healed-cart"),
            "link",
            "Shopping Cart with 1 items",
            "div",
            0,
            240,
            10,
            80,
            36
        );
        this.context.setVariable("liveCandidates", List.of(alternateCartCandidate));
        this.context.setVariable("neodymium.executionMode", ExecutionMode.REPLAY_WITH_HEALING);
        final ToolResult healingModeResult = PlaybookToolReplayer.replayStep(healingStep, this.registry, this.context);
        assertEquals(ToolResult.Status.SUCCESS, healingModeResult.status());
        assertEquals(PlaybookStepStatus.SUCCESS, healingStep.getStatus(),
            "Verified strong DOM identity with hover-tinted tile (>= 0.90) must not trigger proactive self-healing");
        assertEquals(2, this.executedCalls.size());
        assertEquals("coord:128,30", this.executedCalls.get(1).arguments().path("target").asText());
    }

    @Test
    public void testTextlessAndGraphicTargetsEnforceStrictCoordinateSsimThreshold() throws Exception
    {
        final String baselinePng = createSolidPngBase64(250, 250, 250);
        final String hoverTintedPng = createSolidPngBase64(172, 172, 172);
        final String baselineTile = ScreenshotHasher.computeTileSsimMatrix(baselinePng, 160, 220, 32);
        final String hoverTile = ScreenshotHasher.computeTileSsimMatrix(hoverTintedPng, 160, 220, 32);
        final double hoverSsim = ScreenshotHasher.calculateSsim(baselineTile, hoverTile);
        assertTrue(hoverSsim >= 0.91 && hoverSsim < 0.95,
            "Expected synthetic tile SSIM in [0.91, 0.95), got " + hoverSsim);

        this.context.setVariable("neodymium.executionMode", ExecutionMode.REPLAY_STRICT);

        final DomFeatureVector textlessIcon = new DomFeatureVector(
            "button",
            "",
            Set.of("icon-btn"),
            Map.of("aria-label", "Palette Brush", "data-graphic-sig", "svg:0 0 24 24|p:M4 4"),
            "button",
            "Palette Brush",
            "div",
            0,
            140,
            200,
            40,
            40,
            "",
            baselineTile
        );
        final Map<String, Object> matchedTextlessIcon = Map.of(
            "selector", "button[aria-label=\"Palette Brush\"]",
            "tagName", "button",
            "text", "",
            "attributes", Map.of("aria-label", "Palette Brush", "data-graphic-sig", "svg:0 0 24 24|p:M4 4"),
            "accessibleName", "Palette Brush",
            "parentTag", "div",
            "siblingIndex", 0,
            "relX", 20,
            "relY", 20
        );
        WebDriverRunner.setWebDriver(createMockPointDriver(matchedTextlessIcon, hoverTintedPng));
        final PlaybookStep iconStep = createCoordinateClickStep("Click textless icon", 160, 220, textlessIcon);
        final AssertionError iconErr = assertThrows(
            AssertionError.class,
            () -> PlaybookToolReplayer.replayStep(iconStep, this.registry, this.context)
        );
        assertTrue(iconErr.getMessage().contains("Coordinate visual tile SSIM mismatch in REPLAY_STRICT"),
            iconErr.getMessage());
        assertTrue(iconErr.getMessage().contains("< 0.95, strongDomIdentity=false"), iconErr.getMessage());

        final DomFeatureVector canvasTarget = new DomFeatureVector(
            "canvas",
            "Canvas Fallback",
            Set.of("stage"),
            Map.of("id", "design-canvas"),
            "img",
            "Canvas Fallback",
            "div",
            0,
            100,
            100,
            300,
            300,
            "",
            baselineTile
        );
        final Map<String, Object> matchedCanvas = Map.of(
            "selector", "#design-canvas",
            "tagName", "canvas",
            "text", "Canvas Fallback",
            "attributes", Map.of("id", "design-canvas"),
            "relX", 60,
            "relY", 120
        );
        WebDriverRunner.setWebDriver(createMockPointDriver(matchedCanvas, hoverTintedPng));
        final PlaybookStep canvasStep = createCoordinateClickStep("Click canvas point", 160, 220, canvasTarget);
        final AssertionError canvasErr = assertThrows(
            AssertionError.class,
            () -> PlaybookToolReplayer.replayStep(canvasStep, this.registry, this.context)
        );
        assertTrue(canvasErr.getMessage().contains("Coordinate visual tile SSIM mismatch in REPLAY_STRICT"),
            canvasErr.getMessage());
        assertTrue(canvasErr.getMessage().contains("< 0.95, strongDomIdentity=false"), canvasErr.getMessage());

        final DomFeatureVector svgTarget = new DomFeatureVector(
            "svg",
            "Map Icon",
            Set.of(),
            Map.of(),
            "img",
            "Map Icon",
            "div",
            0,
            100,
            100,
            64,
            64,
            "",
            baselineTile
        );
        final Map<String, Object> matchedSvg = Map.of(
            "selector", "svg",
            "tagName", "svg",
            "text", "Map Icon",
            "relX", 32,
            "relY", 32
        );
        WebDriverRunner.setWebDriver(createMockPointDriver(matchedSvg, hoverTintedPng));
        final PlaybookStep svgStep = createCoordinateClickStep("Click SVG point", 160, 220, svgTarget);
        final AssertionError svgErr = assertThrows(
            AssertionError.class,
            () -> PlaybookToolReplayer.replayStep(svgStep, this.registry, this.context)
        );
        assertTrue(svgErr.getMessage().contains("Coordinate visual tile SSIM mismatch in REPLAY_STRICT"),
            svgErr.getMessage());
        assertTrue(svgErr.getMessage().contains("< 0.95, strongDomIdentity=false"), svgErr.getMessage());
    }

    @Test
    public void testCoordinateSsimThresholdPropertyOverrideTakesEffectInStrictReplay() throws Exception
    {
        final String baselinePng = createSolidPngBase64(250, 250, 250);
        final String hoverTintedPng = createSolidPngBase64(172, 172, 172);
        final String baselineTile = ScreenshotHasher.computeTileSsimMatrix(baselinePng, 128, 30, 32);
        final String hoverTile = ScreenshotHasher.computeTileSsimMatrix(hoverTintedPng, 128, 30, 32);
        final double hoverSsim = ScreenshotHasher.calculateSsim(baselineTile, hoverTile);
        assertTrue(hoverSsim >= 0.91 && hoverSsim < 0.95,
            "Expected hover-tinted synthetic tile SSIM in [0.91, 0.95), got " + hoverSsim);

        this.context.setVariable("neodymium.executionMode", ExecutionMode.REPLAY_STRICT);

        final DomFeatureVector verifiedCart = new DomFeatureVector(
            "a",
            "CART 1",
            Set.of(),
            Map.of("id", "cart-btn-anchor"),
            "link",
            "CART 1",
            "div",
            0,
            100,
            10,
            80,
            36,
            "",
            baselineTile
        );
        final Map<String, Object> matchedCart = Map.of(
            "selector", "#cart-btn-anchor",
            "tagName", "a",
            "text", "CART 1",
            "relX", 28,
            "relY", 20
        );
        WebDriverRunner.setWebDriver(createMockPointDriver(matchedCart, hoverTintedPng));

        System.setProperty(AiConfiguration.PROP_COORDINATE_SSIM_MIN_SCORE, "0.97");
        AiConfiguration.resetInstance();
        final PlaybookStep tightenedStep = createCoordinateClickStep("Click cart with raised threshold", 128, 30, verifiedCart);
        final AssertionError raisedErr = assertThrows(
            AssertionError.class,
            () -> PlaybookToolReplayer.replayStep(tightenedStep, this.registry, this.context)
        );
        assertTrue(raisedErr.getMessage().contains("< 0.97"), raisedErr.getMessage());

        final DomFeatureVector canvasTarget = new DomFeatureVector(
            "canvas",
            "",
            Set.of(),
            Map.of("id", "design-canvas"),
            "img",
            "",
            "div",
            0,
            100,
            100,
            300,
            300,
            "",
            baselineTile
        );
        final Map<String, Object> matchedCanvas = Map.of(
            "selector", "#design-canvas",
            "tagName", "canvas",
            "text", "",
            "attributes", Map.of("id", "design-canvas"),
            "parentTag", "div",
            "siblingIndex", 0,
            "relX", 60,
            "relY", 120
        );
        WebDriverRunner.setWebDriver(createMockPointDriver(matchedCanvas, hoverTintedPng));

        System.setProperty(AiConfiguration.PROP_COORDINATE_SSIM_MIN_SCORE, "0.85");
        AiConfiguration.resetInstance();
        final PlaybookStep relaxedStep = createCoordinateClickStep("Click canvas with lowered threshold", 128, 30, canvasTarget);
        final ToolResult relaxedResult = PlaybookToolReplayer.replayStep(relaxedStep, this.registry, this.context);
        assertEquals(ToolResult.Status.SUCCESS, relaxedResult.status());
        assertEquals(1, this.executedCalls.size());
    }

    private PlaybookStep createCoordinateClickStep(
            final String instruction,
            final int x,
            final int y,
            final DomFeatureVector recordedVector)
    {
        final PlaybookStep step = new PlaybookStep(instruction);
        final ObjectNode clickArgs = MAPPER.createObjectNode();
        clickArgs.put("target", "coord:" + x + "," + y);
        clickArgs.put("x", x);
        clickArgs.put("y", y);
        clickArgs.set("domFeatureVector", MAPPER.valueToTree(recordedVector));
        step.addToolCall(new ToolCall("call-coord-guard", "browser_click", clickArgs));
        return step;
    }

    private static WebDriver createMockPointDriver(final Map<String, Object> scriptResult, final String base64Screenshot)
    {
        return (WebDriver) Proxy.newProxyInstance(
            CoordinateReplayGuardTest.class.getClassLoader(),
            new Class<?>[] { WebDriver.class, JavascriptExecutor.class, TakesScreenshot.class },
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
                if ("getScreenshotAs".equals(method.getName()) && args != null && args.length == 1
                        && OutputType.BASE64.equals(args[0]))
                {
                    return base64Screenshot;
                }
                return null;
            }
        );
    }

    private static String createSolidPngBase64(final int red, final int green, final int blue) throws IOException
    {
        final BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = img.createGraphics();
        g.setColor(new Color(red, green, blue));
        g.fillRect(0, 0, 200, 200);
        g.dispose();
        try (final ByteArrayOutputStream baos = new ByteArrayOutputStream())
        {
            ImageIO.write(img, "png", baos);
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        }
    }
}
