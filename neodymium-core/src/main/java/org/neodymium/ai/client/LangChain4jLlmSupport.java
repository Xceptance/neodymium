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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.Content;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.exception.HttpException;
import dev.langchain4j.exception.RetriableException;
import dev.langchain4j.http.client.HttpClient;
import dev.langchain4j.http.client.HttpClientBuilder;
import dev.langchain4j.http.client.HttpRequest;
import dev.langchain4j.http.client.SuccessfulHttpResponse;
import dev.langchain4j.http.client.sse.ServerSentEventListener;
import dev.langchain4j.http.client.sse.ServerSentEventParser;
import dev.langchain4j.model.chat.request.ChatRequest;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import org.neodymium.ai.client.ChatMessage.Role;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolDefinition;
import org.slf4j.Logger;

/**
 * Shared package-private helper providing role-scoped configuration resolution,
 * LangChain4j message/tool/attachment mapping, JSON schema sanitization, and
 * socket-watchdog {@link HttpClientBuilder} wrapping across native Gemini and
 * OpenAI-compatible providers.
 *
 * @author AI-generated: Gemini 4 Carbon
 * @author Xceptance GmbH 2026
 */
final class LangChain4jLlmSupport
{
    static final String PROVIDER_GEMINI = "gemini";
    static final String PROVIDER_OPENAI = "openai";
    static final String PROVIDER_MOCK = "mock";
    static final String DEFAULT_OPENAI_BASE_URL = "https://api.openai.com/v1";
    static final String DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite";
    static final String DEFAULT_OPENAI_MODEL = "gpt-4o";

    private static final Pattern NINE_CHAR_ALPHANUMERIC = Pattern.compile("^[a-zA-Z0-9]{9}$");
    private static final Pattern SYNTHETIC_UUID_PATTERN = Pattern.compile(
        "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
    );
    private static final Pattern UNRESOLVED_PLACEHOLDER_PATTERN = Pattern.compile(".*[$#]\\{[^}]*\\}.*", Pattern.DOTALL);

    private LangChain4jLlmSupport()
    {
    }

    /**
     * Canonicalizes a provider identifier (e.g. {@code "openai-compatible"} to {@code "openai"},
     * {@code "google-genai"} to {@code "gemini"}).
     *
     * @param rawProvider raw provider property value
     * @return canonicalized lowercase provider name, or {@code null} if null/blank
     */
    static String canonicalizeProvider(final String rawProvider)
    {
        final String trimmed = trimToNull(rawProvider);
        if (trimmed == null)
        {
            return null;
        }
        final String lower = trimmed.toLowerCase(Locale.ROOT);
        return switch (lower)
        {
            case "gemini", "google", "google-genai" -> PROVIDER_GEMINI;
            case "openai", "openai-compatible" -> PROVIDER_OPENAI;
            case "mock" -> PROVIDER_MOCK;
            default -> lower;
        };
    }

    /**
     * Normalizes a role key, mapping {@code null}, blank, or {@code "global"} to {@code null}.
     *
     * @param role raw role name
     * @return lowercase role key, or {@code null} for global scope
     */
    static String normalizeRole(final String role)
    {
        final String trimmed = trimToNull(role);
        if (trimmed == null || "global".equalsIgnoreCase(trimmed))
        {
            return null;
        }
        return trimmed.toLowerCase(Locale.ROOT);
    }

