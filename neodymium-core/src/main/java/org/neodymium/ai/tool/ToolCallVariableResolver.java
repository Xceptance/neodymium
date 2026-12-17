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
package org.neodymium.ai.tool;

import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.model.SessionData.DataEntry;
import org.neodymium.ai.model.UnresolvableVariableException;
import org.neodymium.ai.prompt.SanitizationContext;
import org.neodymium.ai.tool.ToolCallFieldWalker.FieldRole;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Utility for resolving session variable placeholders (e.g. {@code ${user.password}})
 * within {@link ToolCall} arguments just-in-time prior to tool execution, delegating recursive traversal
 * and schema classification to {@link ToolCallFieldWalker}.
 *
 * @author AI-generated: GPT-5.4
 * @author Xceptance GmbH 2026
 */
public final class ToolCallVariableResolver
{
    private static final Logger LOGGER = LoggerFactory.getLogger(ToolCallVariableResolver.class);

    private static final Pattern UNBRACKETED_VAR_PATTERN = Pattern.compile("(?<![\\w\\$])\\$([a-zA-Z_](?:[a-zA-Z0-9_.]*[a-zA-Z0-9_])?)");

    private ToolCallVariableResolver()
    {
    }

    /**
     * Normalizes unbracketed variable placeholders (e.g. {@code $password}) in the string into canonical
     * bracketed placeholders (e.g. {@code ${password}}) when the variable name matches an active entry
     * in the given {@link SessionData}.
     *
     * @param text        the original string
     * @param sessionData the active session data
     * @return the string with unbracketed known variables normalized to {@code ${varName}}
     */
    public static String normalizeUnbracketedVariables(final String text, final SessionData sessionData)
    {
        if (text == null || sessionData == null || !text.contains("$"))
        {
            return text;
        }

        final Matcher matcher = UNBRACKETED_VAR_PATTERN.matcher(text);
        if (!matcher.find())
        {
            return text;
        }

        final StringBuilder sb = new StringBuilder();
        int lastEnd = 0;
        matcher.reset();
        while (matcher.find())
        {
            final String candidate = matcher.group(1);
            String matchedKey = candidate;
            String trailingSuffix = "";

            while (!matchedKey.isEmpty() && sessionData.getEntry(matchedKey) == null)
            {
                final int lastDot = matchedKey.lastIndexOf('.');
                if (lastDot > 0)
                {
                    trailingSuffix = matchedKey.substring(lastDot) + trailingSuffix;
                    matchedKey = matchedKey.substring(0, lastDot);
                }
                else
                {
                    break;
                }
            }

            if (!matchedKey.isEmpty() && sessionData.getEntry(matchedKey) != null)
            {
                sb.append(text, lastEnd, matcher.start());
                sb.append("${").append(matchedKey).append("}").append(trailingSuffix);
                lastEnd = matcher.end();
            }
        }

        if (lastEnd == 0)
        {
            return text;
        }

        sb.append(text.substring(lastEnd));
        return sb.toString();
    }

    /**
     * Normalizes all unbracketed variable references in the tool call's arguments into canonical
     * {@code ${varName}} syntax against the supplied {@link SessionData}.
     *
     * @param call        the raw tool call
     * @param sessionData the session data holding active runtime variables
     * @return a new ToolCall with normalized argument placeholders, or the original call if no changes occurred
     */
    public static ToolCall normalizePlaceholders(final ToolCall call, final SessionData sessionData)
    {
        if (call == null || sessionData == null || call.arguments() == null || !call.arguments().isObject())
        {
            return call;
        }

        final String argsString = call.arguments().toString();
        if (!argsString.contains("$"))
        {
            return call;
        }

        return ToolCallFieldWalker.walkToolCall(call, (value, role, meta) ->
        {
            if (role == FieldRole.PROSE || meta.isVariableNameField() || meta.isScriptCode() || meta.isDomMetadata())
            {
                return value;
            }
            return normalizeUnbracketedVariables(value, sessionData);
        });
    }

