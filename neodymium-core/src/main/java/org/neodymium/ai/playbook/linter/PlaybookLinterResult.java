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
package org.neodymium.ai.playbook.linter;

import java.util.Collections;
import java.util.List;

/**
 * Encapsulates the complete result of a playbook pre-flight linting pass,
 * including advisory findings, execution success status, and error details.
 *
 * @param findings the list of advisory findings detected (never null)
 * @param successful whether the linter successfully invoked the LLM provider
 * @param errorMessage descriptive error message if execution failed, or null if successful
 * @param errorCode optional structured machine-readable error code (e.g. {@link #ERROR_CODE_API_KEY_MISSING})
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public record PlaybookLinterResult(
    List<PlaybookLinterFinding> findings,
    boolean successful,
    String errorMessage,
    String errorCode
)
{
    public static final String ERROR_CODE_API_KEY_MISSING = "API_KEY_MISSING";

    /**
     * Compact constructor validating and ensuring unmodifiable findings list.
     */
    public PlaybookLinterResult
    {
        findings = findings != null ? List.copyOf(findings) : Collections.emptyList();
    }

    /**
     * Backward-compatible constructor without structured error code.
     */
    public PlaybookLinterResult(final List<PlaybookLinterFinding> findings, final boolean successful, final String errorMessage)
    {
        this(findings, successful, errorMessage, null);
    }

    /**
     * Factory method creating a successful linter result.
     *
     * @param findings the detected findings
     * @return a successful PlaybookLinterResult
     */
    public static PlaybookLinterResult success(final List<PlaybookLinterFinding> findings)
    {
        return new PlaybookLinterResult(findings, true, null, null);
    }

    /**
     * Factory method creating a failed linter result.
     *
     * @param errorMessage description of the failure reason
     * @return a failed PlaybookLinterResult
     */
    public static PlaybookLinterResult failure(final String errorMessage)
    {
        return failure(errorMessage, null);
    }

    /**
     * Factory method creating a failed linter result with a structured error code.
     *
     * @param errorMessage description of the failure reason
     * @param errorCode    structured error code (may be null)
     * @return a failed PlaybookLinterResult
     */
    public static PlaybookLinterResult failure(final String errorMessage, final String errorCode)
    {
        return new PlaybookLinterResult(Collections.emptyList(), false, errorMessage, errorCode);
    }
}