    /**
     * Trims a string and returns {@code null} if empty.
     *
     * @param value input string
     * @return trimmed non-empty string or {@code null}
     */
    static String trimToNull(final String value)
    {
        if (value == null)
        {
            return null;
        }
        final String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * Checks whether {@code rawUrl} has a URI authority host equal to {@code expectedDomain}
     * or a strict subdomain of {@code expectedDomain} (case-insensitive).
     *
     * @param rawUrl candidate base URL
     * @param expectedDomain expected domain suffix (e.g. {@code "googleapis.com"} or {@code "mistral.ai"})
     * @return {@code true} if the parsed URI host matches {@code expectedDomain} or {@code *.expectedDomain}
     */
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

    /**
     * Checks whether a candidate secret/key/header value is non-blank and contains no unresolved
     * {@code ${...}} or {@code #{...}} placeholder tokens anywhere in the string.
     *
     * @param value candidate secret value
     * @return {@code true} if usable as a resolved value
     */
    static boolean isValidSecret(final String value)
    {
        final String trimmed = trimToNull(value);
        return trimmed != null && !UNRESOLVED_PLACEHOLDER_PATTERN.matcher(trimmed).matches();
    }

    /**
     * Resolves the canonical global default provider from configuration.
     *
     * @param config active AI configuration
     * @return canonical global provider (defaults to {@code "gemini"})
     */
    static String resolveGlobalProvider(final AiConfiguration config)
    {
        if (config == null)
        {
            return PROVIDER_GEMINI;
        }
        final String canonical = canonicalizeProvider(config.getProperty("neodymium.ai.provider", PROVIDER_GEMINI));
        return canonical != null ? canonical : PROVIDER_GEMINI;
    }

    /**
     * Resolves an isolated API key for a specific role and canonical provider without leaking
     * credentials across distinct providers (e.g. preventing {@code ${GEMINI_API_KEY}} in default
     * {@code config/ai.properties} from shadowing {@code OPENAI_API_KEY}).
     *
     * @param config active AI configuration
     * @param role execution role (e.g. {@code "global"}, {@code "execution"}, {@code "vision"})
     * @param canonicalProvider canonical provider ({@code "gemini"} or {@code "openai"})
     * @param baseUrl resolved base URL (may be {@code null} for native Gemini)
     * @param envLookup environment variable lookup function
     * @return resolved API key, or {@code null} if unconfigured
     */
    static String resolveApiKey(
        final AiConfiguration config,
        final String role,
        final String canonicalProvider,
        final String baseUrl,
        final Function<String, String> envLookup
    )
    {
        final boolean isGoogleOpenAiEndpoint = PROVIDER_OPENAI.equals(canonicalProvider)
            && urlMatchesDomain(baseUrl, "googleapis.com");

        final String normRole = normalizeRole(role);
        if (normRole != null && !normRole.equals(canonicalProvider))
        {
            final String roleProviderKey = config.getProperty("neodymium.ai." + normRole + "." + canonicalProvider + ".apiKey", null);
            if (isValidSecret(roleProviderKey))
            {
                return roleProviderKey.trim();
            }
        }

        if (normRole != null)
        {
            final String roleKey = config.getProperty("neodymium.ai." + normRole + ".apiKey", null);
            if (isValidSecret(roleKey))
            {
                return roleKey.trim();
            }
        }

        final String providerKey = config.getProperty("neodymium.ai." + canonicalProvider + ".apiKey", null);
        if (isValidSecret(providerKey))
        {
            return providerKey.trim();
        }

        final String globalProvider = resolveGlobalProvider(config);
        if (canonicalProvider.equals(globalProvider))
        {
            final String globalKey = config.getProperty("neodymium.ai.apiKey", null);
            if (isValidSecret(globalKey))
            {
                final String trimmedGlobal = globalKey.trim();
                final boolean rejectLeakedGeminiKey = PROVIDER_OPENAI.equals(canonicalProvider)
                    && !isGoogleOpenAiEndpoint
                    && isLeakedGeminiEnvValue(trimmedGlobal, envLookup);
                if (!rejectLeakedGeminiKey)
                {
                    return trimmedGlobal;
                }
            }
        }

        final String providerEnvName = PROVIDER_GEMINI.equals(canonicalProvider)
            ? "GEMINI_API_KEY"
            : (PROVIDER_OPENAI.equals(canonicalProvider) ? "OPENAI_API_KEY" : null);
        if (providerEnvName != null)
        {
            final String envVal = envLookup.apply(providerEnvName);
            if (isValidSecret(envVal))
            {
                return envVal.trim();
            }
        }

        if (isGoogleOpenAiEndpoint)
        {
            final String geminiEnvVal = envLookup.apply("GEMINI_API_KEY");
            if (isValidSecret(geminiEnvVal))
            {
                return geminiEnvVal.trim();
            }
        }

        if (canonicalProvider.equals(globalProvider))
        {
            final String genericEnvVal = envLookup.apply("NEODYMIUM_AI_API_KEY");
            if (isValidSecret(genericEnvVal))
            {
                return genericEnvVal.trim();
            }
        }

        return null;
    }

    private static boolean isLeakedGeminiEnvValue(final String candidateKey, final Function<String, String> envLookup)
    {
        final String lookupGemini = trimToNull(envLookup.apply("GEMINI_API_KEY"));
        if (lookupGemini != null && lookupGemini.equals(candidateKey))
        {
            return true;
        }
        final String hostGemini = trimToNull(System.getenv("GEMINI_API_KEY"));
        return hostGemini != null && hostGemini.equals(candidateKey);
    }

    /**
     * Checks whether an API key is mandatory for the OpenAI-compatible provider in the given role.
     * Can be set to {@code false} for unauthenticated self-hosted endpoints (e.g. internal vLLM or Ollama).
     *
     * @param config active AI configuration
     * @param role execution role
     * @return {@code true} when an API key is required (default), {@code false} when keyless operation is allowed
     */
    static boolean isOpenAiApiKeyRequired(final AiConfiguration config, final String role)
    {
        final String normRole = normalizeRole(role);
        if (normRole != null)
        {
            final String roleOpenAi = trimToNull(config.getProperty("neodymium.ai." + normRole + ".openai.apiKeyRequired", null));
            if (roleOpenAi != null)
            {
                return Boolean.parseBoolean(roleOpenAi);
            }
            final String roleVal = trimToNull(config.getProperty("neodymium.ai." + normRole + ".apiKeyRequired", null));
            if (roleVal != null)
            {
                return Boolean.parseBoolean(roleVal);
            }
        }
        return config.getBoolean("neodymium.ai.openai.apiKeyRequired", true);
    }

    /**
     * Resolves the base URL for an OpenAI-compatible endpoint with role-specific precedence.
     *
     * @param config active AI configuration
     * @param role execution role
     * @return resolved non-blank base URL
     */
    static String resolveOpenAiBaseUrl(final AiConfiguration config, final String role)
    {
        final String normRole = normalizeRole(role);
        if (normRole != null)
        {
            final String roleOpenAiUrl = trimToNull(config.getProperty("neodymium.ai." + normRole + ".openai.baseUrl", null));
            if (roleOpenAiUrl != null)
            {
                return roleOpenAiUrl;
            }
            final String roleUrl = trimToNull(config.getProperty("neodymium.ai." + normRole + ".baseUrl", null));
            if (roleUrl != null)
            {
                return roleUrl;
            }
        }

        final String providerUrl = trimToNull(config.getProperty("neodymium.ai.openai.baseUrl", null));
        if (providerUrl != null)
        {
            return providerUrl;
        }

        if (PROVIDER_OPENAI.equals(resolveGlobalProvider(config)))
        {
            final String globalUrl = trimToNull(config.getProperty("neodymium.ai.baseUrl", null));
            if (globalUrl != null)
            {
                return globalUrl;
            }
        }

        return DEFAULT_OPENAI_BASE_URL;
    }

    /**
     * Resolves an optional custom base URL override for native Google Gemini calls
     * (e.g. corporate proxies or regional gateways), or {@code null} when unconfigured.
     *
     * @param config active AI configuration
     * @param role execution role
     * @return trimmed custom Gemini base URL, or {@code null} for the SDK default endpoint
     */
    static String resolveGeminiBaseUrl(final AiConfiguration config, final String role)
    {
        final String normRole = normalizeRole(role);
        if (normRole != null && !normRole.equals(PROVIDER_GEMINI))
        {
            final String roleGemini = trimToNull(config.getProperty("neodymium.ai." + normRole + ".gemini.baseUrl", null));
            if (roleGemini != null)
            {
                return roleGemini;
            }
        }
        if (normRole != null)
        {
            final String roleUrl = trimToNull(config.getProperty("neodymium.ai." + normRole + ".baseUrl", null));
            if (roleUrl != null)
            {
                return roleUrl;
            }
        }
        final String geminiUrl = trimToNull(config.getProperty("neodymium.ai.gemini.baseUrl", null));
        if (geminiUrl != null)
        {
            return geminiUrl;
        }
        if (PROVIDER_GEMINI.equals(resolveGlobalProvider(config)))
        {
            final String globalUrl = trimToNull(config.getProperty("neodymium.ai.baseUrl", null));
            if (globalUrl != null)
            {
                return globalUrl;
            }
        }
        return null;
    }

    /**
     * Parses an explicit {@code reasoningEffort} or {@code thinkingLevel} property under {@code prefix},
     * returning {@code null} when neither key is configured.
     *
     * @param config active AI configuration
     * @param prefix trailing-dot property prefix (e.g. {@code "neodymium.ai.vision."})
     * @return parsed {@link ReasoningEffort}, or {@code null} if unconfigured or invalid
     */
    static ReasoningEffort parseConfiguredEffort(final AiConfiguration config, final String prefix)
    {
        final String explicitEffort = trimToNull(config.getProperty(prefix + "reasoningEffort", null));
        if (explicitEffort != null)
        {
            return AiConfiguration.parseReasoningEffort(explicitEffort);
        }
        final String explicitThinking = trimToNull(config.getProperty(prefix + "thinkingLevel", null));
        if (explicitThinking != null)
        {
            return AiConfiguration.parseReasoningEffort(explicitThinking);
        }
        return null;
    }

    /**
     * Checks whether the given {@link ResponseSchema} belongs to interactive agent turn execution
     * ({@code TEXT} or {@code ACTIONS}) rather than specialized batch evaluations
     * ({@code LINTER}, {@code JUDGE}, or {@code ASSERTION}).
     *
     * @param schema target response schema (may be {@code null})
     * @return {@code true} for agent execution turns, {@code false} for batch schemas
     */
    static boolean isExecutionSchema(final ResponseSchema schema)
    {
        return schema == null || schema == ResponseSchema.TEXT || schema == ResponseSchema.ACTIONS;
    }

    private static List<String> schemaSpecificRoleKeys(final ResponseSchema schema)
    {
        if (schema == null)
        {
            return List.of("text");
        }
        return switch (schema)
        {
            case LINTER -> List.of("linter");
            case JUDGE -> List.of("judge");
            case ASSERTION -> List.of("assertion", "verification");
            case ACTIONS -> List.of("actions", "action");
            case TEXT -> List.of("text");
        };
    }

    /**
     * Resolves an explicitly configured {@link ReasoningEffort} across schema-specific, capability-role,
     * execution-role (for execution schemas only), provider-wide, and global properties, returning {@code null}
     * when no explicit reasoning effort / thinking level is configured.
     *
     * @param config active AI configuration
     * @param role provider role
     * @param canonicalProvider canonical provider ({@code "gemini"} or {@code "openai"})
     * @param schema target response schema
     * @return explicitly configured {@link ReasoningEffort}, or {@code null} if unconfigured
     */
    static ReasoningEffort resolveConfiguredReasoningEffort(
        final AiConfiguration config,
        final String role,
        final String canonicalProvider,
        final ResponseSchema schema
    )
    {
        for (final String schemaKey : schemaSpecificRoleKeys(schema))
        {
            final ReasoningEffort schemaProviderEffort = parseConfiguredEffort(
                config,
                "neodymium.ai." + schemaKey + "." + canonicalProvider + "."
            );
            if (schemaProviderEffort != null)
            {
                return schemaProviderEffort;
            }
            final ReasoningEffort schemaEffort = parseConfiguredEffort(config, "neodymium.ai." + schemaKey + ".");
            if (schemaEffort != null)
            {
                return schemaEffort;
            }
        }

        final String normRole = normalizeRole(role);
        if (normRole != null && !"execution".equals(normRole))
        {
            if (!normRole.equals(canonicalProvider))
            {
                final ReasoningEffort roleProviderEffort = parseConfiguredEffort(
                    config,
                    "neodymium.ai." + normRole + "." + canonicalProvider + "."
                );
                if (roleProviderEffort != null)
                {
                    return roleProviderEffort;
                }
            }
            final ReasoningEffort roleEffort = parseConfiguredEffort(config, "neodymium.ai." + normRole + ".");
            if (roleEffort != null)
            {
                return roleEffort;
            }
        }

        if (isExecutionSchema(schema) && ("execution".equals(normRole) || normRole == null))
        {
            final ReasoningEffort execProviderEffort = parseConfiguredEffort(
                config,
                "neodymium.ai.execution." + canonicalProvider + "."
            );
            if (execProviderEffort != null)
            {
                return execProviderEffort;
            }
            final ReasoningEffort execEffort = parseConfiguredEffort(config, "neodymium.ai.execution.");
            if (execEffort != null)
            {
                return execEffort;
            }
        }

        final ReasoningEffort providerEffort = parseConfiguredEffort(
            config,
            "neodymium.ai." + canonicalProvider + "."
        );
        if (providerEffort != null)
        {
            return providerEffort;
        }

        if (canonicalProvider.equals(resolveGlobalProvider(config)))
        {
            final ReasoningEffort globalEffort = parseConfiguredEffort(config, "neodymium.ai.");
            if (globalEffort != null)
            {
                return globalEffort;
            }
        }

        return null;
    }

    /**
     * Resolves the initial {@code maxOutputTokens} cap for a provider call across a 5-tier specificity
     * hierarchy so {@code execution.maxOutputTokens} or {@code <provider>.maxOutputTokens} never shadows
     * explicit schema overrides ({@code judge}, {@code assertion}/{@code verification}, {@code linter})
     * or leaks into non-execution batch schemas.
     *
     * @param config active AI configuration
     * @param role execution role
     * @param canonicalProvider canonical provider ({@code "gemini"} or {@code "openai"})
     * @param schema target response schema
     * @return resolved positive token limit
     */
    static int resolveInitialMaxOutputTokens(
        final AiConfiguration config,
        final String role,
        final String canonicalProvider,
        final ResponseSchema schema
    )
    {
        for (final String schemaKey : schemaSpecificRoleKeys(schema))
        {
            final int schemaProviderCap = config.getInt(
                "neodymium.ai." + schemaKey + "." + canonicalProvider + ".maxOutputTokens",
                -1
            );
            if (schemaProviderCap > 0)
            {
                return schemaProviderCap;
            }
            final int schemaCap = config.getInt("neodymium.ai." + schemaKey + ".maxOutputTokens", -1);
            if (schemaCap > 0)
            {
                return schemaCap;
            }
        }

        final String normRole = normalizeRole(role);
        if (normRole != null && !"execution".equals(normRole))
        {
            if (!normRole.equals(canonicalProvider))
            {
                final int roleProviderCap = config.getInt(
                    "neodymium.ai." + normRole + "." + canonicalProvider + ".maxOutputTokens",
                    -1
                );
                if (roleProviderCap > 0)
                {
                    return roleProviderCap;
                }
            }
            final int roleCap = config.getInt("neodymium.ai." + normRole + ".maxOutputTokens", -1);
            if (roleCap > 0)
            {
                return roleCap;
            }
        }

        if (isExecutionSchema(schema)
            && ("execution".equals(normRole) || schema == null || schema == ResponseSchema.TEXT))
        {
            final int execProviderCap = config.getInt(
                "neodymium.ai.execution." + canonicalProvider + ".maxOutputTokens",
                -1
            );
            if (execProviderCap > 0)
            {
                return execProviderCap;
            }
            final int execCap = config.getInt("neodymium.ai.execution.maxOutputTokens", -1);
            if (execCap > 0)
            {
                return execCap;
            }
        }

        final int providerCap = config.getInt("neodymium.ai." + canonicalProvider + ".maxOutputTokens", -1);
        if (providerCap > 0)
        {
            return providerCap;
        }

        final int globalCap = config.getInt("neodymium.ai.maxOutputTokens", -1);
        if (globalCap > 0)
        {
            return globalCap;
        }

        return ResponseSchema.resolveMaxOutputTokens(schema);
    }

    /**
     * Resolves the model identifier for a specific role and canonical provider without leaking
     * default Gemini model names into non-Gemini OpenAI-compatible endpoints.
     *
     * @param config active AI configuration
     * @param role execution role
     * @param canonicalProvider canonical provider ({@code "gemini"} or {@code "openai"})
     * @param baseUrl resolved base URL (may be {@code null} for native Gemini)
     * @param defaultModel provider-specific fallback default model
     * @return resolved model identifier
     */
    static String resolveModelName(
        final AiConfiguration config,
        final String role,
        final String canonicalProvider,
        final String baseUrl,
        final String defaultModel
    )
    {
        final String normRole = normalizeRole(role);
        if (normRole != null && !normRole.equals(canonicalProvider))
        {
            final String roleProviderModel = trimToNull(
                config.getProperty("neodymium.ai." + normRole + "." + canonicalProvider + ".model", null)
            );
            if (roleProviderModel != null)
            {
                return roleProviderModel;
            }
        }

        if (normRole != null)
        {
            final String roleModel = trimToNull(config.getProperty("neodymium.ai." + normRole + ".model", null));
            if (roleModel != null)
            {
                return roleModel;
            }
        }

        final String providerModel = trimToNull(config.getProperty("neodymium.ai." + canonicalProvider + ".model", null));
        if (providerModel != null)
        {
            return providerModel;
        }

        if (canonicalProvider.equals(resolveGlobalProvider(config)))
        {
            final String globalModel = trimToNull(config.getProperty("neodymium.ai.model", null));
            if (globalModel != null)
            {
                final boolean isShippedGeminiModelOnNonGoogleEndpoint = PROVIDER_OPENAI.equals(canonicalProvider)
                    && globalModel.toLowerCase(Locale.ROOT).startsWith("gemini-")
                    && !urlMatchesDomain(baseUrl, "googleapis.com");
                if (!isShippedGeminiModelOnNonGoogleEndpoint)
                {
                    return globalModel;
                }
            }
        }

        return defaultModel;
    }

    /**
     * Resolves custom HTTP headers configured under {@code neodymium.ai.<provider>.headers.<HeaderName>}
     * and overlaid by role-specific {@code neodymium.ai.<role>.headers.<HeaderName>} or
     * {@code neodymium.ai.<role>.<provider>.headers.<HeaderName>}.
     * Reads values through {@link AiConfiguration#getProperty(String, String)} so sensitive
     * {@code SessionData} entries are resolved cleanly rather than masked.
     *
     * @param config active AI configuration
     * @param role execution role
     * @param canonicalProvider canonical provider name
     * @param logger logger for invalid header diagnostics
     * @return unmodifiable map of header names to header values
     */
    static Map<String, String> resolveCustomHeaders(
        final AiConfiguration config,
        final String role,
        final String canonicalProvider,
        final Logger logger
    )
    {
        final Set<String> allKeys = new TreeSet<>(config.getAllProperties().keySet());
        for (final String sysKey : System.getProperties().stringPropertyNames())
        {
            if (sysKey.startsWith("neodymium.ai."))
            {
                allKeys.add(sysKey);
            }
        }

        final List<String> prefixes = new ArrayList<>();
        prefixes.add("neodymium.ai." + canonicalProvider + ".headers.");
        final String normRole = normalizeRole(role);
        if (normRole != null)
        {
            prefixes.add("neodymium.ai." + normRole + ".headers.");
            if (!normRole.equals(canonicalProvider))
            {
                prefixes.add("neodymium.ai." + normRole + "." + canonicalProvider + ".headers.");
            }
        }

        final Map<String, String> headers = new LinkedHashMap<>();
        for (final String prefix : prefixes)
        {
            for (final String key : allKeys)
            {
                if (key.startsWith(prefix) && key.length() > prefix.length())
                {
                    final String headerName = key.substring(prefix.length()).trim();
                    final String rawValue = config.getProperty(key, null);
                    if (headerName.isEmpty() || !isValidSecret(rawValue))
                    {
                        continue;
                    }
                    final String headerValue = rawValue.trim();
                    if (containsCrLf(headerName) || containsCrLf(headerValue))
                    {
                        if (logger != null)
                        {
                            logger.warn("Skipping custom LLM HTTP header '{}' because name or value contains CR/LF characters.", headerName);
                        }
                        continue;
                    }
                    headers.keySet().removeIf(existing -> existing.equalsIgnoreCase(headerName));
                    headers.put(headerName, headerValue);
                }
            }
        }

        return Collections.unmodifiableMap(headers);
    }

    private static boolean containsCrLf(final String text)
    {
        return text.indexOf('\r') >= 0 || text.indexOf('\n') >= 0;
    }

    /**
     * Recursively ensures JSON Schema {@code "type": "array"} nodes define an {@code "items"} schema,
     * required by strict Gemini, OpenAI, and Mistral tool parameter validators.
     *
     * @param node root or nested schema node (mutated in place if {@link ObjectNode})
     * @return the sanitized schema node
     */
    static JsonNode sanitizeSchema(final JsonNode node)
    {
        if (node == null)
        {
            return null;
        }
        if (node.isObject())
        {
            final ObjectNode obj = (ObjectNode) node;
            if ("array".equalsIgnoreCase(obj.path("type").asText()) && !obj.has("items"))
            {
                obj.putObject("items").put("type", "string");
            }
            obj.fields().forEachRemaining(entry -> sanitizeSchema(entry.getValue()));
        }
        else if (node.isArray())
        {
            for (final JsonNode child : node)
            {
                sanitizeSchema(child);
            }
        }
        return node;
    }

    /**
     * Converts Neodymium {@link ToolDefinition}s into sanitized LangChain4j {@link ToolSpecification}s.
     *
     * @param tools list of tool definitions (may be {@code null} or empty)
     * @param mapper Jackson mapper
     * @return list of converted tool specifications
     */
    static List<ToolSpecification> buildToolSpecifications(final List<ToolDefinition> tools, final ObjectMapper mapper)
    {
        if (tools == null || tools.isEmpty())
        {
            return Collections.emptyList();
        }
        final List<ToolSpecification> specs = new ArrayList<>(tools.size());
        for (final ToolDefinition td : tools)
        {
            final ObjectNode specJson = mapper.createObjectNode();
            specJson.put("name", td.name());
            specJson.put("description", td.description());
            if (td.parametersSchema() != null)
            {
                specJson.set("parameters", sanitizeSchema(td.parametersSchema().deepCopy()));
            }
            specs.add(ToolSpecification.fromJson(specJson.toString()));
        }
        return specs;
    }

    /**
     * Generates a random 9-character lowercase alphanumeric tool-call identifier compatible with
     * OpenAI, Gemini, vLLM, and Mistral's strict {@code [a-zA-Z0-9]{9}} constraint.
     *
     * @return 9-character alphanumeric identifier
     */
    static String generateAlphanumericToolCallId()
    {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 9);
    }