    /**
     * Normalizes unbracketed {@code $varName} references and recovers bare sensitive placeholder keys
     * (e.g. {@code storefront.auth.password} -> {@code ${storefront.auth.password}}) in allow-listed
     * credential and text-entry tool arguments when the key was explicitly referenced as {@code ${key}} in the current
     * step instruction and resolves to a sensitive {@link SessionData} entry.
     *
     * @param call                    the raw tool call
     * @param sessionData             the session data holding active runtime variables and secrets
     * @param stepReferencedVariables variable names referenced via {@code ${...}} in the current step's instruction
     * @return a new ToolCall with normalized placeholders, or the original call if no changes occurred
     */
    public static ToolCall normalizePlaceholders(
            final ToolCall call,
            final SessionData sessionData,
            final Set<String> stepReferencedVariables)
    {
        final ToolCall baseNormalized = normalizePlaceholders(call, sessionData);
        if (baseNormalized == null
                || sessionData == null
                || stepReferencedVariables == null
                || stepReferencedVariables.isEmpty()
                || baseNormalized.toolName() == null
                || baseNormalized.arguments() == null
                || !baseNormalized.arguments().isObject())
        {
            return baseNormalized;
        }

        return ToolCallFieldWalker.walkToolCall(baseNormalized, (value, role, meta) ->
        {
            if (!meta.isBareSensitiveField() || meta.isScriptCode() || meta.isDomMetadata()
                || role == FieldRole.SELECTOR || value == null)
            {
                return value;
            }
            final String trimmed = value.trim();
            if (trimmed.isEmpty() || trimmed.contains("${") || !stepReferencedVariables.contains(trimmed))
            {
                return value;
            }
            final DataEntry entry = sessionData.getEntry(trimmed);
            if (entry != null && SanitizationContext.embedsSensitiveData(entry, sessionData))
            {
                LOGGER.warn("Recovered bare sensitive placeholder '{}' in tool '{}' parameter '{}' -> '{}'",
                    trimmed, baseNormalized.toolName(), meta.fieldName(), "${" + trimmed + "}");
                return "${" + trimmed + "}";
            }
            return value;
        });
    }

    /**
     * Resolves all variable references (e.g. {@code ${variableName}} and {@code $variableName}) in the given tool call's
     * arguments against the supplied {@link SessionData}.
     *
     * @param call        the raw or masked tool call
     * @param sessionData the session data holding active runtime variables and secrets
     * @return a new ToolCall with resolved argument values, or the original call if no changes occurred
     */
    public static ToolCall resolveVariables(final ToolCall call, final SessionData sessionData)
    {
        return resolveVariables(call, sessionData, false);
    }

    /**
     * Resolves non-sensitive variable references (e.g. {@code ${variableName}} and {@code $variableName})
     * in the given tool call's arguments against the supplied {@link SessionData} while keeping sensitive
     * placeholders unexpanded as {@code ${varName}}.
     *
     * @param call        the raw or masked tool call
     * @param sessionData the session data holding active runtime variables and secrets
     * @return a new ToolCall with non-sensitive argument values resolved, or the original call if no changes occurred
     */
    public static ToolCall resolveNonSensitiveVariables(final ToolCall call, final SessionData sessionData)
    {
        return resolveVariables(call, sessionData, true);
    }

    private static ToolCall resolveVariables(final ToolCall call, final SessionData sessionData, final boolean skipSensitive)
    {
        if (call == null || sessionData == null || call.arguments() == null || !call.arguments().isObject())
        {
            return call;
        }

        final String argsString = call.arguments().toString();
        if (!argsString.contains("$"))
        {
            return call;
        }

        return ToolCallFieldWalker.walkToolCall(call, (value, role, meta) ->
        {
            if (role == FieldRole.PROSE || meta.isVariableNameField() || meta.isDomMetadata())
            {
                return value;
            }
            if (meta.isScriptCode())
            {
                return value.contains("${") ? resolveString(value, sessionData, false, skipSensitive) : value;
            }

            final String normalized = normalizeUnbracketedVariables(value, sessionData);
            if (!normalized.contains("${"))
            {
                return normalized;
            }

            final String storeTargetVar = meta.storeTargetVar();
            if (meta.isStoreValueField() && storeTargetVar != null && normalized.contains("${" + storeTargetVar + "}"))
            {
                if (sessionData.get(storeTargetVar) == null)
                {
                    final Set<String> allKeys = sessionData.extractVariableNames(normalized);
                    for (final String varKey : allKeys)
                    {
                        if (!varKey.equals(storeTargetVar) && sessionData.get(varKey) == null)
                        {
                            throw new UnresolvableVariableException(varKey, normalized);
                        }
                    }
                    LOGGER.warn("Resolving available sibling variables while preserving unresolvable self-referential placeholder in store tool value '{}'",
                        normalized);
                    return resolveString(normalized, sessionData, true, skipSensitive);
                }
            }
            return resolveString(normalized, sessionData, false, skipSensitive);
        });
    }

    private static String resolveString(
            final String text,
            final SessionData sessionData,
            final boolean lenient,
            final boolean skipSensitive)
    {
        if (lenient)
        {
            return skipSensitive
                ? sessionData.resolveAvailableNonSensitiveVariables(text)
                : sessionData.resolveAvailableVariables(text);
        }
        return skipSensitive
            ? sessionData.resolveNonSensitiveVariables(text)
            : sessionData.resolveVariables(text);
    }
}
