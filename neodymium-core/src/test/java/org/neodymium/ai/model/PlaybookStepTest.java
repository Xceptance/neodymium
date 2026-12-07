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
package org.neodymium.ai.model;

import java.util.List;
import java.util.Map;
import java.util.Set;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.client.LlmRegistry;
import org.neodymium.ai.event.ExecutionEventBus;
import org.neodymium.ai.executor.MockTargetExecutor;
import org.neodymium.ai.playbook.YamlPlaybookParser;
import org.neodymium.ai.resources.InMemoryResourceManager;
import org.neodymium.ai.runner.StateMachineRunner;
import org.neodymium.ai.session.AiSession;

/**
 * Unit tests for {@link PlaybookStep} visual and full-page instruction detection methods.
 *
 * @author AI-generated: Gemini 3.6 Flash (High)
 * @author Xceptance GmbH 2026
 */
public class PlaybookStepTest
{
    @Test
    public void testIsVisualStep()
    {
        final PlaybookStep standardStep = new PlaybookStep();
        standardStep.setInstruction("Click on the login button");
        Assertions.assertFalse(standardStep.isVisualStep());

        final PlaybookStep visualStep = new PlaybookStep();
        visualStep.setInstruction("Verify header logo position (visual)");
        Assertions.assertTrue(visualStep.isVisualStep());

        final PlaybookStep layoutStep = new PlaybookStep();
        layoutStep.setInstruction("Check sidebar layout (layout)");
        Assertions.assertFalse(layoutStep.isVisualStep());
        Assertions.assertTrue(layoutStep.isLayoutStep());
    }

    @Test
    public void testIsLayoutStep()
    {
        final PlaybookStep standardStep = new PlaybookStep();
        standardStep.setInstruction("Click on the login button");
        Assertions.assertFalse(standardStep.isLayoutStep());

        final PlaybookStep defaultLayout = new PlaybookStep();
        defaultLayout.setInstruction("Verify category grid layout (layout)");
        Assertions.assertTrue(defaultLayout.isLayoutStep());
        Assertions.assertFalse(defaultLayout.isVisualStep());
        Assertions.assertFalse(defaultLayout.isFullPageVisualStep());
        Assertions.assertEquals(0.92, defaultLayout.getSsimMinScore(), 0.001);

        final PlaybookStep threshStep1 = new PlaybookStep();
        threshStep1.setInstruction("Check layout (layout: threshold=0.90)");
        Assertions.assertTrue(threshStep1.isLayoutStep());
        Assertions.assertEquals(0.90, threshStep1.getSsimMinScore(), 0.001);

        final PlaybookStep threshStep2 = new PlaybookStep();
        threshStep2.setInstruction("Check layout (layout: 88%)");
        Assertions.assertTrue(threshStep2.isLayoutStep());
        Assertions.assertEquals(0.88, threshStep2.getSsimMinScore(), 0.001);

        final PlaybookStep fullStep = new PlaybookStep();
        fullStep.setInstruction("Check entire page structure (layout: full)");
        Assertions.assertTrue(fullStep.isLayoutStep());
        Assertions.assertTrue(fullStep.isFullPageVisualStep());
        Assertions.assertEquals(0.92, fullStep.getSsimMinScore(), 0.001);

        final PlaybookStep combStep1 = new PlaybookStep();
        combStep1.setInstruction("Check entire page (layout: full, threshold=0.85)");
        Assertions.assertTrue(combStep1.isLayoutStep());
        Assertions.assertTrue(combStep1.isFullPageVisualStep());
        Assertions.assertEquals(0.85, combStep1.getSsimMinScore(), 0.001);

        final PlaybookStep combStep2 = new PlaybookStep();
        combStep2.setInstruction("Check entire page (layout: 95%, full)");
        Assertions.assertTrue(combStep2.isLayoutStep());
        Assertions.assertTrue(combStep2.isFullPageVisualStep());
        Assertions.assertEquals(0.95, combStep2.getSsimMinScore(), 0.001);
    }

