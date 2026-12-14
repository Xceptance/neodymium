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
package org.neodymium.ai.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.executor.rest.RestTargetExecutor;
import org.neodymium.ai.pipeline.ExecutionContext;

/**
 * Unit tests for {@link RestApiSession}.
 * Validates REST API session initialization and lifecycle.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public class RestApiSessionTest
{
    private static final List<String> MANAGED_PROPERTIES = List.of(
        "neodymium.ai.provider",
        "neodymium.ai.gemini.apiKey",
        "neodymium.ai.apiKey",
        "neodymium.ai.global.provider",
        "neodymium.ai.global.apiKey"
    );

    private final Map<String, String> savedProperties = new HashMap<>();

    @BeforeEach
    public void snapshotProperties()
    {
        this.savedProperties.clear();
        for (final String key : MANAGED_PROPERTIES)
        {
            this.savedProperties.put(key, System.getProperty(key));
        }
    }

    @AfterEach
    public void resetConfig()
    {
        for (final Map.Entry<String, String> entry : this.savedProperties.entrySet())
        {
            if (entry.getValue() == null)
            {
                System.clearProperty(entry.getKey());
            }
            else
            {
                System.setProperty(entry.getKey(), entry.getValue());
            }
        }
        ExecutionContext.setActiveContext(null);
        AiConfiguration.resetInstance();
    }

    @Test
    public void testRestApiSessionInitialization() throws Exception
    {
        try (final RestApiSession session = new RestApiSession(ExecutionMode.LLM_ONLY))
        {
            assertNotNull(session.getTargetExecutor(), "Target executor should not be null.");
            assertEquals(RestTargetExecutor.class, session.getTargetExecutor().getClass(), "Target executor should be RestTargetExecutor.");
            assertEquals(ExecutionMode.LLM_ONLY, session.getExecutionMode(), "Execution mode should match.");
        }
    }

    @Test
    public void testReplayStrictSessionsInitializeWithoutApiKey() throws Exception
    {
        System.clearProperty("neodymium.ai.global.provider");
        System.clearProperty("neodymium.ai.global.apiKey");
        System.setProperty("neodymium.ai.provider", "gemini");
        System.setProperty("neodymium.ai.gemini.apiKey", "   ");
        AiConfiguration.resetInstance();

        try (final AiSession restSession = AiSession.rest(ExecutionMode.REPLAY_STRICT);
             final AiSession selenideSession = AiSession.selenide(ExecutionMode.REPLAY_STRICT))
        {
            assertEquals(ExecutionMode.REPLAY_STRICT, restSession.getExecutionMode());
            assertTrue(restSession.getLlmRegistry().hasPendingBootstrap(),
                "RestApiSession in REPLAY_STRICT must defer LLM bootstrap without API key.");
            assertNull(restSession.getLlmRegistry().getDefaultProvider());

            assertEquals(ExecutionMode.REPLAY_STRICT, selenideSession.getExecutionMode());
            assertTrue(selenideSession.getLlmRegistry().hasPendingBootstrap(),
                "SelenideBrowserSession in REPLAY_STRICT must defer LLM bootstrap without API key.");
            assertNull(selenideSession.getLlmRegistry().getDefaultProvider());
        }
    }
}