    /**
     * Derives a deterministic 9-character lowercase alphanumeric tool-call identifier from a seed
     * (such as a tool name) so synthetic history entries lacking explicit IDs remain paired across turns.
     *
     * @param seed fallback seed string
     * @return 9-character alphanumeric identifier
     */
    static String deterministicAlphanumericToolCallId(final String seed)
    {
        final String effectiveSeed = (seed != null && !seed.isBlank()) ? seed.trim() : "tool";
        return UUID.nameUUIDFromBytes(effectiveSeed.getBytes(StandardCharsets.UTF_8))
            .toString()
            .replace("-", "")
            .substring(0, 9);
    }

    static String normalizeWireToolCallId(
        final String rawId,
        final String fallbackSeed,
        final boolean normalizeSyntheticUuids,
        final boolean forceStrictAlphanumericToolIds
    )
    {
        final String trimmed = trimToNull(rawId);
        if (trimmed != null)
        {
            if (NINE_CHAR_ALPHANUMERIC.matcher(trimmed).matches())
            {
                return trimmed;
            }
            if (forceStrictAlphanumericToolIds
                || (normalizeSyntheticUuids && SYNTHETIC_UUID_PATTERN.matcher(trimmed).matches()))
            {
                return deterministicAlphanumericToolCallId(trimmed);
            }
            return trimmed;
        }
        return deterministicAlphanumericToolCallId(fallbackSeed);
    }