    @Test
    public void testIsHintStep()
    {
        final PlaybookStep standardStep = new PlaybookStep();
        standardStep.setInstruction("Click on the login button");
        Assertions.assertFalse(standardStep.isHintStep());

        final PlaybookStep standardHintStep = new PlaybookStep();
        standardHintStep.setInstruction("Click submit (hint: #submit-order)");
        Assertions.assertTrue(standardHintStep.isHintStep());

        final PlaybookStep noSpaceHintStep = new PlaybookStep();
        noSpaceHintStep.setInstruction("Click search (hint:#search)");
        Assertions.assertTrue(noSpaceHintStep.isHintStep());

        final PlaybookStep spaceTolerantHintStep = new PlaybookStep();
        spaceTolerantHintStep.setInstruction("Click cart ( hint : button.cart-btn )");
        Assertions.assertTrue(spaceTolerantHintStep.isHintStep());
    }

    @Test
    public void testIsFullPageVisualStep()
    {
        final PlaybookStep standardVisualStep = new PlaybookStep();
        standardVisualStep.setInstruction("Verify footer links (visual)");
        Assertions.assertTrue(standardVisualStep.isVisualStep());
        Assertions.assertFalse(standardVisualStep.isFullPageVisualStep());

        final PlaybookStep visualFullNoSpace = new PlaybookStep();
        visualFullNoSpace.setInstruction("Inspect footer (visual:full)");
        Assertions.assertTrue(visualFullNoSpace.isVisualStep());
        Assertions.assertTrue(visualFullNoSpace.isFullPageVisualStep());

        final PlaybookStep visualFullSpaces = new PlaybookStep();
        visualFullSpaces.setInstruction("Inspect full page overview ( visual : full )");
        Assertions.assertTrue(visualFullSpaces.isVisualStep());
        Assertions.assertTrue(visualFullSpaces.isFullPageVisualStep());
    }

    @Test
    public void testDurationAndDelayFields() throws Exception
    {
        final PlaybookStep step = new PlaybookStep();
        step.setInstruction("Click submit");
        step.setDurationMs(350L);
        step.setDelayMs(700L);

        Assertions.assertEquals(350L, step.getDurationMs());
        Assertions.assertEquals(700L, step.getDelayMs());

        final ObjectMapper mapper = new ObjectMapper();
        final String json = mapper.writeValueAsString(step);
        Assertions.assertTrue(json.contains("\"durationMs\":350") || json.contains("\"durationMs\" : 350"));
        Assertions.assertTrue(json.contains("\"delayMs\":700") || json.contains("\"delayMs\" : 700"));

        final PlaybookStep deserialized = mapper.readValue(json, PlaybookStep.class);
        Assertions.assertEquals(350L, deserialized.getDurationMs());
        Assertions.assertEquals(700L, deserialized.getDelayMs());
    }

    @Test
    public void testTargetFrameworkAndDomFeatureVectorSerialization() throws Exception
    {
        final PlaybookStep step = new PlaybookStep();
        step.setInstruction("Click submit button");
        step.setTargetFramework("SELENIUM_SELENIDE");
        step.setSemanticContext("Primary checkout purchase button");
        step.setDomFeatureVector(new DomFeatureVector(
            "button",
            "Place Order",
            Set.of("btn", "btn-primary"),
            Map.of("type", "submit", "id", "btn-order"),
            "button",
            "Place Order",
            "form",
            3
        ));

        final ObjectMapper mapper = new ObjectMapper();
        final String json = mapper.writeValueAsString(step);

        Assertions.assertTrue(json.contains("\"targetFramework\" : \"SELENIUM_SELENIDE\"") || json.contains("\"targetFramework\":\"SELENIUM_SELENIDE\""));
        Assertions.assertTrue(json.contains("\"schemaVersion\" : \"" + PlaybookStep.CURRENT_SCHEMA_VERSION + "\"") || json.contains("\"schemaVersion\":\"" + PlaybookStep.CURRENT_SCHEMA_VERSION + "\""));
        Assertions.assertTrue(json.contains("\"semanticContext\" : \"Primary checkout purchase button\"") || json.contains("\"semanticContext\":\"Primary checkout purchase button\""));
        Assertions.assertTrue(json.contains("\"domFeatureVector\""));

        final PlaybookStep deserialized = mapper.readValue(json, PlaybookStep.class);
        Assertions.assertEquals("SELENIUM_SELENIDE", deserialized.getTargetFramework());
        Assertions.assertEquals(PlaybookStep.CURRENT_SCHEMA_VERSION, deserialized.getSchemaVersion());
        Assertions.assertEquals("Primary checkout purchase button", deserialized.getSemanticContext());
        Assertions.assertNotNull(deserialized.getDomFeatureVector());
        Assertions.assertEquals("button", deserialized.getDomFeatureVector().getTag());
        Assertions.assertEquals("Place Order", deserialized.getDomFeatureVector().getText());
    }

