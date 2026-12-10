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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.config.AiConfiguration;

/**
 * TDD test suite verifying LLM client models, registry capability-routing,
 * configuration hierarchy, and provider bootstrapping.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public final class LlmClientAndRegistryTest
{
    /**
     * Constructs a default test instance.
     */
    public LlmClientAndRegistryTest()
    {
    }

    /**
     * Verifies that the LlmRequest performs defensive copies of attachment lists.
     */
    @Test
    public void testLlmRequestImmutability()
    {
        final List<SutAttachment> mutableList = new ArrayList<>();
        mutableList.add(new SutAttachment("image/png", "path/1.png", null));

        final LlmRequest request = new LlmRequest(
            "system-prompt",
            "user-prompt",
            mutableList,
            ResponseSchema.TEXT,
            0.0,
            60
        );

        // Modifying the original list must not affect the request's internal list
        mutableList.add(new SutAttachment("image/png", "path/2.png", null));

        assertEquals(1, request.attachments().size());
        assertEquals("path/1.png", request.attachments().get(0).filePath());
    }

    /**
     * Verifies that LlmRegistry correctly resolves capability providers or falls back to defaults.
     */
    @Test
    public void testLlmRegistryResolution()
    {
        final LlmRegistry registry = new LlmRegistry();

        final LlmProvider textProvider = new MockLlmProvider(Set.of(LlmCapability.TEXT_ONLY));
        final LlmProvider visionProvider = new MockLlmProvider(Set.of(LlmCapability.VISION));
        final LlmProvider fallbackProvider = new MockLlmProvider(Set.of(LlmCapability.TEXT_ONLY));

        registry.registerProvider(LlmCapability.TEXT_ONLY, textProvider);
        registry.registerProvider(LlmCapability.VISION, visionProvider);
        registry.setDefaultProvider(fallbackProvider);

        // 1. Specialized lookup
        assertEquals(textProvider, registry.getProvider(LlmCapability.TEXT_ONLY));
        assertEquals(visionProvider, registry.getProvider(LlmCapability.VISION));

        // 2. Fallback lookup (routing LINTER to default fallback provider)
        assertEquals(fallbackProvider, registry.getProvider(LlmCapability.LINTER));

        // 3. Exception if fallback is removed and no provider matches
        registry.setDefaultProvider(null);
        assertThrows(IllegalStateException.class, () -> {
            registry.getProvider(LlmCapability.LINTER);
        });
    }

    /**
     * Verifies that MockLlmProvider enqueues and dequeues canned responses in FIFO order.
     *
     * @throws IOException if chat execution fails
     */
    @Test
    public void testMockLlmProviderQueue() throws IOException
    {
        final MockLlmProvider mock = new MockLlmProvider();
        final TokenUsage usage = new TokenUsage(10, 20, 30);
        
        final LlmResponse response1 = new LlmResponse("Response One", usage, "mock-model");
        final LlmResponse response2 = new LlmResponse("Response Two", usage, "mock-model");

        mock.addResponse(response1);
        mock.addResponse(response2);

        final LlmRequest request = new LlmRequest("sys", "user", List.of(), ResponseSchema.TEXT, 0.0, 30);

        assertEquals("Response One", mock.chat(request).content());
        assertEquals("Response Two", mock.chat(request).content());
        
        // Assert that calling chat when queue is empty throws IOException
        assertThrows(IOException.class, () -> {
            mock.chat(request);
        });
    }

    /**
     * Verifies that AiConfiguration correctly loads defaults and overlays role-specific overrides.
     */
    @Test
    public void testAiConfigurationHierarchy()
    {
        try
        {
            // Inject system properties for override testing
            System.setProperty("neodymium.ai.model", "global-model");
            System.setProperty("neodymium.ai.vision.model", "vision-model");
            System.setProperty("neodymium.ai.vision.temperature", "0.7");
            System.setProperty("neodymium.ai.verification.provider", "mock");

            AiConfiguration.resetInstance();
            final AiConfiguration config = AiConfiguration.getInstance();

            // 1. Check global default
            assertEquals("global-model", config.getProperty("neodymium.ai.model", "fallback"));
            assertEquals(180, config.getTimeoutSeconds("execution"));

            // 2. Check role specific model overrides
            assertEquals("vision-model", config.getModel("vision"));
            assertEquals("global-model", config.getModel("execution")); // falls back to global

            // 3. Check role specific double overrides
            assertEquals(0.7, config.getTemperature("vision"));
            assertEquals(0.0, config.getTemperature("execution")); // falls back to default 0.0

            // 4. Check role specific provider overrides
            assertEquals("mock", config.getProvider("verification"));
            assertEquals("gemini", config.getProvider("vision")); // falls back to global default
        }
        finally
        {
            System.clearProperty("neodymium.ai.gemini.model");
            System.clearProperty("neodymium.ai.model");
            System.clearProperty("neodymium.ai.vision.model");
            System.clearProperty("neodymium.ai.vision.temperature");
            System.clearProperty("neodymium.ai.verification.provider");
            AiConfiguration.resetInstance();
        }
    }

    /**
     * Verifies that registry bootstrapping instantiates role providers correctly.
     */
    @Test
    public void testLlmRegistryBootstrapping()
    {
        try
        {
            System.setProperty("neodymium.ai.provider", "mock");
            System.setProperty("neodymium.ai.vision.provider", "mock");

            AiConfiguration.resetInstance();
            final AiConfiguration config = AiConfiguration.getInstance();
            final LlmRegistry registry = new LlmRegistry();

            LlmRegistry.bootstrap(registry, config);

            assertNotNull(registry.getDefaultProvider());
            assertTrue(registry.getDefaultProvider() instanceof MockLlmProvider);
            assertNotNull(registry.getProvider(LlmCapability.VISION));
        }
        finally
        {
            System.clearProperty("neodymium.ai.provider");
            System.clearProperty("neodymium.ai.vision.provider");
            AiConfiguration.resetInstance();
        }
    }

    /**
     * Verifies that bootstrapping correctly instantiates capability-specific overrides.
     */
    @Test
    public void testCapabilitySpecificBootstrapOverrides()
    {
        try
        {
            System.setProperty("neodymium.ai.provider", "mock");
            System.setProperty("neodymium.ai.verification.provider", "mock");
            System.setProperty("neodymium.ai.verification.model", "gemini-2.5-pro");

            AiConfiguration.resetInstance();
            final AiConfiguration config = AiConfiguration.getInstance();
            final LlmRegistry registry = new LlmRegistry();

            LlmRegistry.bootstrap(registry, config);

            assertNotNull(registry.getDefaultProvider());
            assertNotNull(registry.getProvider(LlmCapability.VERIFICATION));
            assertTrue(registry.getRegisteredCapabilities().contains(LlmCapability.VERIFICATION));
        }
        finally
        {
            System.clearProperty("neodymium.ai.provider");
            System.clearProperty("neodymium.ai.verification.provider");
            System.clearProperty("neodymium.ai.verification.model");
            AiConfiguration.resetInstance();
        }
    }

    /**
     * Verifies direct type-safe provider instantiation in LlmProviderFactory and fail-fast rejection
     * of removed legacy or unknown provider names.
     */
    @Test
    public void testLlmProviderFactoryDirectResolutionAndLegacyRejection()
    {
        try
        {
            System.setProperty("neodymium.ai.gemini.apiKey", "test-gemini-key");
            System.setProperty("neodymium.ai.openai.apiKey", "test-openai-key");

            System.setProperty("neodymium.ai.provider", "gemini");
            AiConfiguration.resetInstance();
            assertTrue(LlmProviderFactory.createProvider("global", AiConfiguration.getInstance()) instanceof GeminiLlmProvider);

            System.setProperty("neodymium.ai.provider", "openai");
            AiConfiguration.resetInstance();
            assertTrue(LlmProviderFactory.createProvider("global", AiConfiguration.getInstance()) instanceof OpenAiLlmProvider);

            System.setProperty("neodymium.ai.provider", "openai-compatible");
            AiConfiguration.resetInstance();
            assertTrue(LlmProviderFactory.createProvider("global", AiConfiguration.getInstance()) instanceof OpenAiLlmProvider);

            System.setProperty("neodymium.ai.provider", "mock");
            AiConfiguration.resetInstance();
            assertTrue(LlmProviderFactory.createProvider("global", AiConfiguration.getInstance()) instanceof MockLlmProvider);

            for (final String removedOrUnknown : List.of("mistral", "vertexaillama", "vertex", "llama", "unknown-vendor", "   "))
            {
                System.setProperty("neodymium.ai.provider", removedOrUnknown);
                AiConfiguration.resetInstance();
                assertThrows(IllegalStateException.class,
                    () -> LlmProviderFactory.createProvider("global", AiConfiguration.getInstance()),
                    "Expected IllegalStateException for unsupported provider: " + removedOrUnknown);
            }
        }
        finally
        {
            System.clearProperty("neodymium.ai.provider");
            System.clearProperty("neodymium.ai.gemini.apiKey");
            System.clearProperty("neodymium.ai.openai.apiKey");
            AiConfiguration.resetInstance();
        }
    }

    /**
     * Verifies mixed-vendor registry bootstrapping where text execution runs against a text-only
     * OpenAI-compatible endpoint while VISION routes to native Gemini.
     */
    @Test
    public void testMixedVendorRoleScopedBootstrap()
    {
        try
        {
            System.setProperty("neodymium.ai.provider", "openai");
            System.setProperty("neodymium.ai.openai.baseUrl", "http://hetzner-vllm.internal:8000/v1");
            System.setProperty("neodymium.ai.openai.model", "gpm-text");
            System.setProperty("neodymium.ai.openai.apiKeyRequired", "false");
            System.setProperty("neodymium.ai.openai.vision", "false");
            System.setProperty("neodymium.ai.vision.provider", "gemini");
            System.setProperty("neodymium.ai.vision.model", "gemini-3.8-flash");
            System.setProperty("neodymium.ai.vision.apiKey", "gemini-vision-key");

            AiConfiguration.resetInstance();
            final LlmRegistry registry = new LlmRegistry();
            LlmRegistry.bootstrap(registry, AiConfiguration.getInstance());

            final LlmProvider textProvider = registry.getProvider(LlmCapability.TEXT_ONLY);
            final LlmProvider visionProvider = registry.getProvider(LlmCapability.VISION);

            assertTrue(textProvider instanceof OpenAiLlmProvider);
            assertEquals("gpm-text", ((OpenAiLlmProvider) textProvider).getResolvedModelName());
            assertTrue(visionProvider instanceof GeminiLlmProvider);

            // Role-only tuning override (e.g. linter.reasoningEffort without repeating linter.provider)
            // must instantiate a dedicated role-scoped provider rather than falling back to defaultProvider
            System.setProperty("neodymium.ai.linter.reasoningEffort", "HIGH");
            AiConfiguration.resetInstance();
            final LlmRegistry tunedRegistry = new LlmRegistry();
            LlmRegistry.bootstrap(tunedRegistry, AiConfiguration.getInstance());
            assertTrue(tunedRegistry.getRegisteredCapabilities().contains(LlmCapability.LINTER),
                "Role-scoped reasoningEffort override must register a dedicated LINTER provider.");

            // Execution role overrides must scope strictly to agent execution capabilities (TEXT_ONLY / VISION)
            // and NOT spill onto VERIFICATION or LINTER when global credentials are present
            System.clearProperty("neodymium.ai.linter.reasoningEffort");
            System.clearProperty("neodymium.ai.vision.provider");
            System.clearProperty("neodymium.ai.vision.model");
            System.clearProperty("neodymium.ai.vision.apiKey");
            System.clearProperty("neodymium.ai.openai.vision");
            System.setProperty("neodymium.ai.execution.maxOutputTokens", "4096");
            AiConfiguration.resetInstance();
            final LlmRegistry execTunedRegistry = new LlmRegistry();
            LlmRegistry.bootstrap(execTunedRegistry, AiConfiguration.getInstance());
            assertNotSame(
                execTunedRegistry.getDefaultProvider(),
                execTunedRegistry.getProvider(LlmCapability.TEXT_ONLY),
                "Execution override must register dedicated provider for TEXT_ONLY"
            );
            assertSame(
                execTunedRegistry.getDefaultProvider(),
                execTunedRegistry.getProvider(LlmCapability.VERIFICATION),
                "Execution override must not overwrite VERIFICATION capability when global defaultProvider is configured"
            );
            assertFalse(execTunedRegistry.getRegisteredCapabilities().contains(LlmCapability.LINTER));

            // AiConfiguration.aiModel() must resolve provider-scoped OpenAI model rather than leaking global gemini-*
            System.setProperty("neodymium.ai.model", "gemini-3.8-flash");
            AiConfiguration.resetInstance();
            assertEquals("gpm-text", AiConfiguration.getInstance().aiModel(),
                "aiModel() must honor neodymium.ai.openai.model when OpenAI provider is active.");

            System.clearProperty("neodymium.ai.openai.model");
            AiConfiguration.resetInstance();
            assertEquals("gpt-4o", AiConfiguration.getInstance().aiModel(),
                "aiModel() must guard against leaking gemini-* model defaults onto non-Google OpenAI endpoints.");

            // "google" provider alias must canonicalize to "gemini" consistently in AiConfiguration.getModel()
            System.setProperty("neodymium.ai.provider", "google");
            System.setProperty("neodymium.ai.gemini.model", "gemini-2.5-pro");
            AiConfiguration.resetInstance();
            assertEquals("gemini-2.5-pro", AiConfiguration.getInstance().aiModel(),
                "google provider alias must resolve neodymium.ai.gemini.model.");
            System.clearProperty("neodymium.ai.gemini.model");
            System.setProperty("neodymium.ai.provider", "openai");

            // includeThoughts role override must trigger dedicated role provider while blank role values are ignored
            System.clearProperty("neodymium.ai.execution.maxOutputTokens");
            System.setProperty("neodymium.ai.linter.includeThoughts", "true");
            System.setProperty("neodymium.ai.vision.provider", "   ");
            AiConfiguration.resetInstance();
            final LlmRegistry blankAndThoughtsRegistry = new LlmRegistry();
            LlmRegistry.bootstrap(blankAndThoughtsRegistry, AiConfiguration.getInstance());
            assertTrue(blankAndThoughtsRegistry.getRegisteredCapabilities().contains(LlmCapability.LINTER));
            assertFalse(blankAndThoughtsRegistry.getRegisteredCapabilities().contains(LlmCapability.VISION),
                "Blank neodymium.ai.vision.provider must be ignored rather than triggering a broken role override.");
        }
        finally
        {
            System.clearProperty("neodymium.ai.gemini.model");
            System.clearProperty("neodymium.ai.model");
            System.clearProperty("neodymium.ai.linter.includeThoughts");
            System.clearProperty("neodymium.ai.execution.maxOutputTokens");
            System.clearProperty("neodymium.ai.linter.reasoningEffort");
            System.clearProperty("neodymium.ai.provider");
            System.clearProperty("neodymium.ai.openai.baseUrl");
            System.clearProperty("neodymium.ai.openai.model");
            System.clearProperty("neodymium.ai.openai.apiKeyRequired");
            System.clearProperty("neodymium.ai.openai.vision");
            System.clearProperty("neodymium.ai.vision.provider");
            System.clearProperty("neodymium.ai.vision.model");
            System.clearProperty("neodymium.ai.vision.apiKey");
            AiConfiguration.resetInstance();
        }
    }
}