    /**
     * Builds a LangChain4j {@link ChatRequest} from a sanitized Neodymium {@link LlmRequest},
     * translating conversation messages, multimodal attachments, and sanitized tool specifications.
     *
     * @param request sanitized Neodymium LLM request
     * @param mapper Jackson mapper for JSON Schema sanitization
     * @param visionEnabled whether image attachments should be included
     * @param normalizeSyntheticUuids whether synthetic 36-char UUID tool-call IDs should be normalized
     * @param forceStrictAlphanumericToolIds whether all tool-call IDs should be normalized to 9-char alphanumeric IDs
     * @param assistantAttributesResolver optional callback supplying {@link AiMessage} attributes for tool-call turns
     * @param logger diagnostic logger
     * @return built LangChain4j {@link ChatRequest}
     */
    static ChatRequest buildChatRequest(
        final LlmRequest request,
        final ObjectMapper mapper,
        final boolean visionEnabled,
        final boolean normalizeSyntheticUuids,
        final boolean forceStrictAlphanumericToolIds,
        final Function<List<ToolCall>, Map<String, Object>> assistantAttributesResolver,
        final Logger logger
    )
    {
        final List<dev.langchain4j.data.message.ChatMessage> lcMessages = toLangChainMessages(
            request.messages(),
            request.attachments(),
            visionEnabled,
            normalizeSyntheticUuids,
            forceStrictAlphanumericToolIds,
            assistantAttributesResolver,
            logger
        );
        final List<ToolSpecification> toolSpecifications = buildToolSpecifications(request.tools(), mapper);
        final ChatRequest.Builder requestBuilder = ChatRequest.builder().messages(lcMessages);
        if (!toolSpecifications.isEmpty())
        {
            requestBuilder.toolSpecifications(toolSpecifications);
        }
        return requestBuilder.build();
    }

