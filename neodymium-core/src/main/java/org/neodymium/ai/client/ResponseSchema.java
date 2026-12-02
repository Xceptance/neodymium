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

/**
 * Enum representing the expected/enforced response formats returned by the LLM providers.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public enum ResponseSchema
{
    /** Concrete list of target execution actions (usually parsed into an Action list). */
    ACTIONS,

    /** Verification outcome assertions (pass/fail status with validation explanation). */
    ASSERTION,

    /** Quality judge second-opinion validation outcome. */
    JUDGE,

    /** Free-form raw text response. */
    TEXT,

    /** Upfront playbook pre-flight quality findings. */
    LINTER;

    /**
     * Resolves the maximum output token limit ceiling appropriate for the specified response schema.
     * Defaults leave sufficient headroom for thinking/reasoning tokens on thinking models (such as Gemini)
     * while staying within standard model output ceilings (e.g., 16,384 tokens on GPT-4o).
     *
     * @param schema the expected response schema, or null for default text
     * @return the default max output token limit
     */
    public static int resolveMaxOutputTokens(final ResponseSchema schema)
    {
        if (schema == null)
        {
            return 8192;
        }

        return switch (schema)
        {
            case JUDGE, TEXT -> 8192;
            case ACTIONS, ASSERTION, LINTER -> 16384;
        };
    }

    /**
     * Resolves the default provider-neutral reasoning effort tier for the specified response schema.
     *
     * @param schema the expected response schema, or null for default
     * @return the resolved ReasoningEffort
     */
    public static ReasoningEffort resolveReasoningEffort(final ResponseSchema schema)
    {
        if (schema == null)
        {
            return ReasoningEffort.MEDIUM;
        }

        return switch (schema)
        {
            case JUDGE, TEXT, LINTER -> ReasoningEffort.MEDIUM;
            case ACTIONS, ASSERTION -> ReasoningEffort.HIGH;
        };
    }
}
