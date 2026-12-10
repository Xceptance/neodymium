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
package com.xceptance.aura.chat.service;

import com.google.genai.types.HttpOptions;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.neodymium.ai.config.AiConfiguration;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.openai.OpenAiChatModel;

/**
 * Unit tests for {@link AuraChatModelFactory}.
 *
 * @author AI-generated: Claude Sonnet 4.6
 * @author Xceptance GmbH 2026
 */
public class AuraChatModelFactoryTest
{
    @Test
    public void testOpenAiProviderDoesNotInheritGeminiDefaultModel()
    {
        final AiConfiguration config = mockConfig(Map.of(
                "neodymium.ai.provider", "gemini",
                "neodymium.ai.model", "gemini-2.5-flash",
                "neodymium.ai.chat.provider", "openai",
                "neodymium.ai.openai.apiKey", "sk-test-openai"
        ));
        Mockito.when(config.getProvider("chat")).thenReturn("openai");
        Mockito.when(config.getModel("chat")).thenReturn("gemini-2.5-flash");
        Mockito.when(config.getTemperature("chat")).thenReturn(0.2);

        final AuraChatModelFactory factory = new AuraChatModelFactory(key -> null);
        final String resolvedModel = factory.resolveModelName(config, "openai");
        final String resolvedKey = factory.resolveApiKey(config, "openai");

        Assertions.assertEquals("gpt-4o", resolvedModel);
        Assertions.assertEquals("sk-test-openai", resolvedKey);

        final ChatModel chatModel = factory.createChatModel(config);
        Assertions.assertInstanceOf(OpenAiChatModel.class, chatModel);
        Assertions.assertEquals("gpt-4o", chatModel.getDefaultOptions().getModel());
    }

    @Test
    public void testOpenAiProviderUsesExplicitModelAndEnvFallbackWithoutGeminiLeak()
    {
        final AiConfiguration config = mockConfig(Map.of(
                "neodymium.ai.provider", "gemini",
                "neodymium.ai.apiKey", "gemini-key-unused",
                "neodymium.ai.chat.provider", "openai",
                "neodymium.ai.openai.model", "gpt-4o-mini"
        ));
        Mockito.when(config.getProvider("chat")).thenReturn("openai");
        Mockito.when(config.getTemperature("chat")).thenReturn(0.1);

        final AuraChatModelFactory factory = new AuraChatModelFactory(
                env -> "OPENAI_API_KEY".equals(env) ? "openai-env-secret" : null);

        Assertions.assertEquals("gpt-4o-mini", factory.resolveModelName(config, "openai"));
        Assertions.assertEquals("openai-env-secret", factory.resolveApiKey(config, "openai"));

        final ChatModel chatModel = factory.createChatModel(config);
        Assertions.assertInstanceOf(OpenAiChatModel.class, chatModel);
    }

    @Test
    public void testModelInstanceIsCachedUntilConfigurationChanges()
    {
        final Map<String, String> props = new HashMap<>();
        props.put("neodymium.ai.chat.provider", "gemini");
        props.put("neodymium.ai.chat.apiKey", "gem-key-1");
        props.put("neodymium.ai.chat.model", "gemini-2.5-flash");

        final AiConfiguration config = mockConfig(props);
        Mockito.when(config.getProvider("chat")).thenReturn("gemini");
        Mockito.when(config.getTemperature("chat")).thenReturn(0.0);

        final AuraChatModelFactory factory = new AuraChatModelFactory(key -> null);
        final ChatModel first = factory.createChatModel(config);
        final ChatModel second = factory.createChatModel(config);

        Assertions.assertInstanceOf(GoogleGenAiChatModel.class, first);
        Assertions.assertSame(first, second);

        props.put("neodymium.ai.chat.model", "gemini-2.5-pro");
        final ChatModel third = factory.createChatModel(config);
        Assertions.assertNotSame(first, third);
    }