    /**
     * Maps Neodymium conversation messages and optional multimodal SUT attachments to LangChain4j messages.
     *
     * @param sourceMessages conversation messages
     * @param attachments SUT attachments for the latest user turn
     * @param visionEnabled whether image attachments should be transmitted
     * @param normalizeSyntheticUuids whether synthetic 36-char UUID tool-call IDs should be normalized to 9-char alphanumeric IDs
     * @param forceStrictAlphanumericToolIds whether all tool-call IDs should be normalized to 9-char alphanumeric IDs
     * @param assistantAttributesResolver optional callback supplying {@link AiMessage} attributes for tool-call turns
     * @param logger diagnostic logger
     * @return mapped LangChain4j messages
     */
    static List<dev.langchain4j.data.message.ChatMessage> toLangChainMessages(
        final List<ChatMessage> sourceMessages,
        final List<SutAttachment> attachments,
        final boolean visionEnabled,
        final boolean normalizeSyntheticUuids,
        final boolean forceStrictAlphanumericToolIds,
        final Function<List<ToolCall>, Map<String, Object>> assistantAttributesResolver,
        final Logger logger
    )
    {
        final List<dev.langchain4j.data.message.ChatMessage> lcMessages = new ArrayList<>(sourceMessages.size());
        final Map<String, Deque<String>> pendingNullIdToolQueues = new HashMap<>();
        int syntheticOrdinal = 0;

        int lastUserIndex = -1;
        for (int i = sourceMessages.size() - 1; i >= 0; i--)
        {
            if (sourceMessages.get(i).role() == Role.USER)
            {
                lastUserIndex = i;
                break;
            }
        }

        for (int i = 0; i < sourceMessages.size(); i++)
        {
            final ChatMessage msg = sourceMessages.get(i);
            final boolean isLastUser = (i == lastUserIndex);
            final int[] ordinalHolder = new int[] { syntheticOrdinal };
            lcMessages.add(toSingleLangChainMessage(
                msg,
                attachments,
                isLastUser,
                visionEnabled,
                normalizeSyntheticUuids,
                forceStrictAlphanumericToolIds,
                pendingNullIdToolQueues,
                ordinalHolder,
                assistantAttributesResolver,
                logger
            ));
            syntheticOrdinal = ordinalHolder[0];
        }

        return lcMessages;
    }

