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
package org.neodymium.ai.integration.verla.demo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestMethodOrder;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.junit.AiDataSet;
import org.neodymium.ai.junit.AiJudge;
import org.neodymium.ai.junit.AiMode;
import org.neodymium.ai.junit.AiOutcomeVerification;
import org.neodymium.ai.junit.AiPlaybook;
import org.neodymium.ai.junit.NeodymiumAiTest;
import org.neodymium.ai.testing.BaseAiTest;
import org.neodymium.common.browser.Browser;
import org.neodymium.util.Neodymium;

/**
 * Combined Quality Judge and Outcome Verification Integration Test demonstrating the Multi-Locale
 * Auto-Translation pattern using promptAddon across French Canada and German storefronts.
 *
 * @author AI-generated: Gemini
 * @author Xceptance GmbH 2026
 */
@Browser("Chrome_1500x1000_headless")
@Tag("AuraIntegration")
@Tag("flow:demo")
@Tag("LiveAPI")
@NeodymiumAiTest
@AiPlaybook(value = "playbooks/integration/VerlaAutoTranslateCheckout.yaml", recordingDirectory = "target/playbooks/integration")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@AiOutcomeVerification(failOnError = false)
public class AutoTranslateCheckoutFullIntegrationTest extends BaseAiTest
{
    /**
     * Constructs a default AutoTranslateCheckoutFullIntegrationTest instance.
     */
    public AutoTranslateCheckoutFullIntegrationTest()
    {
    }

    /**
     * Set up dynamic test parameters and reset inventory before each run.
     */
    @BeforeEach
    public void setup()
    {
        if (server != null)
        {
            server.resetInventory();
        }
        Neodymium.getData().put("verla.url", String.format("https://localhost:%d", server.getHttpsPort()));
    }

    /**
     * Live recording mode execution with Quality Judge and Outcome Verification for dataset 'ca_fr'.
     */
    @Order(1)
    @AiJudge(true)
    @AiOutcomeVerification(true)
    @AiMode(ExecutionMode.FORCE_RECORDING)
    @AiDataSet("ca_fr")
    @AiPlaybook
    public void testCheckoutLiveFrenchCanadaWithJudgeAndOutcome()
    {
    }

    /**
     * Strict replay mode execution with Quality Judge and Outcome Verification for dataset 'ca_fr'.
     */
    @Order(2)
    @AiJudge(true)
    @AiOutcomeVerification(true)
    @AiMode(ExecutionMode.REPLAY_STRICT)
    @AiDataSet("ca_fr")
    @AiPlaybook(recordingMethod = "testCheckoutLiveFrenchCanadaWithJudgeAndOutcome")
    public void testCheckoutReplayFrenchCanadaWithJudgeAndOutcome()
    {
    }

    /**
     * Live recording mode execution with Quality Judge and Outcome Verification for dataset 'de'.
     */
    @Order(3)
    @AiJudge(true)
    @AiOutcomeVerification(true)
    @AiMode(ExecutionMode.FORCE_RECORDING)
    @AiDataSet("de")
    @AiPlaybook
    public void testCheckoutLiveGermanWithJudgeAndOutcome()
    {
    }

    /**
     * Strict replay mode execution with Quality Judge and Outcome Verification for dataset 'de'.
     */
    @Order(4)
    @AiJudge(true)
    @AiOutcomeVerification(true)
    @AiMode(ExecutionMode.REPLAY_STRICT)
    @AiDataSet("de")
    @AiPlaybook(recordingMethod = "testCheckoutLiveGermanWithJudgeAndOutcome")
    public void testCheckoutReplayGermanWithJudgeAndOutcome()
    {
    }
}