    @Test
    public void testIncompatibleFrameworkValidationOnExecution() throws Exception
    {
        final String json = """
            [
              {
                "instruction": "Click on cart",
                "targetFramework": "PLAYWRIGHT",
                "schemaVersion": "3.0"
              }
            ]
            """;
        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("mock_playbook.json", json);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("mock_playbook.json", manager);
        Assertions.assertNotNull(playbook);
        Assertions.assertEquals(1, playbook.getSteps().size());
        Assertions.assertEquals("PLAYWRIGHT", playbook.getSteps().get(0).getTargetFramework());
        final AiSession session = AiSession.mock(new SessionData(), new LlmRegistry(), new ExecutionEventBus(), new MockTargetExecutor());
        session.getExecutionContext().getTransientData().put("playbook.steps", playbook.getSteps());
        final StateMachineRunner runner = new StateMachineRunner(session);
        Assertions.assertThrows(IncompatibleFrameworkException.class, () -> runner.run());
    }

    @Test
    public void testPlaybookStepWithRegexActionSerialization() throws Exception
    {
        final PlaybookStep step = new PlaybookStep();
        step.setInstruction("An order number is shown in the form 'V-[0-9]+-US'.");
        final Action action = new Action("ASSERT", "[data-ai='xcuulzml']", List.of("V-[0-9]+-US"),
                "Extracted ASSERT action", "Matching dynamic order number pattern", true);
        step.getActions().add(action);

        final ObjectMapper mapper = new ObjectMapper();
        final String json = mapper.writeValueAsString(step);
        Assertions.assertTrue(json.contains("\"isRegex\":true") || json.contains("\"isRegex\" : true"));

        final PlaybookStep deserialized = mapper.readValue(json, PlaybookStep.class);
        Assertions.assertEquals(1, deserialized.getActions().size());
        final Action deserializedAction = deserialized.getActions().get(0);
        Assertions.assertEquals("ASSERT", deserializedAction.getType());
        Assertions.assertEquals("[data-ai='xcuulzml']", deserializedAction.getTarget());
        Assertions.assertEquals("V-[0-9]+-US", deserializedAction.getValue());
        Assertions.assertTrue(deserializedAction.isRegex());
    }

    @Test
    public void testTimeoutParsingAndSerialization() throws Exception
    {
        final PlaybookStep stepMs = new PlaybookStep();
        stepMs.setInstruction("Wait for loader to vanish (timeout: 5000ms)");
        Assertions.assertEquals("Wait for loader to vanish", stepMs.getInstruction());
        Assertions.assertEquals(5000L, stepMs.getTimeoutMs());

        final PlaybookStep stepSec = new PlaybookStep();
        stepSec.setInstruction("Wait for response (timeout: 10s)");
        Assertions.assertEquals("Wait for response", stepSec.getInstruction());
        Assertions.assertEquals(10000L, stepSec.getTimeoutMs());

        final ObjectMapper mapper = new ObjectMapper();
        final String json = mapper.writeValueAsString(stepSec);
        Assertions.assertTrue(json.contains("\"timeoutMs\":10000") || json.contains("\"timeoutMs\" : 10000"));

        final PlaybookStep deserialized = mapper.readValue(json, PlaybookStep.class);
        Assertions.assertEquals(10000L, deserialized.getTimeoutMs());
    }

    @Test
    public void testGetFullInstructionAndInteractiveSubSteps()
    {
        final PlaybookStep parent = new PlaybookStep("Locate the promo code input field:");
        Assertions.assertFalse(parent.hasInteractiveSubSteps());
        Assertions.assertEquals("Locate the promo code input field:", parent.getFullInstruction());

        final PlaybookStep sub1 = new PlaybookStep("clear its content");
        final PlaybookStep sub2 = new PlaybookStep("type 'FREEGIFT' into it");
        final PlaybookStep sub3 = new PlaybookStep("Submit the promo code form.");
        final PlaybookStep sub4 = new PlaybookStep("Assert that the cart items table contains a line item for 'Free Bonus Gift'.");

        parent.getSubSteps().addAll(List.of(sub1, sub2, sub3, sub4));
        sub1.setParent(parent);
        sub2.setParent(parent);
        sub3.setParent(parent);
        sub4.setParent(parent);

        Assertions.assertTrue(parent.hasInteractiveSubSteps());
        final String full = parent.getFullInstruction();
        Assertions.assertTrue(full.contains("Locate the promo code input field:"));
        Assertions.assertTrue(full.contains("  - clear its content"));
        Assertions.assertTrue(full.contains("  - type 'FREEGIFT' into it"));
        Assertions.assertTrue(full.contains("  - Submit the promo code form."));
        Assertions.assertTrue(full.contains("  - Assert that the cart items table contains a line item for 'Free Bonus Gift'."));

        final PlaybookStep pureAssertParent = new PlaybookStep("Verify cart details:");
        pureAssertParent.getSubSteps().add(new PlaybookStep("Verify total is $10.00"));
        Assertions.assertFalse(pureAssertParent.hasInteractiveSubSteps());
    }