    private static dev.langchain4j.data.message.ChatMessage toSingleLangChainMessage(
        final ChatMessage msg,
        final List<SutAttachment> attachments,
        final boolean isLastUserMessage,
        final boolean visionEnabled,
        final boolean normalizeSyntheticUuids,
        final boolean forceStrictAlphanumericToolIds,
        final Map<String, Deque<String>> pendingNullIdToolQueues,
        final int[] syntheticOrdinalHolder,
        final Function<List<ToolCall>, Map<String, Object>> assistantAttributesResolver,
        final Logger logger
    )
    {
        return switch (msg.role())
        {
            case SYSTEM -> SystemMessage.from(msg.content() != null ? msg.content() : "");
            case USER ->
            {
                if (isLastUserMessage && attachments != null && !attachments.isEmpty())
                {
                    final List<Content> contents = new ArrayList<>();
                    if (msg.content() != null && !msg.content().isBlank())
                    {
                        contents.add(TextContent.from(msg.content()));
                    }
                    boolean loggedSkippedImage = false;
                    for (final SutAttachment attachment : attachments)
                    {
                        if (attachment.base64Data() != null)
                        {
                            final boolean isImage = attachment.mediaType() != null
                                && (attachment.mediaType().startsWith("image/") || "screenshot".equalsIgnoreCase(attachment.mediaType()));
                            if (isImage)
                            {
                                if (visionEnabled)
                                {
                                    final String mimeType = attachment.mediaType().startsWith("image/")
                                        ? attachment.mediaType()
                                        : "image/png";
                                    contents.add(ImageContent.from(attachment.base64Data(), mimeType));
                                }
                                else if (!loggedSkippedImage && logger != null)
                                {
                                    logger.warn("Skipping image attachment(s) because vision is disabled for this LLM provider.");
                                    loggedSkippedImage = true;
                                }
                            }
                            else
                            {
                                try
                                {
                                    final String decoded = new String(Base64.getDecoder().decode(attachment.base64Data()), StandardCharsets.UTF_8);
                                    contents.add(TextContent.from("\n--- Attachment: " + attachment.mediaType() + " ---\n" + decoded));
                                }
                                catch (final Exception e)
                                {
                                    contents.add(TextContent.from("\n--- [Unreadable Attachment: " + attachment.mediaType() + "] ---\n"));
                                }
                            }
                        }
                    }
                    if (contents.isEmpty())
                    {
                        yield UserMessage.from(msg.content() != null ? msg.content() : "");
                    }
                    yield UserMessage.from(contents);
                }
                yield UserMessage.from(msg.content() != null ? msg.content() : "");
            }
            case ASSISTANT ->
            {
                if (msg.hasToolCalls())
                {
                    final List<ToolExecutionRequest> requests = new ArrayList<>(msg.toolCalls().size());
                    for (final ToolCall tc : msg.toolCalls())
                    {
                        final String id;
                        if (trimToNull(tc.callId()) == null)
                        {
                            final String toolKey = (tc.toolName() != null && !tc.toolName().isBlank())
                                ? tc.toolName()
                                : "tool";
                            id = deterministicAlphanumericToolCallId(toolKey + "#" + (syntheticOrdinalHolder[0]++));
                            pendingNullIdToolQueues.computeIfAbsent(toolKey, k -> new ArrayDeque<>()).addLast(id);
                        }
                        else
                        {
                            id = normalizeWireToolCallId(
                                tc.callId(),
                                tc.toolName(),
                                normalizeSyntheticUuids,
                                forceStrictAlphanumericToolIds
                            );
                        }
                        final String args = tc.arguments() != null ? tc.arguments().toString() : "{}";
                        requests.add(ToolExecutionRequest.builder()
                            .id(id)
                            .name(tc.toolName())
                            .arguments(args)
                            .build());
                    }
                    final AiMessage.Builder builder = AiMessage.builder().toolExecutionRequests(requests);
                    if (msg.content() != null && !msg.content().isBlank())
                    {
                        builder.text(msg.content());
                    }
                    if (assistantAttributesResolver != null)
                    {
                        final Map<String, Object> attrs = assistantAttributesResolver.apply(msg.toolCalls());
                        if (attrs != null && !attrs.isEmpty())
                        {
                            builder.attributes(attrs);
                        }
                    }
                    yield builder.build();
                }
                yield AiMessage.from(msg.content() != null ? msg.content() : "");
            }
            case TOOL ->
            {
                final String name = (msg.toolName() != null && !msg.toolName().isBlank()) ? msg.toolName() : "tool";
                final String id;
                if (trimToNull(msg.toolCallId()) == null)
                {
                    final Deque<String> queued = pendingNullIdToolQueues.get(name);
                    if (queued != null && !queued.isEmpty())
                    {
                        id = queued.removeFirst();
                    }
                    else
                    {
                        id = deterministicAlphanumericToolCallId(name + "#" + (syntheticOrdinalHolder[0]++));
                    }
                }
                else
                {
                    id = normalizeWireToolCallId(
                        msg.toolCallId(),
                        name,
                        normalizeSyntheticUuids,
                        forceStrictAlphanumericToolIds
                    );
                }
                final String content = msg.content() != null ? msg.content() : "";
                yield ToolExecutionResultMessage.from(id, name, content);
            }
        };
    }

