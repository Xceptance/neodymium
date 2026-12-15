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
package org.neodymium.ai.prompt;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.neodymium.ai.executor.SutState;
import org.neodymium.ai.model.SessionData;

/**
 * Default implementation of {@link ContextSanitizer}.
 * Scans prompts and SUT state texts for raw secret values and replaces them
 * with format-preserving stand-in placeholders (e.g. "[MASKED_VAR_key]") for
 * step-referenced secrets or one-way {@code [REDACTED]} for unreferenced secrets
 * in untrusted SUT state.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public final class DefaultContextSanitizer implements ContextSanitizer
{
    static final String EMBEDDED_DOM_MARKER = "### Current Page State & Interactive Elements:";
    private static final List<String> EMBEDDED_UNTRUSTED_PAGE_MARKERS = List.of(
        EMBEDDED_DOM_MARKER,
        "### Current Page State:",
        "### Current Page:",
        "## Live SUT Probe Telemetry",
        "## Current DOM Context",
        "Current Page URL:",
        "Current Page Title:",
        "## Active Form Validation State",
        "Current simplified DOM state:"
    );

    /**
     * Constructs a default DefaultContextSanitizer.
     */
    public DefaultContextSanitizer()
    {
    }

    /**
     * Sanitizes raw prompt text and SUT state DOM content.
     * Replaces actual sensitive values with standardized "[MASKED_VAR_key]" placeholders
     * and maps each placeholder to its key reference.
     *
     * @param rawPrompt the raw compiled user or system prompt string
     * @param rawState the raw captured SUT state containing textual elements (e.g. DOM source)
     * @param data the active session variables map identifying which values are sensitive
     * @return the sanitized payload containing cleaned text and reverse value mappings
     */
    @Override
    public SanitizedPayload sanitize(final String rawPrompt, final SutState rawState, final SessionData data)
    {
        return sanitize(rawPrompt, rawState, data, null, null);
    }

    /**
     * Sanitizes raw prompt text and SUT state DOM content using optional step-scoped reversibility.
     * When {@code reversibleKeys} is non-null, trusted prompt text allows reversible
     * {@code [MASKED_VAR_key]} tokens for step-referenced keys and pre-resolved non-trivial secrets while
     * blocking short/trivial unreferenced secret promotion, and untrusted embedded page/DOM sections
     * ({@code ### Current Page:}, {@code ### Current Page State:},
     * {@code ### Current Page State & Interactive Elements:}) and SUT DOM state strictly redact all
     * unreferenced secrets one-way to {@code [REDACTED]}.
     *
     * @param rawPrompt the raw compiled user or system prompt string
     * @param rawState the raw captured SUT state containing textual elements
     * @param data the active session variables container
     * @param reversibleKeys optional set of step-referenced sensitive variable keys, or {@code null} for legacy mode
     * @param matchedPromptKeysOut optional set receiving sensitive keys matched in the trusted prompt prefix
     * @return the sanitized payload containing cleaned text and reverse variable mappings
     */
    public SanitizedPayload sanitize(
            final String rawPrompt,
            final SutState rawState,
            final SessionData data,
            final Set<String> reversibleKeys,
            final Set<String> matchedPromptKeysOut)
    {
        return sanitize(
            rawPrompt,
            rawState,
            data,
            reversibleKeys,
            matchedPromptKeysOut,
            LlmSanitizerHelper.collectKnownPlaceholderKeys(data, null)
        );
    }

    SanitizedPayload sanitize(
            final String rawPrompt,
            final SutState rawState,
            final SessionData data,
            final Set<String> reversibleKeys,
            final Set<String> matchedPromptKeysOut,
            final Set<String> knownPlaceholderKeys)
    {
        return sanitize(
            rawPrompt,
            rawState,
            data,
            reversibleKeys,
            matchedPromptKeysOut,
            knownPlaceholderKeys,
            true
        );
    }

    SanitizedPayload sanitize(
            final String rawPrompt,
            final SutState rawState,
            final SessionData data,
            final Set<String> reversibleKeys,
            final Set<String> matchedPromptKeysOut,
            final Set<String> knownPlaceholderKeys,
            final boolean allowPrefixSecretPromotion)
    {
        String cleanPrompt = rawPrompt == null ? "" : rawPrompt;
        String cleanStateText = (rawState == null || rawState.getTextContent() == null) ? "" : rawState.getTextContent();
        final Map<String, String> maskToVariableMap = new HashMap<>();

        if (data != null)
        {
            final Map<String, String> sensitiveMap = data.getRawSensitiveData();
            final Set<String> effectiveReversible = reversibleKeys != null ? new LinkedHashSet<>(reversibleKeys) : null;
            final Set<String> matchedKeys = new LinkedHashSet<>();

            if (reversibleKeys == null)
            {
                final Set<String> matchedInPrompt = new LinkedHashSet<>();
                cleanPrompt = LlmSanitizerHelper.maskSensitiveValues(
                    cleanPrompt, sensitiveMap, null, matchedInPrompt, knownPlaceholderKeys);
                if (matchedPromptKeysOut != null)
                {
                    matchedPromptKeysOut.addAll(matchedInPrompt);
                }
                matchedKeys.addAll(matchedInPrompt);
                cleanStateText = LlmSanitizerHelper.maskSensitiveValues(
                    cleanStateText, sensitiveMap, null, matchedKeys, knownPlaceholderKeys);
            }
            else
            {
                final Set<String> matchedInPrompt = new LinkedHashSet<>();
                cleanPrompt = maskPromptPreservingEmbeddedDomRedaction(
                    cleanPrompt, sensitiveMap, effectiveReversible, matchedInPrompt, knownPlaceholderKeys, allowPrefixSecretPromotion);
                effectiveReversible.addAll(matchedInPrompt);
                if (matchedPromptKeysOut != null)
                {
                    matchedPromptKeysOut.addAll(matchedInPrompt);
                }
                cleanStateText = LlmSanitizerHelper.maskSensitiveValues(
                    cleanStateText, sensitiveMap, effectiveReversible, null, knownPlaceholderKeys);
            }

            for (final Map.Entry<String, String> entry : sensitiveMap.entrySet())
            {
                final String varKey = entry.getKey();
                final String secretValue = entry.getValue();

                if (secretValue != null && !secretValue.isEmpty()
                        && (effectiveReversible == null
                                ? (matchedKeys.contains(varKey)
                                    || data.getStaticEntries().containsKey(varKey)
                                    || data.getDynamicEntries().containsKey(varKey)
                                    || cleanPrompt.contains("[MASKED_VAR_" + varKey + "]")
                                    || cleanStateText.contains("[MASKED_VAR_" + varKey + "]"))
                                : effectiveReversible.contains(varKey)))
                {
                    final String maskPlaceholder = "[MASKED_VAR_" + varKey + "]";
                    maskToVariableMap.put(maskPlaceholder, "${" + varKey + "}");
                }
            }
        }

        // Defense-in-depth for inline URL credentials (scheme://user:password@host):
        // - Trusted user prompts get reversible [MASKED_URL_PASSWORD_N] tokens so navigate(...) execution succeeds.
        // - Untrusted embedded page sections and SUT DOM state get one-way [REDACTED] redaction so DOM cannot inject unmask entries.
        cleanPrompt = allowPrefixSecretPromotion
            ? maskPromptUrlCredentialsPreservingUntrustedRedaction(cleanPrompt, maskToVariableMap)
            : LlmSanitizerHelper.redactUrlCredentials(cleanPrompt);
        cleanStateText = LlmSanitizerHelper.redactUrlCredentials(cleanStateText);

        return new SanitizedPayload(cleanPrompt, cleanStateText, maskToVariableMap);
    }

    static int findEmbeddedUntrustedPageIndex(final String prompt)
    {
        if (prompt == null || prompt.isEmpty())
        {
            return -1;
        }
        int earliest = -1;
        for (final String marker : EMBEDDED_UNTRUSTED_PAGE_MARKERS)
        {
            final int idx = prompt.indexOf(marker);
            if (idx >= 0 && (earliest < 0 || idx < earliest))
            {
                earliest = idx;
            }
        }
        return earliest;
    }

    static String maskPromptPreservingEmbeddedDomRedaction(
            final String prompt,
            final Map<String, String> sensitiveMap,
            final Set<String> reversibleKeys,
            final Set<String> matchedPromptKeysOut)
    {
        return maskPromptPreservingEmbeddedDomRedaction(prompt, sensitiveMap, reversibleKeys, matchedPromptKeysOut, null);
    }

    static String maskPromptPreservingEmbeddedDomRedaction(
            final String prompt,
            final Map<String, String> sensitiveMap,
            final Set<String> reversibleKeys,
            final Set<String> matchedPromptKeysOut,
            final Set<String> knownPlaceholderKeys)
    {
        return maskPromptPreservingEmbeddedDomRedaction(
            prompt, sensitiveMap, reversibleKeys, matchedPromptKeysOut, knownPlaceholderKeys, true);
    }

    static String maskPromptPreservingEmbeddedDomRedaction(
            final String prompt,
            final Map<String, String> sensitiveMap,
            final Set<String> reversibleKeys,
            final Set<String> matchedPromptKeysOut,
            final Set<String> knownPlaceholderKeys,
            final boolean allowPrefixSecretPromotion)
    {
        if (prompt == null || prompt.isEmpty() || sensitiveMap == null || sensitiveMap.isEmpty())
        {
            return prompt;
        }
        if (reversibleKeys == null)
        {
            return LlmSanitizerHelper.maskSensitiveValues(
                prompt, sensitiveMap, null, matchedPromptKeysOut, knownPlaceholderKeys);
        }
        if (!allowPrefixSecretPromotion)
        {
            return LlmSanitizerHelper.maskSensitiveValues(
                prompt, sensitiveMap, reversibleKeys, null, knownPlaceholderKeys);
        }
        final int untrustedIdx = findEmbeddedUntrustedPageIndex(prompt);
        if (untrustedIdx == 0)
        {
            return LlmSanitizerHelper.maskSensitiveValues(
                prompt, sensitiveMap, reversibleKeys, null, knownPlaceholderKeys);
        }
        final Set<String> prefixReversible = buildTrustedPrefixReversibleKeys(sensitiveMap, reversibleKeys);
        if (untrustedIdx < 0)
        {
            return LlmSanitizerHelper.maskSensitiveValues(
                prompt, sensitiveMap, prefixReversible, matchedPromptKeysOut, knownPlaceholderKeys);
        }
        final String trustedPrefix = prompt.substring(0, untrustedIdx);
        final String untrustedSuffix = prompt.substring(untrustedIdx);
        final Set<String> matchedPrefix = new LinkedHashSet<>();
        final String maskedPrefix = LlmSanitizerHelper.maskSensitiveValues(
            trustedPrefix, sensitiveMap, prefixReversible, matchedPrefix, knownPlaceholderKeys);
        if (matchedPromptKeysOut != null)
        {
            matchedPromptKeysOut.addAll(matchedPrefix);
        }
        final Set<String> suffixReversible = new LinkedHashSet<>(reversibleKeys);
        suffixReversible.addAll(matchedPrefix);
        final String maskedSuffix = LlmSanitizerHelper.maskSensitiveValues(
            untrustedSuffix, sensitiveMap, suffixReversible, null, knownPlaceholderKeys);
        return maskedPrefix + maskedSuffix;
    }

    private static Set<String> buildTrustedPrefixReversibleKeys(
            final Map<String, String> sensitiveMap,
            final Set<String> baseReversibleKeys)
    {
        final Set<String> prefixReversible = new LinkedHashSet<>(baseReversibleKeys);
        for (final Map.Entry<String, String> entry : sensitiveMap.entrySet())
        {
            final String key = entry.getKey();
            final String val = entry.getValue();
            if (key != null && LlmSanitizerHelper.isNonTrivialSecret(val))
            {
                prefixReversible.add(key);
            }
        }
        return prefixReversible;
    }

    static String maskPromptUrlCredentialsPreservingUntrustedRedaction(
            final String prompt,
            final Map<String, String> maskToValueMap)
    {
        if (prompt == null || prompt.isEmpty())
        {
            return prompt;
        }
        final int untrustedIdx = findEmbeddedUntrustedPageIndex(prompt);
        if (untrustedIdx < 0)
        {
            return LlmSanitizerHelper.maskPromptUrlCredentials(prompt, maskToValueMap);
        }
        if (untrustedIdx == 0)
        {
            return LlmSanitizerHelper.redactUrlCredentials(prompt);
        }
        final String trustedPrefix = prompt.substring(0, untrustedIdx);
        final String untrustedSuffix = prompt.substring(untrustedIdx);
        return LlmSanitizerHelper.maskPromptUrlCredentials(trustedPrefix, maskToValueMap)
            + LlmSanitizerHelper.redactUrlCredentials(untrustedSuffix);
    }
}