    @Test
    public void testSubStepModifierInheritance()
    {
        final PlaybookStep parent = new PlaybookStep("Locate promo field:");
        final PlaybookStep subAction = new PlaybookStep("type 'DISCOUNT' into field");
        final PlaybookStep subBug = new PlaybookStep("Assert item 'Free Gift' is present (bug: PROMO-101)");
        final PlaybookStep subOptional = new PlaybookStep("Check badge (optional)");
        final PlaybookStep subContinue = new PlaybookStep("Check tooltip (continue-on-error)");
        final PlaybookStep subNoHealing = new PlaybookStep("Click legacy link (no-healing)");
        final PlaybookStep subNoReplay = new PlaybookStep("Generate OTP token (no-replay)");

        parent.getSubSteps().addAll(List.of(subAction, subBug, subOptional, subContinue, subNoHealing, subNoReplay));

        Assertions.assertTrue(parent.isBug());
        Assertions.assertEquals("PROMO-101", parent.getBugDetails());
        Assertions.assertFalse(parent.isOptional(), "Parent container must not inherit optional from child sub-step");
        Assertions.assertTrue(parent.isContinueOnError());
        Assertions.assertTrue(parent.isNoHealing());
        Assertions.assertTrue(parent.isNoReplay());

        final PlaybookStep optParent = new PlaybookStep("Optional container (optional)");
        final PlaybookStep optChild = new PlaybookStep("sub action");
        optParent.getSubSteps().add(optChild);
        optChild.setParent(optParent);
        Assertions.assertTrue(optParent.isOptional());
        Assertions.assertTrue(optChild.isOptional(), "Child step must inherit optional from parent container");

        final PlaybookStep cleanParent = new PlaybookStep("Standard step:");
        cleanParent.getSubSteps().add(new PlaybookStep("click search button"));
        Assertions.assertFalse(cleanParent.isBug());
        Assertions.assertNull(cleanParent.getBugDetails());
        Assertions.assertFalse(cleanParent.isOptional());
        Assertions.assertFalse(cleanParent.isContinueOnError());
        Assertions.assertFalse(cleanParent.isNoHealing());
        Assertions.assertFalse(cleanParent.isNoReplay());
    }

    @Test
    public void testCompositeStepModifierSerializationRoundTrip() throws Exception
    {
        final PlaybookStep parent = new PlaybookStep("Locate promo field:");
        final PlaybookStep subAction = new PlaybookStep("type 'DISCOUNT' into field");
        final PlaybookStep subBug = new PlaybookStep("Assert item 'Free Gift' is present (bug: PROMO-101)");
        final PlaybookStep subOptional = new PlaybookStep("Check badge (optional)");
        final PlaybookStep subNoReplay = new PlaybookStep("Generate OTP token (no-replay)");

        parent.getSubSteps().addAll(List.of(subAction, subBug, subOptional, subNoReplay));
        subAction.setParent(parent);
        subBug.setParent(parent);
        subOptional.setParent(parent);
        subNoReplay.setParent(parent);

        final ObjectMapper mapper = new ObjectMapper();
        final String json = mapper.writeValueAsString(parent);

        Assertions.assertTrue(json.contains("\"bug\":false") || json.contains("\"bug\" : false"));
        Assertions.assertTrue(json.contains("\"optional\":false") || json.contains("\"optional\" : false"));
        Assertions.assertTrue(json.contains("\"noReplay\":false") || json.contains("\"noReplay\" : false"));

        final PlaybookStep deserialized = mapper.readValue(json, PlaybookStep.class);
        for (final PlaybookStep child : deserialized.getSubSteps())
        {
            child.setParent(deserialized);
        }

        Assertions.assertTrue(deserialized.isBug());
        Assertions.assertEquals("PROMO-101", deserialized.getBugDetails());
        Assertions.assertFalse(deserialized.isOptional(), "Deserialized parent must not inherit optional from child sub-step");
        Assertions.assertTrue(deserialized.isNoReplay());

        final PlaybookStep deserializedSubAction = deserialized.getSubSteps().get(0);
        Assertions.assertFalse(deserializedSubAction.isBug(), "subAction must not inherit bug from sibling");
        Assertions.assertFalse(deserializedSubAction.isOptional(), "subAction must not inherit optional from sibling");
        Assertions.assertFalse(deserializedSubAction.isNoReplay(), "subAction must not inherit noReplay from sibling");

        final PlaybookStep deserializedSubBug = deserialized.getSubSteps().get(1);
        Assertions.assertTrue(deserializedSubBug.isBug());
        Assertions.assertEquals("PROMO-101", deserializedSubBug.getBugDetails());
    }