    @Test
    public void testUnsupportedProviderAndMissingKeyThrowIllegalStateException()
    {
        final AiConfiguration unsupportedConfig = mockConfig(Map.of(
                "neodymium.ai.chat.apiKey", "some-key"
        ));
        Mockito.when(unsupportedConfig.getProvider("chat")).thenReturn("anthropic");
        Mockito.when(unsupportedConfig.getTemperature("chat")).thenReturn(0.0);

        final AuraChatModelFactory factory = new AuraChatModelFactory(key -> null);
        Assertions.assertThrows(IllegalStateException.class, () -> factory.createChatModel(unsupportedConfig));

        final AiConfiguration removedMistralConfig = mockConfig(Map.of());
        Mockito.when(removedMistralConfig.getProvider("chat")).thenReturn("mistral");
        Mockito.when(removedMistralConfig.getTemperature("chat")).thenReturn(0.0);
        final IllegalStateException mistralEx = Assertions.assertThrows(
                IllegalStateException.class, () -> factory.createChatModel(removedMistralConfig));
        Assertions.assertTrue(mistralEx.getMessage().contains("Unsupported chat LLM provider"),
                "Unsupported provider must fail fast before API key lookup even when no API key is configured");

        final AiConfiguration missingKeyConfig = mockConfig(Map.of());
        Mockito.when(missingKeyConfig.getProvider("chat")).thenReturn("openai");
        Mockito.when(missingKeyConfig.getTemperature("chat")).thenReturn(0.0);

        final IllegalStateException missingEx = Assertions.assertThrows(
                IllegalStateException.class, () -> factory.createChatModel(missingKeyConfig));
        Assertions.assertTrue(missingEx.getMessage().contains("OPENAI_API_KEY"));

        final AiConfiguration geminiGlobalOpenAiChatConfig = mockConfig(Map.of(
                "neodymium.ai.provider", "gemini",
                "neodymium.ai.apiKey", "gemini-global-secret",
                "neodymium.ai.chat.provider", "openai"
        ));
        Mockito.when(geminiGlobalOpenAiChatConfig.getProvider("chat")).thenReturn("openai");
        Mockito.when(geminiGlobalOpenAiChatConfig.getTemperature("chat")).thenReturn(0.0);

        final IllegalStateException isolatedKeyEx = Assertions.assertThrows(
                IllegalStateException.class, () -> factory.createChatModel(geminiGlobalOpenAiChatConfig));
        Assertions.assertTrue(isolatedKeyEx.getMessage().contains("OPENAI_API_KEY"));
    }

    @Test
    public void testGeminiTimeoutAppliedAndCacheBounded()
    {
        final HttpOptions opts = AuraChatModelFactory.buildGeminiHttpOptions(
                Duration.ofSeconds(45),
                "https://custom.gemini.endpoint",
                Map.of("X-Corporate-Token", "gw-secret"));
        Assertions.assertEquals(45_000, opts.timeout().orElseThrow());
        Assertions.assertEquals("https://custom.gemini.endpoint", opts.baseUrl().orElseThrow());
        Assertions.assertEquals(Map.of("X-Corporate-Token", "gw-secret"), opts.headers().orElseThrow());

        final HttpOptions defaultOpts = AuraChatModelFactory.buildGeminiHttpOptions(Duration.ofSeconds(180), null);
        Assertions.assertEquals(180_000, defaultOpts.timeout().orElseThrow());
        Assertions.assertTrue(defaultOpts.baseUrl().isEmpty());

        final Map<String, String> props = new HashMap<>();
        props.put("neodymium.ai.chat.provider", "gemini");
        props.put("neodymium.ai.chat.apiKey", "gem-key-cache-test");
        final AiConfiguration config = mockConfig(props);
        Mockito.when(config.getProvider("chat")).thenReturn("gemini");
        Mockito.when(config.getTimeoutSeconds("chat")).thenReturn(45);
        Mockito.when(config.getTemperature("chat")).thenReturn(0.0);

        final AuraChatModelFactory factory = new AuraChatModelFactory(key -> null);
        for (int i = 0; i < 24; i++)
        {
            props.put("neodymium.ai.chat.model", "gemini-model-" + i);
            Assertions.assertInstanceOf(GoogleGenAiChatModel.class, factory.createChatModel(config));
        }

        Assertions.assertTrue(factory.getCacheSize() <= 16,
                "Model cache must remain bounded (LRU) to avoid unbounded heap growth");
        factory.closeCachedClients();
        Assertions.assertEquals(0, factory.getCacheSize());
    }

    @Test
    public void testProviderScopedChatApiKeyTakesPrecedenceOverGenericChatApiKey()
    {
        final AiConfiguration config = mockConfig(Map.of(
                "neodymium.ai.chat.provider", "openai",
                "neodymium.ai.chat.apiKey", "stale-gemini-role-key",
                "neodymium.ai.chat.openai.apiKey", "sk-role-openai-key"
        ));
        Mockito.when(config.getProvider("chat")).thenReturn("openai");
        Mockito.when(config.getTemperature("chat")).thenReturn(0.0);

        final AuraChatModelFactory factory = new AuraChatModelFactory(key -> null);
        Assertions.assertEquals("sk-role-openai-key", factory.resolveApiKey(config, "openai"));
    }

