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

import org.neodymium.ai.client.LlmRegistry;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.event.ExecutionEventBus;
import org.neodymium.ai.executor.selenide.SelenideTargetExecutor;
import org.neodymium.ai.model.SessionData;

/**
 * Package-private {@link AiSession} implementation tailored for browser automation
 * backed by {@link SelenideTargetExecutor}.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
class SelenideBrowserSession extends AiSession
{
    /**
     * Constructs a SelenideBrowserSession with default session data.
     *
     * @param executionMode the mode governing session execution
     */
    SelenideBrowserSession(final ExecutionMode executionMode)
    {
        this(executionMode, new SessionData());
    }

    /**
     * Constructs a SelenideBrowserSession with custom session data and mode.
     *
     * @param executionMode the mode governing session execution
     * @param sessionData the session variables mapping
     */
    SelenideBrowserSession(final ExecutionMode executionMode, final SessionData sessionData)
    {
        this(
            sessionData,
            createLlmRegistry(executionMode),
            new ExecutionEventBus(),
            new SelenideTargetExecutor(),
            executionMode
        );
    }

    private SelenideBrowserSession(
        final SessionData sessionData,
        final LlmRegistry llmRegistry,
        final ExecutionEventBus eventBus,
        final SelenideTargetExecutor targetExecutor,
        final ExecutionMode executionMode
    )
    {
        super(sessionData, llmRegistry, eventBus, targetExecutor, executionMode);
        targetExecutor.setExecutionContext(getExecutionContext());
    }

    private static LlmRegistry createLlmRegistry(final ExecutionMode executionMode)
    {
        final LlmRegistry registry = new LlmRegistry();
        final AiConfiguration config = AiConfiguration.getInstance();
        LlmRegistry.bootstrap(registry, config, executionMode);
        return registry;
    }

    @Override
    protected void doClose() throws Exception
    {
        // Cleanup resources bound to target executor if AutoCloseable
        if (getTargetExecutor() instanceof AutoCloseable closeable)
        {
            closeable.close();
        }
    }
}