    @Test
    public void testVisualTagVariantsAndThresholdParsing()
    {
        // 1. (visual) default - no fullPage, no ssimMinScore
        final PlaybookStep defaultVisual = new PlaybookStep("Check banner (visual)");
        Assertions.assertTrue(defaultVisual.isVisualStep());
        Assertions.assertFalse(defaultVisual.isFullPageVisualStep());
        Assertions.assertNull(defaultVisual.getSsimMinScore());

        // 2. (visual: full) and (visual:full) - fullPage=true, no ssimMinScore
        final PlaybookStep visualFull1 = new PlaybookStep("Check banner (visual: full)");
        Assertions.assertTrue(visualFull1.isVisualStep());
        Assertions.assertTrue(visualFull1.isFullPageVisualStep());
        Assertions.assertNull(visualFull1.getSsimMinScore());

        final PlaybookStep visualFull2 = new PlaybookStep("Check banner (visual:full)");
        Assertions.assertTrue(visualFull2.isVisualStep());
        Assertions.assertTrue(visualFull2.isFullPageVisualStep());
        Assertions.assertNull(visualFull2.getSsimMinScore());

        final PlaybookStep visualFull3 = new PlaybookStep("Check banner ( visual : full )");
        Assertions.assertTrue(visualFull3.isVisualStep());
        Assertions.assertTrue(visualFull3.isFullPageVisualStep());
        Assertions.assertNull(visualFull3.getSsimMinScore());

        // 3. (visual: threshold=0.98) and variants
        final PlaybookStep threshStep1 = new PlaybookStep("Check banner (visual: threshold=0.98)");
        Assertions.assertTrue(threshStep1.isVisualStep());
        Assertions.assertFalse(threshStep1.isFullPageVisualStep());
        Assertions.assertEquals(0.98, threshStep1.getSsimMinScore(), 0.0001);

        final PlaybookStep threshStep2 = new PlaybookStep("Check banner (visual:threshold=0.98)");
        Assertions.assertTrue(threshStep2.isVisualStep());
        Assertions.assertEquals(0.98, threshStep2.getSsimMinScore(), 0.0001);

        final PlaybookStep threshStep3 = new PlaybookStep("Check banner ( visual : threshold = 0.98 )");
        Assertions.assertTrue(threshStep3.isVisualStep());
        Assertions.assertEquals(0.98, threshStep3.getSsimMinScore(), 0.0001);

        // 4. Combined full + threshold variants (with and without spaces, order independent)
        final PlaybookStep combStep1 = new PlaybookStep("Check banner (visual: full,threshold=0.98)");
        Assertions.assertTrue(combStep1.isVisualStep());
        Assertions.assertTrue(combStep1.isFullPageVisualStep());
        Assertions.assertEquals(0.98, combStep1.getSsimMinScore(), 0.0001);

        final PlaybookStep combStep2 = new PlaybookStep("Check banner (visual: full, threshold=0.98)");
        Assertions.assertTrue(combStep2.isVisualStep());
        Assertions.assertTrue(combStep2.isFullPageVisualStep());
        Assertions.assertEquals(0.98, combStep2.getSsimMinScore(), 0.0001);

        final PlaybookStep combStep3 = new PlaybookStep("Check banner (visual:full,threshold=0.98)");
        Assertions.assertTrue(combStep3.isVisualStep());
        Assertions.assertTrue(combStep3.isFullPageVisualStep());
        Assertions.assertEquals(0.98, combStep3.getSsimMinScore(), 0.0001);

        final PlaybookStep combStep4 = new PlaybookStep("Check banner (visual: threshold=0.98, full)");
        Assertions.assertTrue(combStep4.isVisualStep());
        Assertions.assertTrue(combStep4.isFullPageVisualStep());
        Assertions.assertEquals(0.98, combStep4.getSsimMinScore(), 0.0001);

        // 5. Percentages and shorthand numbers
        final PlaybookStep percentStep = new PlaybookStep("Check banner (visual: threshold=98%)");
        Assertions.assertEquals(0.98, percentStep.getSsimMinScore(), 0.0001);

        final PlaybookStep shorthandStep = new PlaybookStep("Check banner (visual: 0.95)");
        Assertions.assertEquals(0.95, shorthandStep.getSsimMinScore(), 0.0001);

        // 6. Standalone threshold tag
        final PlaybookStep standaloneStep = new PlaybookStep("Check banner (threshold: 0.92)");
        Assertions.assertEquals(0.92, standaloneStep.getSsimMinScore(), 0.0001);
    }

