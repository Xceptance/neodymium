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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.pipeline.ExecutionContext;

/**
 * Unit tests for {@link LlmRegistry}.
 * Validates provider registration, capability routing, default fallback provider,
 * and clear operations.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public class LlmRegistryTest
{
    private static final List<String> MANAGED_PROPERTIES = List.of(
        "neodymium.ai.provider",
        "neodymium.ai.gemini.apiKey",
        "neodymium.ai.apiKey",
        "neodymium.ai.global.provider",
        "neodymium.ai.global.apiKey",
        "neodymium.ai.vision.provider",
        "neodymium.ai.vision.model",
        "neodymium.ai.vision.apiKey",
        "neodymium.ai.visual.provider",
        "neodymium.ai.visual.model",
        "neodymium.ai.visual.apiKey",
        "neodymium.ai.provider.concurrentvision.class"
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
    public void testRegisterAndRetrieveByCapability()
    {
        final LlmRegistry registry = new LlmRegistry();
        final MockLlmProvider mockProvider = new MockLlmProvider(Set.of(LlmCapability.TEXT_ONLY, LlmCapability.VISION));

        registry.registerProvider(mockProvider);

        final LlmProvider textProvider = registry.getProvider(LlmCapability.TEXT_ONLY);
        final LlmProvider visionProvider = registry.getProvider(LlmCapability.VISION);

        assertNotNull(textProvider, "Provider for TEXT_ONLY capability should not be null.");
        assertNotNull(visionProvider, "Provider for VISION capability should not be null.");
        assertSame(mockProvider, textProvider, "Registered provider should match.");
        assertSame(mockProvider, visionProvider, "Registered provider should match.");
    }

    @Test
    public void testExplicitCapabilityRegistration()
    {
        final LlmRegistry registry = new LlmRegistry();
        final MockLlmProvider mockProvider = new MockLlmProvider();

        registry.registerProvider(LlmCapability.VERIFICATION, mockProvider);

        final LlmProvider verificationProvider = registry.getProvider(LlmCapability.VERIFICATION);
        assertNotNull(verificationProvider, "Provider registered for explicit capability should be returned.");
        assertSame(mockProvider, verificationProvider, "Explicitly registered provider should match.");
    }

    @Test
    public void testDefaultProviderFallback()
    {
        final LlmRegistry registry = new LlmRegistry();
        final MockLlmProvider defaultProvider = new MockLlmProvider();

        registry.setDefaultProvider(defaultProvider);

        assertSame(defaultProvider, registry.getDefaultProvider(), "Default provider should match.");
        final LlmProvider fallbackProvider = registry.getProvider(LlmCapability.LINTER);
        assertSame(defaultProvider, fallbackProvider, "Fallback provider should be used when specific capability is unmapped.");
    }

    @Test
    public void testNullProviderHandling()
    {
        final LlmRegistry registry = new LlmRegistry();

        registry.registerProvider(null, null);
        registry.registerProvider((LlmProvider) null);
        registry.setDefaultProvider(null);

        assertNull(registry.getDefaultProvider(), "Default provider should be null when unset.");
        assertThrows(IllegalStateException.class, () -> registry.getProvider(LlmCapability.TEXT_ONLY), "Unmapped capability without default should throw IllegalStateException.");
    }

    @Test
    public void testBootstrapWithReplayStrictDefersProviderInstantiationWithoutApiKey()
    {
        System.clearProperty("neodymium.ai.global.provider");
        System.clearProperty("neodymium.ai.global.apiKey");
        System.setProperty("neodymium.ai.provider", "gemini");
        System.setProperty("neodymium.ai.gemini.apiKey", "   ");
        AiConfiguration.resetInstance();

        final AiConfiguration config = AiConfiguration.getInstance();
        final LlmRegistry registry = new LlmRegistry();

        LlmRegistry.bootstrap(registry, config, ExecutionMode.REPLAY_STRICT);

        assertTrue(registry.hasPendingBootstrap(), "REPLAY_STRICT bootstrap must remain deferred on startup.");
        assertNull(registry.getDefaultProvider(), "getDefaultProvider() must remain null without eager instantiation.");

        final IllegalStateException firstError = assertThrows(IllegalStateException.class,
            () -> registry.getProvider(LlmCapability.TEXT_ONLY),
            "First on-demand lookup without API key must fail clearly.");
        assertTrue(firstError.getMessage().contains("Gemini API key is missing"),
            "Failure must surface missing API key diagnostics.");
        assertTrue(registry.hasPendingBootstrap(),
            "Failed lazy bootstrap must remain atomic and not poison pending state.");

        final IllegalStateException secondError = assertThrows(IllegalStateException.class,
            () -> registry.getProvider(LlmCapability.VISION),
            "Subsequent on-demand lookups without API key must still fail clearly with the same diagnostic.");
        assertTrue(secondError.getMessage().contains("Gemini API key is missing"));
        assertTrue(registry.hasPendingBootstrap());
    }

    @Test
    public void testBootstrapLazyMaterializesOnDemandWhenProviderSucceeds()
    {
        System.clearProperty("neodymium.ai.global.provider");
        System.clearProperty("neodymium.ai.global.apiKey");
        System.setProperty("neodymium.ai.provider", "mock");
        AiConfiguration.resetInstance();

        final AiConfiguration config = AiConfiguration.getInstance();
        final LlmRegistry registry = new LlmRegistry();

        LlmRegistry.bootstrap(registry, config, ExecutionMode.REPLAY_STRICT);

        assertTrue(registry.hasPendingBootstrap());
        assertNull(registry.getDefaultProvider());

        final LlmProvider provider = registry.getProvider(LlmCapability.TEXT_ONLY);
        assertNotNull(provider);
        assertTrue(provider instanceof MockLlmProvider);
        assertFalse(registry.hasPendingBootstrap(), "Pending bootstrap must clear after successful materialization.");
        assertNotNull(registry.getDefaultProvider());
    }

    @Test
    public void testBootstrapLazyRespectsExplicitRegistrationWithoutBootstrapping()
    {
        System.clearProperty("neodymium.ai.global.provider");
        System.clearProperty("neodymium.ai.global.apiKey");
        System.setProperty("neodymium.ai.provider", "gemini");
        System.setProperty("neodymium.ai.gemini.apiKey", "   ");
        AiConfiguration.resetInstance();

        final LlmRegistry registry = new LlmRegistry();
        final MockLlmProvider explicitProvider = new MockLlmProvider();
        registry.registerProvider(LlmCapability.TEXT_ONLY, explicitProvider);

        LlmRegistry.bootstrapLazy(registry, AiConfiguration.getInstance());

        assertSame(explicitProvider, registry.getProvider(LlmCapability.TEXT_ONLY),
            "Explicitly registered capability provider must resolve without triggering lazy bootstrap.");
        assertTrue(registry.hasPendingBootstrap());
    }

    @Test
    public void testBootstrapEagerForNonStrictModes()
    {
        System.clearProperty("neodymium.ai.global.provider");
        System.clearProperty("neodymium.ai.global.apiKey");
        System.setProperty("neodymium.ai.provider", "gemini");
        System.setProperty("neodymium.ai.gemini.apiKey", "   ");
        AiConfiguration.resetInstance();

        final AiConfiguration config = AiConfiguration.getInstance();

        final IllegalStateException healingEx = assertThrows(IllegalStateException.class,
            () -> LlmRegistry.bootstrap(new LlmRegistry(), config, ExecutionMode.REPLAY_WITH_HEALING));
        assertTrue(healingEx.getMessage().contains("Gemini API key is missing"));

        final IllegalStateException liveEx = assertThrows(IllegalStateException.class,
            () -> LlmRegistry.bootstrap(new LlmRegistry(), config, ExecutionMode.LLM_ONLY));
        assertTrue(liveEx.getMessage().contains("Gemini API key is missing"));
    }

    @Test
    public void testSetDefaultProviderClearsPendingBootstrap()
    {
        System.clearProperty("neodymium.ai.global.provider");
        System.clearProperty("neodymium.ai.global.apiKey");
        System.setProperty("neodymium.ai.provider", "gemini");
        System.setProperty("neodymium.ai.gemini.apiKey", "   ");
        AiConfiguration.resetInstance();

        final AiConfiguration config = AiConfiguration.getInstance();
        final LlmRegistry registry = new LlmRegistry();
        final MockLlmProvider customDefault = new MockLlmProvider();

        LlmRegistry.bootstrapLazy(registry, config);
        assertTrue(registry.hasPendingBootstrap());

        registry.setDefaultProvider(customDefault);
        assertFalse(registry.hasPendingBootstrap(),
            "setDefaultProvider must clear pending lazy bootstrap state.");
        assertSame(customDefault, registry.getProvider(LlmCapability.TEXT_ONLY));

        registry.setDefaultProvider(null);
        assertFalse(registry.hasPendingBootstrap(),
            "Clearing default provider via setDefaultProvider(null) must not resurrect stale lazy config.");
        assertThrows(IllegalStateException.class, () -> registry.getProvider(LlmCapability.TEXT_ONLY));

        final LlmRegistry reverseOrderRegistry = new LlmRegistry();
        reverseOrderRegistry.setDefaultProvider(customDefault);
        LlmRegistry.bootstrapLazy(reverseOrderRegistry, config);
        assertFalse(reverseOrderRegistry.hasPendingBootstrap(),
            "hasPendingBootstrap() must be false when defaultProvider is already set.");
        assertSame(customDefault, reverseOrderRegistry.getProvider(LlmCapability.TEXT_ONLY));
    }

    @Test
    public void testConcurrentLazyBootstrapPublishesCapabilitySpecificProvider() throws Exception
    {
        CountingVisionMockProvider.CONSTRUCTED_COUNT.set(0);
        System.clearProperty("neodymium.ai.global.provider");
        System.clearProperty("neodymium.ai.global.apiKey");
        System.clearProperty("neodymium.ai.vision.provider");
        System.clearProperty("neodymium.ai.vision.model");
        System.clearProperty("neodymium.ai.vision.apiKey");
        System.setProperty("neodymium.ai.provider", "mock");
        System.setProperty("neodymium.ai.visual.provider", "concurrentvision");
        System.setProperty("neodymium.ai.provider.concurrentvision.class", CountingVisionMockProvider.class.getName());
        AiConfiguration.resetInstance();

        final LlmRegistry registry = new LlmRegistry();
        LlmRegistry.bootstrap(registry, AiConfiguration.getInstance(), ExecutionMode.REPLAY_STRICT);

        final int threadCount = 8;
        final CountDownLatch ready = new CountDownLatch(threadCount);
        final CountDownLatch startGate = new CountDownLatch(1);
        final ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        final List<Future<LlmProvider>> futures = new ArrayList<>();

        try
        {
            for (int i = 0; i < threadCount; i++)
            {
                final Callable<LlmProvider> task = () -> {
                    ready.countDown();
                    assertTrue(startGate.await(5, TimeUnit.SECONDS), "Worker threads timed out waiting at start gate.");
                    return registry.getProvider(LlmCapability.VISION);
                };
                futures.add(executor.submit(task));
            }

            assertTrue(ready.await(5, TimeUnit.SECONDS), "Worker threads failed to reach ready latch.");
            startGate.countDown();

            LlmProvider first = null;
            for (final Future<LlmProvider> future : futures)
            {
                final LlmProvider resolved = future.get(10, TimeUnit.SECONDS);
                assertTrue(resolved instanceof CountingVisionMockProvider,
                    "Every concurrent caller must receive the capability-specific VISION provider rather than global fallback.");
                if (first == null)
                {
                    first = resolved;
                }
                else
                {
                    assertSame(first, resolved, "All concurrent callers must observe the same singleton VISION provider.");
                }
            }

            assertEquals(1, CountingVisionMockProvider.CONSTRUCTED_COUNT.get(),
                "Capability-specific provider must be instantiated exactly once under contention.");
            assertFalse(registry.hasPendingBootstrap());
        }
        finally
        {
            executor.shutdownNow();
        }
    }

    /**
     * Test provider counting instantiations for concurrent lazy-bootstrap verification.
     */
    public static final class CountingVisionMockProvider implements LlmProvider
    {
        static final AtomicInteger CONSTRUCTED_COUNT = new AtomicInteger(0);

        /**
         * Public no-arg constructor required by {@link LlmProviderFactory}.
         */
        public CountingVisionMockProvider()
        {
            CONSTRUCTED_COUNT.incrementAndGet();
        }

        @Override
        public LlmResponse chat(final LlmRequest request)
        {
            return new LlmResponse("vision-mock", new TokenUsage(1, 1, 2), "counting-vision-mock");
        }

        @Override
        public Set<LlmCapability> getCapabilities()
        {
            return Set.of(LlmCapability.VISION);
        }
    }

    @Test
    public void testLinterModelAndApiKeyOverridesPropagateToProviders(@TempDir final Path tempDir) throws Exception
    {
        Files.writeString(tempDir.resolve("ai.properties"), """
            neodymium.ai.provider = gemini
            neodymium.ai.apiKey = global-gemini-key
            neodymium.ai.model = gemini-2.5-flash
            neodymium.ai.linter.provider = openai
            neodymium.ai.linter.model = gpt-4o-mini
            neodymium.ai.linter.apiKey = linter-openai-key
            """);

        final AiConfiguration config = new AiConfiguration(tempDir);
        final LlmProvider openaiLinter = LlmProviderFactory.createProvider("linter", config);
        assertTrue(openaiLinter instanceof OpenAiLlmProvider);
        assertEquals("gpt-4o-mini", ((OpenAiLlmProvider) openaiLinter).getModelName());
        assertEquals("linter-openai-key", ((OpenAiLlmProvider) openaiLinter).getApiKey());

        Files.writeString(tempDir.resolve("ai.properties"), """
            neodymium.ai.llm.linter.provider = gemini
            neodymium.ai.llm.linter.model = gemini-2.5-pro
            neodymium.ai.llm.linter.apiKey = linter-gemini-key
            """);
        final AiConfiguration geminiCfg = new AiConfiguration(tempDir);
        final LlmProvider geminiLinter = LlmProviderFactory.createProvider("linter", geminiCfg);
        assertTrue(geminiLinter instanceof GeminiLlmProvider);
        assertEquals("gemini-2.5-pro", ((GeminiLlmProvider) geminiLinter).getModelName());
        assertEquals("linter-gemini-key", ((GeminiLlmProvider) geminiLinter).getApiKey());

        Files.writeString(tempDir.resolve("ai.properties"), """
            neodymium.ai.linter.provider = mistral
            neodymium.ai.linter.model = mistral-small-latest
            neodymium.ai.linter.apiKey = linter-mistral-key
            """);
        final AiConfiguration mistralCfg = new AiConfiguration(tempDir);
        final LlmProvider mistralLinter = LlmProviderFactory.createProvider("linter", mistralCfg);
        assertTrue(mistralLinter instanceof MistralLlmProvider);
        assertEquals("mistral-small-latest", ((MistralLlmProvider) mistralLinter).getModelName());
        assertEquals("linter-mistral-key", ((MistralLlmProvider) mistralLinter).getApiKey());

        Files.writeString(tempDir.resolve("ai.properties"), """
            neodymium.ai.linter.provider = vertex
            neodymium.ai.linter.model = llama-custom
            neodymium.ai.linter.apiKey = linter-vertex-key
            """);
        final AiConfiguration vertexCfg = new AiConfiguration(tempDir);
        final LlmProvider vertexLinter = LlmProviderFactory.createProvider("linter", vertexCfg);
        assertTrue(vertexLinter instanceof VertexAiLlamaProvider);
        assertEquals("llama-custom", ((VertexAiLlamaProvider) vertexLinter).getModelName());
        assertEquals("linter-vertex-key", ((VertexAiLlamaProvider) vertexLinter).getApiKey());
    }

    @Test
    public void testAiConfigurationDirectoryLoadsExternalWorkspacePropertiesWithoutMutatingGlobalConfig(@TempDir final Path tempDir) throws Exception
    {
        Files.writeString(tempDir.resolve("ai.properties"), """
            neodymium.ai.provider = openai
            neodymium.ai.openai.model = gpt-4.1-mini
            """);
        Files.writeString(tempDir.resolve("credentials.properties"), """
            neodymium.ai.openai.apiKey = workspace-cred-key
            """);
        Files.writeString(tempDir.resolve("dev-neodymium.properties"), """
            neodymium.ai.linter.model = gpt-4.1-nano
            """);

        System.clearProperty("neodymium.ai.provider");
        System.clearProperty("neodymium.ai.global.provider");
        AiConfiguration.resetInstance();
        final AiConfiguration global = AiConfiguration.getInstance();
        final String beforeProvider = global.getProvider("global");
        final AiConfiguration workspace = new AiConfiguration(tempDir);

        assertEquals("openai", workspace.getProvider("global"));
        assertEquals("gpt-4.1-nano", workspace.getModel("linter"));
        assertEquals("workspace-cred-key", workspace.getApiKey("openai"));
        assertEquals(beforeProvider, AiConfiguration.getInstance().getProvider("global"));
        assertFalse("workspace-cred-key".equals(AiConfiguration.getInstance().getApiKey("openai")));
    }
}
