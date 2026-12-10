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
package org.neodymium.ai.client;

import java.util.Objects;
import java.util.function.Function;
import org.neodymium.ai.config.AiConfiguration;

/**
 * Factory class for instantiating {@link LlmProvider} instances directly based on configuration settings.
 *
 * @author AI-generated: Gemini 4 Carbon
 * @author Xceptance GmbH 2026
 */
public final class LlmProviderFactory
{
    private LlmProviderFactory()
    {
    }

    /**
     * Creates an {@link LlmProvider} instance for a specific role based on the configuration.
     *
     * @param role the execution role (e.g., "global", "execution", "vision", "verification", "linter")
     * @param config the configuration provider
     * @return the instantiated provider
     * @throws IllegalStateException if provider is not configured, unsupported, or cannot be instantiated
     */
    public static LlmProvider createProvider(final String role, final AiConfiguration config)
    {
        if (config == null)
        {
            throw new IllegalStateException("AiConfiguration must not be null.");
        }

        final String providerType = config.getProvider(role);
        if (providerType == null || providerType.isBlank())
        {
            throw new IllegalStateException(String.format(
                "LLM provider is not configured for role '%s'. "
                + "Please set 'neodymium.ai.%s.provider' or 'neodymium.ai.provider' "
                + "(supported providers: 'gemini', 'openai', 'mock').",
                role, role
            ));
        }

        final String normalized = LangChain4jLlmSupport.canonicalizeProvider(providerType);
        try
        {
            return switch (normalized)
            {
                case LangChain4jLlmSupport.PROVIDER_GEMINI -> new GeminiLlmProvider(config, role);
                case LangChain4jLlmSupport.PROVIDER_OPENAI -> new OpenAiLlmProvider(config, role);
                case LangChain4jLlmSupport.PROVIDER_MOCK -> new MockLlmProvider();
                default -> throw new IllegalStateException(String.format(
                    "Unsupported LLM provider '%s' configured for role '%s'. "
                    + "Supported providers are: 'gemini', 'openai' (or 'openai-compatible'), 'mock'.",
                    providerType.trim(), role
                ));
            };
        }
        catch (final IllegalStateException e)
        {
            throw e;
        }
        catch (final RuntimeException e)
        {
            throw new IllegalStateException(String.format(
                "Failed to instantiate LLM provider '%s' (role '%s'): %s",
                providerType.trim(), role, e.getMessage()
            ), e);
        }
    }

    /**
     * Checks whether valid credentials (or keyless configuration) exist for the provider configured on {@code role},
     * using the exact same provider-isolated resolution contract as {@link #createProvider(String, AiConfiguration)}.
     *
     * @param role the execution role (e.g., {@code "execution"}, {@code "global"})
     * @param config active AI configuration
     * @param envLookup environment variable lookup function
     * @return {@code true} if the resolved provider is ready to authenticate (or requires no key)
     */
    public static boolean hasConfiguredCredentials(
        final String role,
        final AiConfiguration config,
        final Function<String, String> envLookup
    )
    {
        if (config == null)
        {
            return false;
        }
        final Function<String, String> effectiveEnv = Objects.requireNonNull(envLookup, "envLookup must not be null");
        final String canonical = LangChain4jLlmSupport.canonicalizeProvider(config.getProvider(role));
        if (canonical == null)
        {
            return false;
        }
        return switch (canonical)
        {
            case LangChain4jLlmSupport.PROVIDER_MOCK -> true;
            case LangChain4jLlmSupport.PROVIDER_GEMINI ->
                LangChain4jLlmSupport.resolveApiKey(config, role, canonical, null, effectiveEnv) != null;
            case LangChain4jLlmSupport.PROVIDER_OPENAI ->
            {
                if (!LangChain4jLlmSupport.isOpenAiApiKeyRequired(config, role))
                {
                    yield true;
                }
                final String baseUrl = LangChain4jLlmSupport.resolveOpenAiBaseUrl(config, role);
                yield LangChain4jLlmSupport.resolveApiKey(config, role, canonical, baseUrl, effectiveEnv) != null;
            }
            default -> false;
        };
    }
}