    @Test
    public void testVisualSerializationExclusionWhenNull() throws Exception
    {
        final ObjectMapper mapper = new ObjectMapper();

        // Step with (visual) must NOT contain ssimMinScore in JSON
        final PlaybookStep stepDefault = new PlaybookStep("Verify logo (visual)");
        final String jsonDefault = mapper.writeValueAsString(stepDefault);
        Assertions.assertFalse(jsonDefault.contains("ssimMinScore"), "ssimMinScore must not be serialized when null for (visual)");
        Assertions.assertFalse(jsonDefault.contains("threshold"), "threshold must not be serialized when null for (visual)");

        // Step with (visual: full) must NOT contain ssimMinScore in JSON
        final PlaybookStep stepFull = new PlaybookStep("Verify logo (visual: full)");
        final String jsonFull = mapper.writeValueAsString(stepFull);
        Assertions.assertFalse(jsonFull.contains("ssimMinScore"), "ssimMinScore must not be serialized when null for (visual: full)");

        // Step with (visual: threshold=0.98) MUST contain ssimMinScore in JSON
        final PlaybookStep stepWithThresh = new PlaybookStep("Verify logo (visual: threshold=0.98)");
        final String jsonWithThresh = mapper.writeValueAsString(stepWithThresh);
        Assertions.assertTrue(jsonWithThresh.contains("\"ssimMinScore\":0.98") || jsonWithThresh.contains("\"ssimMinScore\" : 0.98"),
            "ssimMinScore must be serialized when explicitly specified");
    }

    @Test
    public void testThresholdDeserializationJsonAlias() throws Exception
    {
        final ObjectMapper mapper = new ObjectMapper();

        final String jsonAlias = "{\"instruction\":\"Verify logo\",\"threshold\":0.97}";
        final PlaybookStep fromAlias = mapper.readValue(jsonAlias, PlaybookStep.class);
        Assertions.assertEquals(0.97, fromAlias.getSsimMinScore(), 0.0001);

        final String jsonOriginal = "{\"instruction\":\"Verify logo\",\"ssimMinScore\":0.96}";
        final PlaybookStep fromOriginal = mapper.readValue(jsonOriginal, PlaybookStep.class);
        Assertions.assertEquals(0.96, fromOriginal.getSsimMinScore(), 0.0001);
    }