    /**
     * Parses LangChain4j {@link ToolExecutionRequest}s from an {@link AiMessage} into Neodymium {@link ToolCall}s.
     *
     * @param aiMsg response AI message (may be {@code null})
     * @param truncated whether the response ended with {@code FinishReason.LENGTH}
     * @param mapper Jackson mapper
     * @param onValidToolCall optional callback invoked with the resolved {@code callId} and request when non-truncated
     * @param logger diagnostic logger
     * @return parsed list of tool calls
     * @throws IOException if non-truncated tool arguments contain malformed JSON
     */
    static List<ToolCall> parseToolCalls(
        final AiMessage aiMsg,
        final boolean truncated,
        final ObjectMapper mapper,
        final BiConsumer<String, ToolExecutionRequest> onValidToolCall,
        final Logger logger
    ) throws IOException
    {
        final List<ToolCall> toolCalls = new ArrayList<>();
        if (aiMsg == null || !aiMsg.hasToolExecutionRequests())
        {
            return toolCalls;
        }

        for (final ToolExecutionRequest ter : aiMsg.toolExecutionRequests())
        {
            final String toolName = trimToNull(ter.name());
            if (toolName == null)
            {
                if (truncated)
                {
                    if (logger != null)
                    {
                        logger.debug("Skipping partial tool call with missing tool name on truncated LLM response (id='{}').",
                            ter.id());
                    }
                    continue;
                }
                throw new IOException("LLM returned a tool call with missing or blank tool name.");
            }

            final JsonNode parsedArgs;
            if (ter.arguments() != null && !ter.arguments().isBlank())
            {
                try
                {
                    parsedArgs = mapper.readTree(ter.arguments());
                }
                catch (final IOException parseEx)
                {
                    if (truncated)
                    {
                        if (logger != null)
                        {
                            logger.debug("Skipping partial tool-call arguments on truncated LLM response for '{}': {}",
                                toolName, parseEx.getMessage());
                        }
                        continue;
                    }
                    throw parseEx;
                }
            }
            else
            {
                parsedArgs = null;
            }
            final JsonNode argsNode = (parsedArgs != null && !parsedArgs.isNull())
                ? parsedArgs
                : mapper.createObjectNode();

            final String callId = (ter.id() != null && !ter.id().isBlank())
                ? ter.id()
                : generateAlphanumericToolCallId();
            if (!truncated && onValidToolCall != null)
            {
                onValidToolCall.accept(callId, ter);
            }
            toolCalls.add(new ToolCall(callId, toolName, argsNode));
        }

        return toolCalls;
    }

    /**
     * Steps down reasoning effort by one tier to reserve output token headroom on truncation retries.
     *
     * @param effort current reasoning effort tier
     * @return stepped-down reasoning effort tier
     */
    static ReasoningEffort stepDownReasoningEffort(final ReasoningEffort effort)
    {
        if (effort == null)
        {
            return ReasoningEffort.LOW;
        }
        return switch (effort)
        {
            case HIGH -> ReasoningEffort.MEDIUM;
            case MEDIUM -> ReasoningEffort.LOW;
            case LOW, OFF -> ReasoningEffort.OFF;
        };
    }

    /**
     * Sums token metrics across initial and retry attempts so total billed usage is preserved.
     *
     * @param first initial attempt token usage
     * @param second retry attempt token usage
     * @return combined token usage
     */
    static TokenUsage combineTokenUsage(final TokenUsage first, final TokenUsage second)
    {
        if (first == null)
        {
            return second;
        }
        if (second == null)
        {
            return first;
        }
        return new TokenUsage(
            first.inputTokenCount() + second.inputTokenCount(),
            first.outputTokenCount() + second.outputTokenCount(),
            first.totalTokenCount() + second.totalTokenCount(),
            first.cachedTokenCount() + second.cachedTokenCount()
        );
    }

