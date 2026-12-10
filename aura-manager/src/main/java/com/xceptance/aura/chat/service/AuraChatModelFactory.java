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

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.openai.client.OpenAIClient;
import com.openai.client.OpenAIClientAsync;
import io.micrometer.observation.ObservationRegistry;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.neodymium.ai.config.AiConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.http.okhttp.OpenAiHttpClientBuilderCustomizer;
import org.springframework.ai.openai.setup.OpenAiSetup;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Builds and caches Spring AI {@link ChatModel} instances dynamically from Neodymium's
 * {@link AiConfiguration} for the {@code "chat"} role, supporting Gemini and OpenAI-compatible endpoints
 * with provider-isolated API key and model resolution.
 *
 * @author AI-generated: Gemini 4 Carbon
 * @author Xceptance GmbH 2026
 */
@Component
public class AuraChatModelFactory
{
    private static final Logger LOGGER = LoggerFactory.getLogger(AuraChatModelFactory.class);
    private static final String CHAT_ROLE = "chat";
    private static final String PROVIDER_GEMINI = "gemini";
    private static final String PROVIDER_OPENAI = "openai";
    private static final String DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite";
    private static final String DEFAULT_OPENAI_MODEL = "gpt-4o";
    private static final String DEFAULT_OPENAI_BASE_URL = "https://api.openai.com/v1";
    private static final int MAX_MODEL_CACHE_SIZE = 16;
    private static final Pattern UNRESOLVED_PLACEHOLDER_PATTERN = Pattern.compile(".*[$#]\\{[^}]*\\}.*", Pattern.DOTALL);

