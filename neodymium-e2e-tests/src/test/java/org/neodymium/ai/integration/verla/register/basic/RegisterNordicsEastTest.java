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
package org.neodymium.ai.integration.verla.register.basic;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestMethodOrder;
import org.neodymium.ai.config.AiConfiguration;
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
 * Basic User Registration and Account Creation Integration Test for Eastern/Nordic Europe and Japan datasets without judge or outcome verification.
 *
 * @author AI-generated: Gemini
 * @author Xceptance GmbH 2026
 */
@Browser("Chrome_1500x1000_headless")
@Tag("integration")
@Tag("verla")
@Tag("AuraIntegration")
@Tag("LiveAPI")
@Tag("flow:register")
@Tag("store:multi-dataset")
@Tag("mode:basic")
@NeodymiumAiTest
@AiJudge(false)
@AiOutcomeVerification(value = false, failOnError = false)
@AiDataSet({"pl", "se", "fi", "jp"})
@AiPlaybook(value = "verla/RegisterTest.yaml", recordingDirectory = "target/playbooks/integration/register/basic")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class RegisterNordicsEastTest extends BaseAiTest
{
    /**
     * Constructs a default RegisterNordicsEastTest instance.
     */
    public RegisterNordicsEastTest()
    {
    }

    /**
     * Set up dynamic test parameters before each run.
     */
    @BeforeEach
    public void setup()
    {
        if (server != null)
        {
            server.resetInventory();
        }
        Neodymium.getData().put("verla.url", String.format("https://localhost:%d", server.getHttpsPort()));
        Neodymium.getData().put("neodymium.ai.visualRca.enabled", "false");
        Neodymium.getData().put("random", String.valueOf(System.currentTimeMillis()));

        AiConfiguration.resetInstance();
    }

    /**
     * Live recording mode execution across assigned datasets in the playbook.
     */
    @Order(1)
    @AiMode(ExecutionMode.FORCE_RECORDING)
    @AiPlaybook("verla/RegisterTest.yaml")
    public void liveAllDataSets()
    {
    }

    /**
     * Strict replay mode execution across assigned datasets in the playbook.
     */
    @Order(2)
    @AiMode(ExecutionMode.REPLAY_STRICT)
    @AiPlaybook(value = "verla/RegisterTest.yaml", recordingMethod = "liveAllDataSets")
    public void replayAllDataSets()
    {
    }
}