    /**
     * Wraps a LangChain4j {@link HttpClientBuilder} with an asynchronous socket watchdog deadline
     * (configured read timeout + {@code llmWatchdogBufferSeconds}) and an optional outgoing request mutator,
     * preventing stalled sockets from deadlocking synchronous JDK {@code HttpClient} calls.
     *
     * @param configuredTimeout configured request timeout
     * @param delegateBuilder underlying HTTP client builder
     * @param config active AI configuration
     * @param fallbackTimeoutRole role used for fallback timeout resolution
     * @param providerLabel human-readable provider name for diagnostics
     * @param requestTransformer optional outgoing HTTP request mutator
     * @param logger diagnostic logger
     * @return decorated watchdog-enforcing {@link HttpClientBuilder}
     */
    static HttpClientBuilder createWatchdogHttpClientBuilder(
        final Duration configuredTimeout,
        final HttpClientBuilder delegateBuilder,
        final AiConfiguration config,
        final String fallbackTimeoutRole,
        final String providerLabel,
        final UnaryOperator<HttpRequest> requestTransformer,
        final Logger logger
    )
    {
        return new HttpClientBuilder()
        {
            private Duration readTimeout = configuredTimeout;

            @Override
            public Duration connectTimeout()
            {
                return delegateBuilder.connectTimeout();
            }

            @Override
            public HttpClientBuilder connectTimeout(final Duration timeout)
            {
                delegateBuilder.connectTimeout(timeout);
                return this;
            }

            @Override
            public Duration readTimeout()
            {
                return delegateBuilder.readTimeout();
            }

            @Override
            public HttpClientBuilder readTimeout(final Duration timeout)
            {
                if (timeout != null)
                {
                    this.readTimeout = timeout;
                }
                delegateBuilder.readTimeout(timeout);
                return this;
            }

            @Override
            public HttpClient build()
            {
                final HttpClient delegate = delegateBuilder.build();
                final Duration effectiveTimeout = (this.readTimeout != null && !this.readTimeout.isZero() && !this.readTimeout.isNegative())
                    ? this.readTimeout
                    : (configuredTimeout != null && !configuredTimeout.isZero() && !configuredTimeout.isNegative()
                        ? configuredTimeout
                        : Duration.ofSeconds(config.getTimeoutSeconds(fallbackTimeoutRole)));

                return new HttpClient()
                {
                    private HttpRequest transform(final HttpRequest request)
                    {
                        return requestTransformer != null ? requestTransformer.apply(request) : request;
                    }

                    @Override
                    public SuccessfulHttpResponse execute(final HttpRequest request)
                    {
                        final HttpRequest effectiveRequest = transform(request);
                        final int bufferSeconds = config.getLlmWatchdogBufferSeconds();
                        final Duration watchdogDeadline = effectiveTimeout.plusSeconds(bufferSeconds);
                        final CompletableFuture<SuccessfulHttpResponse> future = delegate.executeAsync(effectiveRequest);
                        try
                        {
                            return future.get(watchdogDeadline.toMillis(), TimeUnit.MILLISECONDS);
                        }
                        catch (final TimeoutException te)
                        {
                            future.cancel(true);
                            if (logger != null)
                            {
                                logger.warn("{} HTTP call timed out after {}s (watchdog aborted stalled socket; buffer: {}s). URL: {}",
                                    providerLabel, watchdogDeadline.toSeconds(), bufferSeconds, request.url());
                            }
                            throw new RetriableException(
                                providerLabel + " HTTP request timed out after " + watchdogDeadline.toSeconds()
                                    + " seconds (socket watchdog triggered)", te);
                        }
                        catch (final ExecutionException ee)
                        {
                            final Throwable cause = ee.getCause() != null ? ee.getCause() : ee;
                            if (cause instanceof final HttpException httpEx)
                            {
                                throw httpEx;
                            }
                            if (cause instanceof final RetriableException retriableEx)
                            {
                                throw retriableEx;
                            }
                            if (cause instanceof final RuntimeException runtimeEx)
                            {
                                throw runtimeEx;
                            }
                            throw new RuntimeException(providerLabel + " HTTP call failed: " + cause.getMessage(), cause);
                        }
                        catch (final InterruptedException ie)
                        {
                            future.cancel(true);
                            Thread.currentThread().interrupt();
                            throw new RuntimeException(providerLabel + " HTTP call interrupted", ie);
                        }
                    }

                    @Override
                    public CompletableFuture<SuccessfulHttpResponse> executeAsync(final HttpRequest request)
                    {
                        final HttpRequest effectiveRequest = transform(request);
                        final int bufferSeconds = config.getLlmWatchdogBufferSeconds();
                        final Duration watchdogDeadline = effectiveTimeout.plusSeconds(bufferSeconds);
                        final CompletableFuture<SuccessfulHttpResponse> future = delegate.executeAsync(effectiveRequest);

                        final CompletableFuture<SuccessfulHttpResponse> watchdogFuture = new CompletableFuture<>();
                        future.whenComplete((res, ex) ->
                        {
                            if (ex != null)
                            {
                                watchdogFuture.completeExceptionally(ex);
                            }
                            else
                            {
                                watchdogFuture.complete(res);
                            }
                        });

                        watchdogFuture.orTimeout(watchdogDeadline.toMillis(), TimeUnit.MILLISECONDS)
                            .whenComplete((res, ex) ->
                            {
                                if (ex instanceof TimeoutException)
                                {
                                    future.cancel(true);
                                    if (logger != null)
                                    {
                                        logger.warn("{} async HTTP call timed out after {}s (watchdog aborted stalled socket; buffer: {}s). URL: {}",
                                            providerLabel, watchdogDeadline.toSeconds(), bufferSeconds, request.url());
                                    }
                                }
                                else if (watchdogFuture.isCancelled())
                                {
                                    future.cancel(true);
                                }
                            });

                        return watchdogFuture;
                    }

                    @Override
                    public void execute(final HttpRequest request, final ServerSentEventListener listener)
                    {
                        delegate.execute(transform(request), listener);
                    }

                    @Override
                    public void execute(
                        final HttpRequest request,
                        final ServerSentEventParser parser,
                        final ServerSentEventListener listener
                    )
                    {
                        delegate.execute(transform(request), parser, listener);
                    }
                };
            }
        };
    }
}
