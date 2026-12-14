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
     * When {@code reversibleKeys} is non-null, only keys in {@code reversibleKeys} (plus any secrets
     * legitimately masked in the trusted prompt prefix) receive reversible {@code [MASKED_VAR_key]} tokens;
     * all unreferenced secrets encountered in untrusted DOM state are redacted one-way to {@code [REDACTED]}.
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
                cleanPrompt = LlmSanitizerHelper.maskSensitiveValues(cleanPrompt, sensitiveMap, null, matchedInPrompt);
                if (matchedPromptKeysOut != null)
                {
                    matchedPromptKeysOut.addAll(matchedInPrompt);
                }
                matchedKeys.addAll(matchedInPrompt);
                cleanStateText = LlmSanitizerHelper.maskSensitiveValues(cleanStateText, sensitiveMap, null, matchedKeys);
            }
            else
            {
                final Set<String> matchedInPrompt = new LinkedHashSet<>();
                cleanPrompt = maskPromptPreservingEmbeddedDomRedaction(
                    cleanPrompt, sensitiveMap, effectiveReversible, matchedInPrompt);
                effectiveReversible.addAll(matchedInPrompt);
                if (matchedPromptKeysOut != null)
                {
                    matchedPromptKeysOut.addAll(matchedInPrompt);
                }
                cleanStateText = LlmSanitizerHelper.maskSensitiveValues(cleanStateText, sensitiveMap, effectiveReversible);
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
        // - Untrusted SUT DOM state gets one-way [REDACTED] redaction so DOM cannot inject unmask entries.
        cleanPrompt = LlmSanitizerHelper.maskPromptUrlCredentials(cleanPrompt, maskToVariableMap);
        cleanStateText = LlmSanitizerHelper.redactUrlCredentials(cleanStateText);

        return new SanitizedPayload(cleanPrompt, cleanStateText, maskToVariableMap);
    }

    static String maskPromptPreservingEmbeddedDomRedaction(
            final String prompt,
            final Map<String, String> sensitiveMap,
            final Set<String> reversibleKeys,
            final Set<String> matchedPromptKeysOut)
    {
        if (prompt == null || prompt.isEmpty() || sensitiveMap == null || sensitiveMap.isEmpty())
        {
            return prompt;
        }
        final int domIdx = prompt.indexOf(EMBEDDED_DOM_MARKER);
        if (domIdx < 0)
        {
            return LlmSanitizerHelper.maskSensitiveValues(prompt, sensitiveMap, null, matchedPromptKeysOut);
        }
        final String trustedPrefix = prompt.substring(0, domIdx);
        final String domSuffix = prompt.substring(domIdx);
        final Set<String> matchedPrefix = new LinkedHashSet<>();
        final String maskedPrefix = LlmSanitizerHelper.maskSensitiveValues(trustedPrefix, sensitiveMap, null, matchedPrefix);
        if (matchedPromptKeysOut != null)
        {
            matchedPromptKeysOut.addAll(matchedPrefix);
        }
        final Set<String> suffixReversible = new LinkedHashSet<>(reversibleKeys);
        suffixReversible.addAll(matchedPrefix);
        final String maskedSuffix = LlmSanitizerHelper.maskSensitiveValues(domSuffix, sensitiveMap, suffixReversible);
        return maskedPrefix + maskedSuffix;
    }
}
