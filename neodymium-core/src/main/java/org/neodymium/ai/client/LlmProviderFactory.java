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

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.Locale;
import org.neodymium.ai.config.AiConfiguration;

/**
 * Factory class for instantiating {@link LlmProvider} instances based on configuration settings.
 *
 * @author AI-generated: Gemini 3.8 Flash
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
     * @param role the execution role (e.g., "execution", "vision", "audit")
     * @param config the configuration provider
     * @return the instantiated provider
     * @throws IllegalStateException if provider is not configured, unknown, or cannot be instantiated
     */
    public static LlmProvider createProvider(final String role, final AiConfiguration config)
    {
        final String providerType = config.getProvider(role);
        if (providerType == null || providerType.isBlank())
        {
            throw new IllegalStateException(String.format(
                "LLM provider is not configured for role '%s'. "
                + "Please set 'neodymium.ai.%s.provider' or 'neodymium.ai.provider' "
                + "(e.g. 'gemini', 'openai', 'mistral', 'vertexaillama', 'mock').",
                role, role
            ));
        }

        final String defaultClass = switch (providerType.trim().toLowerCase())
        {
            case "gemini" -> "org.neodymium.ai.client.GeminiLlmProvider";
            case "openai" -> "org.neodymium.ai.client.OpenAiLlmProvider";
            case "mistral" -> "org.neodymium.ai.client.MistralLlmProvider";
            case "vertexaillama", "vertexai", "vertex", "llama" -> "org.neodymium.ai.client.VertexAiLlamaProvider";
            case "mock" -> "org.neodymium.ai.client.MockLlmProvider";
            default -> null;
        };

        final String className = config.getProperty("neodymium.ai.provider." + providerType.trim() + ".class", defaultClass);
        if (className == null || className.isBlank())
        {
            throw new IllegalStateException(String.format(
                "Unknown LLM provider '%s' configured for role '%s'. "
                + "No provider class is configured for 'neodymium.ai.provider.%s.class'. "
                + "Please configure 'neodymium.ai.provider.%s.class' with a fully qualified class name implementing %s, "
                + "or use one of the standard providers ('gemini', 'openai', 'mistral', 'vertexaillama', 'mock').",
                providerType, role, providerType, providerType, LlmProvider.class.getName()
            ));
        }

        try
        {
            final Class<?> clazz = Class.forName(className.trim());
            if (!LlmProvider.class.isAssignableFrom(clazz))
            {
                throw new IllegalStateException(String.format(
                    "Configured provider class '%s' for provider '%s' (role '%s') does not implement %s.",
                    className, providerType, role, LlmProvider.class.getName()
                ));
            }
            final Constructor<?> roleConstructor = findRoleConstructor(clazz);
            if (roleConstructor != null)
            {
                roleConstructor.setAccessible(true);
                return (LlmProvider) roleConstructor.newInstance(role, config);
            }
            final Constructor<?> constructor = clazz.getDeclaredConstructor();
            constructor.setAccessible(true);
            return (LlmProvider) constructor.newInstance();
        }
        catch (final ClassNotFoundException e)
        {
            throw new IllegalStateException(String.format(
                "LLM provider class '%s' for provider '%s' (role '%s') was not found on the classpath. "
                + "Please verify that the class name is correct and the dependency is included in your project.",
                className, providerType, role
            ), e);
        }
        catch (final NoSuchMethodException e)
        {
            throw new IllegalStateException(String.format(
                "LLM provider class '%s' for provider '%s' (role '%s') does not provide a public no-arguments constructor.",
                className, providerType, role
            ), e);
        }
        catch (final Exception e)
        {
            final Throwable cause = (e instanceof InvocationTargetException && e.getCause() != null)
                ? e.getCause()
                : e;
            throw new IllegalStateException(String.format(
                "Failed to instantiate LLM provider class '%s' for provider '%s' (role '%s'): %s",
                className, providerType, role, cause.getMessage()
            ), cause);
        }
    }

    private static Constructor<?> findRoleConstructor(final Class<?> clazz)
    {
        try
        {
            return clazz.getDeclaredConstructor(String.class, AiConfiguration.class);
        }
        catch (final NoSuchMethodException e)
        {
            return null;
        }
    }

    static String canonicalProviderKey(final String rawProvider)
    {
        if (rawProvider == null || rawProvider.isBlank())
        {
            return "gemini";
        }
        final String normalized = rawProvider.trim().toLowerCase(Locale.ROOT);
        return switch (normalized)
        {
            case "vertexaillama", "vertexai", "vertex", "llama" -> "vertex";
            default -> normalized;
        };
    }

    private static boolean isSpecificNonGlobalRole(final String role, final String providerKey)
    {
        return role != null
            && !role.isBlank()
            && !"global".equalsIgnoreCase(role)
            && !providerKey.equalsIgnoreCase(role);
    }

    private static String firstNonBlankProperty(final AiConfiguration config, final List<String> keys)
    {
        for (final String key : keys)
        {
            final String val = config.getProperty(key, null);
            if (val != null && !val.isBlank())
            {
                return val.trim();
            }
        }
        return null;
    }

    /**
     * Resolves an API key for a role-bound provider, honoring role overrides, provider settings,
     * optional global fallback, and environment variable fallback while preserving explicit blank
     * JVM system properties used to mask environment variables in tests.
     */
    static String resolveRoleApiKey(
        final String role,
        final AiConfiguration config,
        final String providerKey,
        final String envVarName,
        final boolean allowGlobalFallback
    )
    {
        final AiConfiguration effectiveConfig = config != null ? config : AiConfiguration.getInstance();
        final boolean specificRole = isSpecificNonGlobalRole(role, providerKey);

        if (specificRole)
        {
            final String roleKey = firstNonBlankProperty(effectiveConfig, List.of(
                "neodymium.ai.llm." + role + ".apiKey",
                "neodymium.ai." + role + ".apiKey"
            ));
            if (roleKey != null)
            {
                return roleKey;
            }
        }

        final String providerPropKey = "neodymium.ai." + providerKey + ".apiKey";
        final String providerVal = effectiveConfig.getProperty(providerPropKey, null);
        if (providerVal != null)
        {
            if (!providerVal.isBlank())
            {
                return providerVal.trim();
            }
            if (System.getProperty(providerPropKey) != null)
            {
                return "";
            }
        }

        final String globalProvider = canonicalProviderKey(effectiveConfig.getProvider("global"));
        final String canonicalSelf = canonicalProviderKey(providerKey);
        if (allowGlobalFallback && (!specificRole || canonicalSelf.equals(globalProvider)))
        {
            final String globalVal = effectiveConfig.getProperty("neodymium.ai.apiKey", null);
            if (globalVal != null)
            {
                if (!globalVal.isBlank())
                {
                    return globalVal.trim();
                }
                if (System.getProperty("neodymium.ai.apiKey") != null)
                {
                    return "";
                }
            }
        }

        return envVarName != null ? System.getenv(envVarName) : null;
    }

    /**
     * Resolves a model identifier for a role-bound provider, honoring role overrides, provider
     * settings, optional global fallback, and the provider default model.
     */
    static String resolveRoleModel(
        final String role,
        final AiConfiguration config,
        final String providerKey,
        final String defaultModel,
        final boolean allowGlobalFallback
    )
    {
        final AiConfiguration effectiveConfig = config != null ? config : AiConfiguration.getInstance();
        final boolean specificRole = isSpecificNonGlobalRole(role, providerKey);

        if (specificRole)
        {
            final String roleModel = firstNonBlankProperty(effectiveConfig, List.of(
                "neodymium.ai.llm." + role + ".model",
                "neodymium.ai." + role + ".model"
            ));
            if (roleModel != null)
            {
                return roleModel;
            }
        }

        final String providerModel = firstNonBlankProperty(effectiveConfig, List.of("neodymium.ai." + providerKey + ".model"));
        if (providerModel != null)
        {
            return providerModel;
        }

        final String globalProvider = canonicalProviderKey(effectiveConfig.getProvider("global"));
        final String canonicalSelf = canonicalProviderKey(providerKey);
        if (allowGlobalFallback && (!specificRole || canonicalSelf.equals(globalProvider)))
        {
            final String globalModel = firstNonBlankProperty(effectiveConfig, List.of("neodymium.ai.model"));
            if (globalModel != null)
            {
                return globalModel;
            }
        }

        return defaultModel;
    }
}
