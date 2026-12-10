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

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.config.ExecutionMode;

/**
 * Thread-safe registry that maps LLM capabilities to their corresponding
 * provider instances, supporting dynamic capability routing and fallback resolution.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public final class LlmRegistry
{
    /**
     * Map storing registered providers indexed by capability.
     */
    private final Map<LlmCapability, LlmProvider> providers = new ConcurrentHashMap<>();

    /**
     * The designated default provider to fall back on.
     */
    private volatile LlmProvider defaultProvider;

    /**
     * Monitor object synchronizing deferred lazy bootstrap initialization.
     */
    private final Object bootstrapLock = new Object();

    /**
     * Configuration retained for lazy provider bootstrapping when initialized via {@link #bootstrapLazy}.
     */
    private volatile AiConfiguration deferredConfig;

    /**
     * Constructs a default LlmRegistry.
     */
    public LlmRegistry()
    {
    }

    /**
     * Registers a provider instance for a specific capability.
     *
     * @param capability the capability target
     * @param provider the provider to associate with the capability
     */
    public void registerProvider(final LlmCapability capability, final LlmProvider provider)
    {
        if (capability != null && provider != null)
        {
            this.providers.put(capability, provider);
        }
    }

    /**
     * Registers all capabilities supported by a provider.
     *
     * @param provider the provider to register
     */
    public void registerProvider(final LlmProvider provider)
    {
        if (provider != null)
        {
            for (final LlmCapability capability : provider.getCapabilities())
            {
                this.providers.put(capability, provider);
            }
        }
    }

    /**
     * Sets the default provider to fall back to when no specialized provider is registered.
     *
     * @param provider the fallback provider instance
     */
    public void setDefaultProvider(final LlmProvider provider)
    {
        synchronized (this.bootstrapLock)
        {
            this.defaultProvider = provider;
            this.deferredConfig = null;
        }
    }


    /**
     * Retrieves the default fallback provider without triggering deferred lazy bootstrap.
     *
     * @return the default provider instance, or null if none is configured or not yet lazily initialized
     */
    public LlmProvider getDefaultProvider()
    {
        return this.defaultProvider;
    }

    /**
     * Checks whether this registry holds a deferred configuration awaiting lazy provider bootstrap.
     *
     * @return {@code true} if lazy bootstrap is still pending, {@code false} otherwise
     */
    public boolean hasPendingBootstrap()
    {
        return this.deferredConfig != null && this.defaultProvider == null;
    }

    /**
     * Resolves the active provider dynamically for a required capability.
     * Falls back to the default provider if no specialized matching provider is found.
     * Triggers deferred lazy bootstrapping on first lookup if initialized via {@link #bootstrapLazy}.
     *
     * @param requiredCapability the capability required by the caller
     * @return the resolved LlmProvider instance
     * @throws IllegalStateException if no provider matches the capability and no default is configured
     */
    public LlmProvider getProvider(final LlmCapability requiredCapability)
    {
        final boolean wasPending = this.deferredConfig != null;
        if (requiredCapability != null)
        {
            final LlmProvider provider = this.providers.get(requiredCapability);
            if (provider != null)
            {
                return provider;
            }
        }

        if (wasPending)
        {
            if (this.defaultProvider == null && this.deferredConfig != null)
            {
                ensureBootstrapped();
            }
            if (requiredCapability != null)
            {
                final LlmProvider bootstrappedProvider = this.providers.get(requiredCapability);
                if (bootstrappedProvider != null)
                {
                    return bootstrappedProvider;
                }
            }
        }

        final LlmProvider fallback = this.defaultProvider;
        if (fallback != null)
        {
            return fallback;
        }

        throw new IllegalStateException("No provider registered for capability " 
            + requiredCapability + " and no default provider set.");
    }

    /**
     * Atomically materializes any deferred provider configuration into a staged registry
     * before merging into this instance so failed bootstraps never leave partial state.
     */
    private void ensureBootstrapped()
    {
        synchronized (this.bootstrapLock)
        {
            final AiConfiguration currentCfg = this.deferredConfig;
            if (currentCfg == null || this.defaultProvider != null)
            {
                return;
            }
            final LlmRegistry staged = new LlmRegistry();
            bootstrap(staged, currentCfg);
            staged.providers.forEach(this.providers::putIfAbsent);
            this.defaultProvider = staged.defaultProvider;
            this.deferredConfig = null;
        }
    }

    /**
     * Gets all currently registered capabilities.
     *
     * @return the set of registered LlmCapabilities
     */
    public Set<LlmCapability> getRegisteredCapabilities()
    {
        return this.providers.keySet();
    }

    /**
     * Bootstraps the registry based on execution mode. In {@link ExecutionMode#REPLAY_STRICT},
     * provider instantiation is deferred via {@link #bootstrapLazy(LlmRegistry, AiConfiguration)}
     * so offline strict replay requires zero LLM credentials at startup. All other modes bootstrap eagerly.
     *
     * @param registry the registry instance to populate
     * @param config the active configuration loaded from properties files
     * @param executionMode the active execution mode, or {@code null} for eager bootstrap
     */
    public static void bootstrap(final LlmRegistry registry, final AiConfiguration config, final ExecutionMode executionMode)
    {
        if (registry == null || config == null)
        {
            return;
        }
        if (executionMode == ExecutionMode.REPLAY_STRICT)
        {
            bootstrapLazy(registry, config);
        }
        else
        {
            bootstrap(registry, config);
        }
    }

    /**
     * Defers registry provider instantiation until an LLM capability is actually requested via
     * {@link #getProvider(LlmCapability)}.
     *
     * @param registry the registry instance to configure for lazy bootstrap
     * @param config the active configuration loaded from properties files
     */
    public static void bootstrapLazy(final LlmRegistry registry, final AiConfiguration config)
    {
        if (registry != null && config != null)
        {
            synchronized (registry.bootstrapLock)
            {
                registry.deferredConfig = config;
            }
        }
    }

    /**
     * Bootstraps the registry by instantiating role-specific providers based on configuration overrides.
     *
     * @param registry the registry instance to populate
     * @param config the active configuration loaded from properties files
     */
    public static void bootstrap(final LlmRegistry registry, final AiConfiguration config)
    {
        if (registry != null && config != null)
        {
            synchronized (registry.bootstrapLock)
            {
                registry.deferredConfig = null;
            }
            // 1. Resolve and register the global fallback default provider
            final LlmProvider defaultProvider = LlmProviderFactory.createProvider("global", config);
            registry.setDefaultProvider(defaultProvider);

            // 2. Resolve and register capability-specific providers dynamically
            for (final LlmCapability capability : LlmCapability.values())
            {
                String roleKey = capability.name().toLowerCase();

                // Allow "visual" as an alias for "vision"
                if (capability == LlmCapability.VISION)
                {
                    final boolean hasVisualConfig = config.getProperty("neodymium.ai.visual.provider", null) != null
                        || config.getProperty("neodymium.ai.visual.model", null) != null
                        || config.getProperty("neodymium.ai.visual.apiKey", null) != null;
                    if (hasVisualConfig)
                    {
                        roleKey = "visual";
                    }
                }

                final boolean hasOverride = config.getProperty("neodymium.ai." + roleKey + ".provider", null) != null
                    || config.getProperty("neodymium.ai." + roleKey + ".model", null) != null
                    || config.getProperty("neodymium.ai." + roleKey + ".apiKey", null) != null;

                if (hasOverride)
                {
                    final LlmProvider capabilityProvider = LlmProviderFactory.createProvider(roleKey, config);
                    registry.registerProvider(capability, capabilityProvider);
                }
            }

            // 3. Resolve and register legacy role-specific providers: "execution", "vision", "audit"
            final String[] roles = {"execution", "vision", "audit"};
            for (final String role : roles)
            {
                final boolean hasOverride = config.getProperty("neodymium.ai." + role + ".provider", null) != null
                    || config.getProperty("neodymium.ai." + role + ".model", null) != null
                    || config.getProperty("neodymium.ai." + role + ".apiKey", null) != null;

                if (hasOverride)
                {
                    final LlmProvider roleProvider = LlmProviderFactory.createProvider(role, config);
                    for (final LlmCapability capability : roleProvider.getCapabilities())
                    {
                        // Fall back to legacy role only if not explicitly overridden by a capability-specific config
                        if (registry.getProvider(capability) == defaultProvider)
                        {
                            registry.registerProvider(capability, roleProvider);
                        }
                    }
                }
            }
        }
    }
}