    @Test
    public void testOpenAiCompatibleAliasKeylessEndpointAndUnresolvedPlaceholderGuard()
    {
        final Map<String, String> props = new HashMap<>();
        props.put("neodymium.ai.provider", "openai-compatible");
        props.put("neodymium.ai.model", "gemini-3.8-flash");
        props.put("neodymium.ai.apiKey", "${GEMINI_API_KEY}");
        props.put("neodymium.ai.openai.baseUrl", "http://hetzner-vllm.internal:8000/v1");
        props.put("neodymium.ai.openai.model", "gpm-chat");
        props.put("neodymium.ai.openai.apiKeyRequired", "false");
        props.put("neodymium.ai.openai.sendTemperature", "false");
        props.put("neodymium.ai.openai.headers.x-gateway", "provider-gw");
        props.put("neodymium.ai.chat.headers.X-Gateway", "chat-gw-override");
        props.put("neodymium.ai.chat.headers.X-Unresolved", "Bearer ${UNSET_TOKEN}");

        final AiConfiguration keylessConfig = mockConfig(props);
        Mockito.when(keylessConfig.getProvider("chat")).thenReturn("openai-compatible");
        Mockito.when(keylessConfig.getTemperature("chat")).thenReturn(0.0);

        final AuraChatModelFactory factory = new AuraChatModelFactory(key -> null);
        Assertions.assertEquals("openai", factory.resolveProvider(keylessConfig));
        Assertions.assertEquals("gpm-chat", factory.resolveModelName(keylessConfig, "openai"));
        Assertions.assertEquals("", factory.resolveApiKey(keylessConfig, "openai"),
                "Keyless Spring AI OpenAiSetup requires empty string to activate no-auth client options");

        final Map<String, String> headers = AuraChatModelFactory.resolveCustomHeaders(keylessConfig, "openai");
        Assertions.assertEquals(Map.of("X-Gateway", "chat-gw-override"), headers);

        final ChatModel keylessModel = factory.createChatModel(keylessConfig);
        Assertions.assertInstanceOf(OpenAiChatModel.class, keylessModel);
        Assertions.assertNull(keylessModel.getDefaultOptions().getTemperature(),
                "Temperature must be omitted when sendTemperature=false");

        // Google's OpenAI-compatible endpoint accepts GEMINI_API_KEY
        final AiConfiguration googleCompatConfig = mockConfig(Map.of(
                "neodymium.ai.provider", "openai",
                "neodymium.ai.openai.baseUrl", "https://generativelanguage.googleapis.com/v1beta/openai/",
                "neodymium.ai.model", "gemini-2.5-flash"
        ));
        Mockito.when(googleCompatConfig.getProvider("chat")).thenReturn("openai");
        final AuraChatModelFactory googleCompatFactory = new AuraChatModelFactory(
                env -> "GEMINI_API_KEY".equals(env) ? "gem-compat-key" : null);
        Assertions.assertEquals("gemini-2.5-flash", googleCompatFactory.resolveModelName(googleCompatConfig, "openai"));
        Assertions.assertEquals("gem-compat-key", googleCompatFactory.resolveApiKey(googleCompatConfig, "openai"));

        // Lookalike or query-parameter googleapis.com strings must NOT match host check or accept GEMINI_API_KEY
        Assertions.assertFalse(AuraChatModelFactory.urlMatchesDomain("https://googleapis.com.evil.example/v1", "googleapis.com"));
        Assertions.assertFalse(AuraChatModelFactory.urlMatchesDomain("https://evil.example/v1?next=googleapis.com", "googleapis.com"));
        Assertions.assertTrue(AuraChatModelFactory.urlMatchesDomain("https://generativelanguage.googleapis.com/v1beta/openai/", "googleapis.com"));

        // Mixed-vendor isolation: execution.apiKey (via aiApiKey()) and global OpenAI model must NOT leak into Gemini chat role
        final AiConfiguration mixedGeminiChatConfig = mockConfig(Map.of(
                "neodymium.ai.provider", "gemini",
                "neodymium.ai.execution.provider", "openai",
                "neodymium.ai.execution.apiKey", "sk-execution-only"
        ));
        Mockito.when(mixedGeminiChatConfig.getProvider("chat")).thenReturn("gemini");
        Mockito.when(mixedGeminiChatConfig.aiApiKey()).thenReturn("sk-execution-only");
        final AuraChatModelFactory mixedFactory = new AuraChatModelFactory(
                env -> "GEMINI_API_KEY".equals(env) ? "gemini-env-for-chat" : null);
        Assertions.assertEquals("gemini-env-for-chat", mixedFactory.resolveApiKey(mixedGeminiChatConfig, "gemini"),
                "execution.apiKey returned by aiApiKey() must never leak into chat role");

        final AiConfiguration globalOpenAiGeminiChatConfig = mockConfig(Map.of(
                "neodymium.ai.provider", "openai",
                "neodymium.ai.model", "gpt-4o",
                "neodymium.ai.chat.provider", "gemini",
                "neodymium.ai.gemini.apiKey", "gem-key"
        ));
        Mockito.when(globalOpenAiGeminiChatConfig.getProvider("chat")).thenReturn("gemini");
        Mockito.when(globalOpenAiGeminiChatConfig.getModel("chat")).thenReturn("gpt-4o");
        Assertions.assertEquals("gemini-3.5-flash-lite",
                mixedFactory.resolveModelName(globalOpenAiGeminiChatConfig, "gemini"),
                "Global OpenAI model must not leak into chat.provider=gemini");

        // Unconfigured OpenAI baseUrl defaults explicitly to https://api.openai.com/v1 to prevent ambient env hijacking
        final AiConfiguration defaultOpenAiUrlConfig = mockConfig(Map.of("neodymium.ai.chat.provider", "openai"));
        Assertions.assertEquals("https://api.openai.com/v1",
                AuraChatModelFactory.resolveBaseUrl(defaultOpenAiUrlConfig, "openai"));
        Assertions.assertNull(AuraChatModelFactory.resolveBaseUrl(defaultOpenAiUrlConfig, "gemini"));

        // Keyless endpoint with custom Authorization header installs an interceptor customizer restoring the header
        Assertions.assertEquals(1,
                AuraChatModelFactory.buildKeylessAuthHeaderCustomizers("", Map.of("Authorization", "Basic dXNlcjpwYXNz")).size());
        Assertions.assertEquals(0,
                AuraChatModelFactory.buildKeylessAuthHeaderCustomizers("sk-normal", Map.of("Authorization", "Basic dXNlcjpwYXNz")).size());
        Assertions.assertEquals(0,
                AuraChatModelFactory.buildKeylessAuthHeaderCustomizers("", Map.of("X-Gateway", "token")).size());

        // Blank neodymium.ai.chat.provider falls back to global neodymium.ai.provider rather than misrouting to Gemini
        final AiConfiguration blankChatProviderConfig = mockConfig(Map.of(
                "neodymium.ai.provider", "openai",
                "neodymium.ai.chat.provider", "   "
        ));
        Mockito.when(blankChatProviderConfig.getProvider("chat")).thenReturn("   ");
        Assertions.assertEquals("openai", mixedFactory.resolveProvider(blankChatProviderConfig),
                "Blank neodymium.ai.chat.provider must fall back to global provider");
    }

    @Test
    public void testGoogleGenAiPartToolCallMethodAvailableOnClasspath() throws Exception
    {
        final Class<?> partClass = Class.forName("com.google.genai.types.Part");
        final Method toolCallMethod = partClass.getMethod("toolCall");
        Assertions.assertNotNull(toolCallMethod, "Part.toolCall() must be available to prevent Spring AI NoSuchMethodError");
        Assertions.assertEquals(Optional.class, toolCallMethod.getReturnType(),
                "Part.toolCall() must return java.util.Optional in google-genai 1.58.0+");
    }

    private static AiConfiguration mockConfig(final Map<String, String> properties)
    {
        final AiConfiguration config = Mockito.mock(AiConfiguration.class);
        Mockito.when(config.getAllProperties()).thenReturn(properties);
        Mockito.when(config.getProperty(Mockito.anyString(), Mockito.any()))
                .thenAnswer(invocation -> {
                    final String key = invocation.getArgument(0);
                    final String def = invocation.getArgument(1);
                    return properties.getOrDefault(key, def);
                });
        return config;
    }
}