    private final Function<String, String> envLookup;
    private final Map<ModelCacheKey, CachedChatModel> modelCache = Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75f, true)
            {
                @Override
                protected boolean removeEldestEntry(final Map.Entry<ModelCacheKey, CachedChatModel> eldest)
                {
                    return size() > MAX_MODEL_CACHE_SIZE;
                }
            });

    /**
     * Constructs the factory using {@link System#getenv(String)} for environment API-key fallback.
     */
    @Autowired
    public AuraChatModelFactory()
    {
        this(System::getenv);
    }

    AuraChatModelFactory(final Function<String, String> envLookup)
    {
        this.envLookup = Objects.requireNonNull(envLookup, "envLookup must not be null");
    }

    /**
     * Creates or retrieves a cached Spring AI {@link ChatModel} using the active {@link AiConfiguration}.
     *
     * @return configured {@link ChatModel}
     * @throws IllegalStateException if the provider or API key is missing or unsupported
     */
    public ChatModel createChatModel()
    {
        return createChatModel(AiConfiguration.getInstance());
    }

    /**
     * Creates or retrieves a cached Spring AI {@link ChatModel} from the supplied {@link AiConfiguration}.
     *
     * @param config Neodymium AI configuration
     * @return configured {@link ChatModel}
     * @throws IllegalStateException if the provider or API key is missing or unsupported
     */
    public ChatModel createChatModel(final AiConfiguration config)
    {
        if (config == null)
        {
            throw new IllegalStateException("AiConfiguration must not be null.");
        }

        final String provider = resolveProvider(config);
        if (!PROVIDER_GEMINI.equals(provider) && !PROVIDER_OPENAI.equals(provider))
        {
            throw new IllegalStateException(
                    "Unsupported chat LLM provider '" + provider
                            + "'. Supported providers for Spring AI ChatClient are: gemini, openai.");
        }
        final String baseUrl = resolveBaseUrl(config, provider);
        final String apiKey = resolveApiKey(config, provider, baseUrl);
        final String modelName = resolveModelName(config, provider);
        final double temperature = config.getTemperature(CHAT_ROLE);
        final boolean sendTemperature = resolveSendTemperature(config, provider);
        final Map<String, String> customHeaders = resolveCustomHeaders(config, provider);
        final int configuredTimeout = config.getTimeoutSeconds(CHAT_ROLE);
        final Duration timeout = Duration.ofSeconds(configuredTimeout > 0 ? configuredTimeout : 180);

        final ModelCacheKey cacheKey = new ModelCacheKey(
                provider, apiKey, modelName, temperature, sendTemperature, baseUrl, customHeaders, timeout);
        synchronized (this.modelCache)
        {
            final CachedChatModel cached = this.modelCache.get(cacheKey);
            if (cached != null)
            {
                return cached.model();
            }
            final CachedChatModel created = switch (cacheKey.provider())
            {
                case PROVIDER_GEMINI -> createGeminiModel(
                        cacheKey.baseUrl(),
                        cacheKey.apiKey(),
                        cacheKey.modelName(),
                        cacheKey.temperature(),
                        cacheKey.customHeaders(),
                        cacheKey.timeout());
                case PROVIDER_OPENAI -> createOpenAiModel(
                        cacheKey.baseUrl(),
                        cacheKey.apiKey(),
                        cacheKey.modelName(),
                        cacheKey.temperature(),
                        cacheKey.sendTemperature(),
                        cacheKey.customHeaders(),
                        cacheKey.timeout());
                default -> throw new IllegalStateException(
                        "Unsupported chat LLM provider '" + cacheKey.provider()
                                + "'. Supported providers for Spring AI ChatClient are: gemini, openai.");
            };
            this.modelCache.put(cacheKey, created);
            return created.model();
        }
    }

    /**
     * Releases cached HTTP/SDK clients when the Spring context shuts down without interrupting active turns during runtime LRU eviction.
     */
    @PreDestroy
    public void closeCachedClients()
    {
        final List<CachedChatModel> snapshot;
        synchronized (this.modelCache)
        {
            snapshot = new ArrayList<>(this.modelCache.values());
            this.modelCache.clear();
        }
        for (final CachedChatModel entry : snapshot)
        {
            entry.closeQuietly();
        }
    }

    int getCacheSize()
    {
        return this.modelCache.size();
    }

    String resolveProvider(final AiConfiguration config)
    {
        final String explicitChatProvider = trimToNull(config.getProperty("neodymium.ai.chat.provider", null));
        if (explicitChatProvider != null)
        {
            return canonicalizeProvider(explicitChatProvider);
        }
        final String roleProvider = trimToNull(config.getProvider(CHAT_ROLE));
        if (roleProvider != null)
        {
            return canonicalizeProvider(roleProvider);
        }
        return resolveGlobalProvider(config);
    }

    String resolveModelName(final AiConfiguration config, final String canonicalProvider)
    {
        final String roleProviderModel = trimToNull(
                config.getProperty("neodymium.ai.chat." + canonicalProvider + ".model", null));
        if (roleProviderModel != null)
        {
            return roleProviderModel;
        }

        final String chatModel = trimToNull(config.getProperty("neodymium.ai.chat.model", null));
        if (chatModel != null)
        {
            return chatModel;
        }

        final String providerSpecificModel = trimToNull(config.getProperty("neodymium.ai." + canonicalProvider + ".model", null));
        if (providerSpecificModel != null)
        {
            return providerSpecificModel;
        }

        final String globalProvider = resolveGlobalProvider(config);
        if (canonicalProvider.equals(globalProvider))
        {
            final String globalModel = trimToNull(config.getProperty("neodymium.ai.model", null));
            if (globalModel != null)
            {
                final String baseUrl = resolveBaseUrl(config, canonicalProvider);
                final boolean isShippedGeminiModelOnNonGoogleEndpoint = PROVIDER_OPENAI.equals(canonicalProvider)
                        && globalModel.toLowerCase(Locale.ROOT).startsWith("gemini-")
                        && !urlMatchesDomain(baseUrl, "googleapis.com");
                if (!isShippedGeminiModelOnNonGoogleEndpoint)
                {
                    return globalModel;
                }
            }
        }

        if (PROVIDER_GEMINI.equals(canonicalProvider))
        {
            return DEFAULT_GEMINI_MODEL;
        }
        return PROVIDER_OPENAI.equals(canonicalProvider) ? DEFAULT_OPENAI_MODEL : null;
    }

    String resolveApiKey(final AiConfiguration config, final String canonicalProvider)
    {
        return resolveApiKey(config, canonicalProvider, resolveBaseUrl(config, canonicalProvider));
    }

    String resolveApiKey(final AiConfiguration config, final String canonicalProvider, final String baseUrl)
    {
        final boolean isGoogleOpenAiEndpoint = PROVIDER_OPENAI.equals(canonicalProvider)
                && urlMatchesDomain(baseUrl, "googleapis.com");

        final String roleProviderKey = validSecretOrNull(
                config.getProperty("neodymium.ai.chat." + canonicalProvider + ".apiKey", null));
        if (roleProviderKey != null)
        {
            return roleProviderKey;
        }

        final String chatKey = validSecretOrNull(config.getProperty("neodymium.ai.chat.apiKey", null));
        if (chatKey != null)
        {
            return chatKey;
        }

        final String providerPropKey = validSecretOrNull(config.getProperty("neodymium.ai." + canonicalProvider + ".apiKey", null));
        if (providerPropKey != null)
        {
            return providerPropKey;
        }

        final String globalProvider = resolveGlobalProvider(config);
        final String envVarName = envVarForProvider(canonicalProvider);
        final String envKey = envVarName != null ? validSecretOrNull(this.envLookup.apply(envVarName)) : null;

        if (!canonicalProvider.equals(globalProvider))
        {
            if (envKey != null)
            {
                return envKey;
            }
            if (isGoogleOpenAiEndpoint)
            {
                final String geminiEnv = validSecretOrNull(this.envLookup.apply("GEMINI_API_KEY"));
                if (geminiEnv != null)
                {
                    return geminiEnv;
                }
            }
        }
        else
        {
            final String globalKey = validSecretOrNull(config.getProperty("neodymium.ai.apiKey", null));
            final boolean rejectLeakedGeminiKey = PROVIDER_OPENAI.equals(canonicalProvider)
                    && !isGoogleOpenAiEndpoint
                    && isLeakedGeminiEnvKey(globalKey);
            if (globalKey != null && !rejectLeakedGeminiKey)
            {
                return globalKey;
            }
            if (envKey != null)
            {
                return envKey;
            }
            if (isGoogleOpenAiEndpoint)
            {
                final String geminiEnv = validSecretOrNull(this.envLookup.apply("GEMINI_API_KEY"));
                if (geminiEnv != null)
                {
                    return geminiEnv;
                }
            }
            final String genericEnvKey = validSecretOrNull(this.envLookup.apply("NEODYMIUM_AI_API_KEY"));
            if (genericEnvKey != null)
            {
                return genericEnvKey;
            }
        }

        if (PROVIDER_OPENAI.equals(canonicalProvider) && !isOpenAiApiKeyRequired(config))
        {
            // Spring AI OpenAiSetup triggers buildNoAuthClientOptions strictly when apiKey is empty ("")
            return "";
        }

        throw new IllegalStateException(
                "API Key is missing or invalid for provider '" + canonicalProvider
                        + "'. Please configure 'neodymium.ai.chat.apiKey', 'neodymium.ai." + canonicalProvider
                        + ".apiKey', 'neodymium.ai.apiKey', or environment variable "
                        + (envVarName != null ? envVarName : "GEMINI_API_KEY") + ".");
    }

    static boolean urlMatchesDomain(final String rawUrl, final String expectedDomain)
    {
        final String trimmed = trimToNull(rawUrl);
        if (trimmed == null || expectedDomain == null || expectedDomain.isBlank())
        {
            return false;
        }
        try
        {
            final String host = URI.create(trimmed).getHost();
            if (host == null || host.isBlank())
            {
                return false;
            }
            final String lowerHost = host.toLowerCase(Locale.ROOT);
            final String lowerDomain = expectedDomain.trim().toLowerCase(Locale.ROOT);
            return lowerHost.equals(lowerDomain) || lowerHost.endsWith("." + lowerDomain);
        }
        catch (final IllegalArgumentException ignored)
        {
            return false;
        }
    }

    private boolean isLeakedGeminiEnvKey(final String candidateKey)
    {
        final String lookupGemini = validSecretOrNull(this.envLookup.apply("GEMINI_API_KEY"));
        if (lookupGemini != null && lookupGemini.equals(candidateKey))
        {
            return true;
        }
        final String hostGemini = validSecretOrNull(System.getenv("GEMINI_API_KEY"));
        return hostGemini != null && hostGemini.equals(candidateKey);
    }

    private static boolean isOpenAiApiKeyRequired(final AiConfiguration config)
    {
        final String chatOpenAi = trimToNull(config.getProperty("neodymium.ai.chat.openai.apiKeyRequired", null));
        if (chatOpenAi != null)
        {
            return Boolean.parseBoolean(chatOpenAi);
        }
        final String chatVal = trimToNull(config.getProperty("neodymium.ai.chat.apiKeyRequired", null));
        if (chatVal != null)
        {
            return Boolean.parseBoolean(chatVal);
        }
        final String openAiVal = trimToNull(config.getProperty("neodymium.ai.openai.apiKeyRequired", null));
        if (openAiVal != null)
        {
            return Boolean.parseBoolean(openAiVal);
        }
        return true;
    }

    static String resolveBaseUrl(final AiConfiguration config, final String canonicalProvider)
    {
        final String roleProviderBaseUrl = trimToNull(
                config.getProperty("neodymium.ai.chat." + canonicalProvider + ".baseUrl", null));
        if (roleProviderBaseUrl != null)
        {
            return roleProviderBaseUrl;
        }
        final String chatBaseUrl = trimToNull(config.getProperty("neodymium.ai.chat.baseUrl", null));
        if (chatBaseUrl != null)
        {
            return chatBaseUrl;
        }
        final String providerBaseUrl = trimToNull(config.getProperty("neodymium.ai." + canonicalProvider + ".baseUrl", null));
        if (providerBaseUrl != null)
        {
            return providerBaseUrl;
        }
        if (canonicalProvider.equals(resolveGlobalProvider(config)))
        {
            final String globalBaseUrl = trimToNull(config.getProperty("neodymium.ai.baseUrl", null));
            if (globalBaseUrl != null)
            {
                return globalBaseUrl;
            }
        }
        return PROVIDER_OPENAI.equals(canonicalProvider) ? DEFAULT_OPENAI_BASE_URL : null;
    }

    private static String resolveGlobalProvider(final AiConfiguration config)
    {
        final String rawGlobal = trimToNull(config.getProperty("neodymium.ai.provider", null));
        return rawGlobal != null ? canonicalizeProvider(rawGlobal) : PROVIDER_GEMINI;
    }

    private static String canonicalizeProvider(final String rawProvider)
    {
        final String trimmed = trimToNull(rawProvider);
        if (trimmed == null)
        {
            return PROVIDER_GEMINI;
        }
        return switch (trimmed.toLowerCase(Locale.ROOT))
        {
            case "gemini", "google", "google-genai" -> PROVIDER_GEMINI;
            case "openai", "openai-compatible" -> PROVIDER_OPENAI;
            default -> trimmed.toLowerCase(Locale.ROOT);
        };
    }

    private static boolean resolveSendTemperature(final AiConfiguration config, final String canonicalProvider)
    {
        if (!PROVIDER_OPENAI.equals(canonicalProvider))
        {
            return true;
        }
        final String chatOpenAi = trimToNull(config.getProperty("neodymium.ai.chat.openai.sendTemperature", null));
        if (chatOpenAi != null)
        {
            return Boolean.parseBoolean(chatOpenAi);
        }
        final String chatVal = trimToNull(config.getProperty("neodymium.ai.chat.sendTemperature", null));
        if (chatVal != null)
        {
            return Boolean.parseBoolean(chatVal);
        }
        final String openAiVal = trimToNull(config.getProperty("neodymium.ai.openai.sendTemperature", null));
        if (openAiVal != null)
        {
            return Boolean.parseBoolean(openAiVal);
        }
        return true;
    }

    static Map<String, String> resolveCustomHeaders(final AiConfiguration config, final String canonicalProvider)
    {
        final Set<String> allKeys = new TreeSet<>();
        final Map<String, String> configProps = config.getAllProperties();
        if (configProps != null)
        {
            allKeys.addAll(configProps.keySet());
        }
        for (final String sysKey : System.getProperties().stringPropertyNames())
        {
            if (sysKey.startsWith("neodymium.ai."))
            {
                allKeys.add(sysKey);
            }
        }

        final List<String> prefixes = List.of(
                "neodymium.ai." + canonicalProvider + ".headers.",
                "neodymium.ai.chat.headers.",
                "neodymium.ai.chat." + canonicalProvider + ".headers."
        );

        final Map<String, String> headers = new LinkedHashMap<>();
        for (final String prefix : prefixes)
        {
            for (final String key : allKeys)
            {
                if (key.startsWith(prefix) && key.length() > prefix.length())
                {
                    final String headerName = key.substring(prefix.length()).trim();
                    final String headerValue = validSecretOrNull(config.getProperty(key, null));
                    if (headerName.isEmpty() || headerValue == null)
                    {
                        continue;
                    }
                    if (headerName.indexOf('\r') >= 0 || headerName.indexOf('\n') >= 0
                            || headerValue.indexOf('\r') >= 0 || headerValue.indexOf('\n') >= 0)
                    {
                        LOGGER.warn("Skipping custom chat HTTP header '{}' due to CR/LF characters.", headerName);
                        continue;
                    }
                    headers.keySet().removeIf(existing -> existing.equalsIgnoreCase(headerName));
                    headers.put(headerName, headerValue);
                }
            }
        }
        return Collections.unmodifiableMap(headers);
    }

    private static String validSecretOrNull(final String value)
    {
        final String trimmed = trimToNull(value);
        if (trimmed == null || UNRESOLVED_PLACEHOLDER_PATTERN.matcher(trimmed).matches())
        {
            return null;
        }
        return trimmed;
    }

    private static String envVarForProvider(final String canonicalProvider)
    {
        return switch (canonicalProvider)
        {
            case PROVIDER_GEMINI -> "GEMINI_API_KEY";
            case PROVIDER_OPENAI -> "OPENAI_API_KEY";
            default -> null;
        };
    }

    private static String trimToNull(final String value)
    {
        if (value == null)
        {
            return null;
        }
        final String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    static HttpOptions buildGeminiHttpOptions(final Duration timeout, final String baseUrl)
    {
        return buildGeminiHttpOptions(timeout, baseUrl, Map.of());
    }

    static HttpOptions buildGeminiHttpOptions(
            final Duration timeout,
            final String baseUrl,
            final Map<String, String> customHeaders)
    {
        final HttpOptions.Builder builder = HttpOptions.builder();
        if (timeout != null && !timeout.isZero() && !timeout.isNegative())
        {
            final long millisLong = timeout.toMillis();
            final int millis = millisLong > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) millisLong;
            builder.timeout(millis);
        }
        if (baseUrl != null && !baseUrl.isBlank())
        {
            builder.baseUrl(baseUrl.trim());
        }
        if (customHeaders != null && !customHeaders.isEmpty())
        {
            builder.headers(customHeaders);
        }
        return builder.build();
    }

    private static CachedChatModel createGeminiModel(final String baseUrl, final String apiKey, final String modelName,
                                                     final double temperature, final Map<String, String> customHeaders,
                                                     final Duration timeout)
    {
        final Client client = Client.builder()
                .apiKey(apiKey)
                .httpOptions(buildGeminiHttpOptions(timeout, baseUrl, customHeaders))
                .build();
        final GoogleGenAiChatOptions.Builder optionsBuilder = GoogleGenAiChatOptions.builder()
                .temperature(temperature);
        if (modelName != null && !modelName.isBlank())
        {
            optionsBuilder.model(modelName.trim());
        }
        final ChatModel model = GoogleGenAiChatModel.builder()
                .genAiClient(client)
                .options(optionsBuilder.build())
                .build();
        return CachedChatModel.of(model, client);
    }

    private static CachedChatModel createOpenAiModel(final String baseUrl, final String apiKey,
                                                     final String modelName, final double temperature,
                                                     final boolean sendTemperature,
                                                     final Map<String, String> customHeaders,
                                                     final Duration timeout)
    {
        final Map<String, String> headersArg = (customHeaders != null && !customHeaders.isEmpty()) ? customHeaders : null;
        final List<OpenAiHttpClientBuilderCustomizer> customizers = buildKeylessAuthHeaderCustomizers(apiKey, customHeaders);
        final OpenAIClient openAiClient = OpenAiSetup.setupSyncClient(
                baseUrl, apiKey, null, null, null, null, false, false,
                null, timeout, 0, null, headersArg, ObservationRegistry.NOOP, null, customizers);
        final OpenAIClientAsync openAiClientAsync = OpenAiSetup.setupAsyncClient(
                baseUrl, apiKey, null, null, null, null, false, false,
                null, timeout, 0, null, headersArg, ObservationRegistry.NOOP, null, customizers);
        final OpenAiChatOptions.Builder optionsBuilder = OpenAiChatOptions.builder();
        if (sendTemperature)
        {
            optionsBuilder.temperature(temperature);
        }
        final String effectiveModel = (modelName != null && !modelName.isBlank()) ? modelName.trim() : DEFAULT_OPENAI_MODEL;
        optionsBuilder.model(effectiveModel);
        final ChatModel model = OpenAiChatModel.builder()
                .openAiClient(openAiClient)
                .openAiClientAsync(openAiClientAsync)
                .options(optionsBuilder.build())
                .build();
        return CachedChatModel.of(model, openAiClient, openAiClientAsync);
    }

    static List<OpenAiHttpClientBuilderCustomizer> buildKeylessAuthHeaderCustomizers(
            final String apiKey,
            final Map<String, String> customHeaders)
    {
        if (apiKey == null || !apiKey.isEmpty() || customHeaders == null || customHeaders.isEmpty())
        {
            return List.of();
        }
        for (final Map.Entry<String, String> entry : customHeaders.entrySet())
        {
            if ("authorization".equalsIgnoreCase(entry.getKey()) && entry.getValue() != null)
            {
                final String authName = entry.getKey();
                final String authValue = entry.getValue();
                final OpenAiHttpClientBuilderCustomizer restoreCustomAuth = builder ->
                        builder.interceptor(chain -> chain.proceed(
                                chain.request().newBuilder().header(authName, authValue).build()));
                return List.of(restoreCustomAuth);
            }
        }
        return List.of();
    }

    private record CachedChatModel(ChatModel model, List<AutoCloseable> closeables)
    {
        private static CachedChatModel of(final ChatModel model, final Object... resources)
        {
            final List<AutoCloseable> handles = new ArrayList<>();
            if (resources != null)
            {
                for (final Object resource : resources)
                {
                    if (resource instanceof AutoCloseable closeable)
                    {
                        handles.add(closeable);
                    }
                }
            }
            return new CachedChatModel(model, List.copyOf(handles));
        }

        private void closeQuietly()
        {
            for (final AutoCloseable closeable : this.closeables)
            {
                try
                {
                    closeable.close();
                }
                catch (final Exception e)
                {
                    LOGGER.debug("Ignoring error while closing cached chat client: {}", e.getMessage());
                }
            }
        }
    }

    private record ModelCacheKey(String provider, String apiKey, String modelName,
                                 double temperature, boolean sendTemperature, String baseUrl,
                                 Map<String, String> customHeaders, Duration timeout)
    {
        @Override
        public String toString()
        {
            return "ModelCacheKey[provider=" + provider + ", apiKey=***, modelName=" + modelName
                    + ", temperature=" + temperature + ", sendTemperature=" + sendTemperature
                    + ", baseUrl=" + baseUrl + ", customHeaders=" + customHeaders.keySet()
                    + ", timeout=" + timeout + "]";
        }
    }
}