    @Test
    public void testContextLevelTagParsing()
    {
        final PlaybookStep stepEquals = new PlaybookStep("Verify the estimated total is displayed (contextlevel=standard)");
        Assertions.assertEquals("Verify the estimated total is displayed", stepEquals.getInstruction());
        Assertions.assertEquals("STANDARD", stepEquals.getContextLevel());

        final PlaybookStep stepColon = new PlaybookStep("Verify cart items (contextlevel: lean)");
        Assertions.assertEquals("Verify cart items", stepColon.getInstruction());
        Assertions.assertEquals("LEAN", stepColon.getContextLevel());

        final PlaybookStep stepSpaces = new PlaybookStep("Verify pricing ( contextlevel = rich )");
        Assertions.assertEquals("Verify pricing", stepSpaces.getInstruction());
        Assertions.assertEquals("RICH", stepSpaces.getContextLevel());

        final PlaybookStep stepShortColon = new PlaybookStep("Scroll to the footer (context: lean)");
        Assertions.assertEquals("Scroll to the footer", stepShortColon.getInstruction());
        Assertions.assertEquals("LEAN", stepShortColon.getContextLevel());

        final PlaybookStep stepShortEquals = new PlaybookStep("Scroll to the footer (context=minimal)");
        Assertions.assertEquals("Scroll to the footer", stepShortEquals.getInstruction());
        Assertions.assertEquals("MINIMAL", stepShortEquals.getContextLevel());

        final PlaybookStep stepShortNone = new PlaybookStep("Scroll to the footer (context: none)");
        Assertions.assertEquals("Scroll to the footer", stepShortNone.getInstruction());
        Assertions.assertEquals("HINT", stepShortNone.getContextLevel());

        final PlaybookStep stepShortHyphen = new PlaybookStep("Check layout (context: visual-lean)");
        Assertions.assertEquals("Check layout", stepShortHyphen.getInstruction());
        Assertions.assertEquals("VISUAL_LEAN", stepShortHyphen.getContextLevel());
    }

    @Test
    public void testIsMarkerStep()
    {
        final PlaybookStep standardStep = new PlaybookStep("Click on the login button");
        Assertions.assertFalse(standardStep.isMarker());

        final PlaybookStep markerStep = new PlaybookStep("Click the save icon (marker)");
        Assertions.assertTrue(markerStep.isMarker());
        Assertions.assertEquals("Click the save icon", markerStep.getInstruction());
        Assertions.assertEquals("Click the save icon (marker)", markerStep.getRawInstruction());

        final PlaybookStep spacedMarker = new PlaybookStep("Click the profile menu ( marker )");
        Assertions.assertTrue(spacedMarker.isMarker());
        Assertions.assertEquals("Click the profile menu", spacedMarker.getInstruction());
        Assertions.assertEquals("Click the profile menu ( marker )", spacedMarker.getRawInstruction());

        final PlaybookStep uppercaseMarker = new PlaybookStep("Click the bell (MARKER)");
        Assertions.assertTrue(uppercaseMarker.isMarker());
        Assertions.assertEquals("Click the bell", uppercaseMarker.getInstruction());
        Assertions.assertEquals("Click the bell (MARKER)", uppercaseMarker.getRawInstruction());
    }

    @Test
    public void testMarkerSerialization() throws Exception
    {
        final ObjectMapper mapper = new ObjectMapper();
        final PlaybookStep original = new PlaybookStep("Click the icon (marker)");
        Assertions.assertTrue(original.isMarker());
        Assertions.assertEquals("Click the icon (marker)", original.getRawInstruction());

        final String json = mapper.writeValueAsString(original);
        Assertions.assertTrue(json.contains("\"marker\":true"));
        Assertions.assertTrue(json.contains("\"rawInstruction\":\"Click the icon (marker)\""));

        final PlaybookStep deserialized = mapper.readValue(json, PlaybookStep.class);
        Assertions.assertTrue(deserialized.isMarker());
        Assertions.assertEquals("Click the icon", deserialized.getInstruction());
        Assertions.assertEquals("Click the icon (marker)", deserialized.getRawInstruction());
    }

    @Test
    public void testSourcePathSerialization() throws Exception
    {
        final ObjectMapper mapper = new ObjectMapper();

        final PlaybookStep withoutSourcePath = new PlaybookStep("Step without path");
        withoutSourcePath.setSourceFile("root.yaml");
        final String jsonWithoutPath = mapper.writeValueAsString(withoutSourcePath);
        Assertions.assertFalse(jsonWithoutPath.contains("\"sourcePath\""),
            "Null sourcePath should be omitted by @JsonInclude(NON_NULL)");

        final PlaybookStep withSourcePath = new PlaybookStep("Step with path");
        withSourcePath.setSourceFile("fragment.steps");
        withSourcePath.setSourcePath("suite/fragments/fragment.steps");
        final String jsonWithPath = mapper.writeValueAsString(withSourcePath);
        Assertions.assertTrue(jsonWithPath.contains("\"sourcePath\":\"suite/fragments/fragment.steps\""));

        final PlaybookStep deserialized = mapper.readValue(jsonWithPath, PlaybookStep.class);
        Assertions.assertEquals("fragment.steps", deserialized.getSourceFile());
        Assertions.assertEquals("suite/fragments/fragment.steps", deserialized.getSourcePath());
    }
}
