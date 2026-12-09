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
package com.xceptance.aura.core.dto;

/**
 * Clean domain DTO summarizing an available test playbook.
 *
 * @author AI-generated: Gemini 3.8 Flash
 * @author Xceptance GmbH 2026
 */
public class PlaybookSummaryDto
{
    private final String file;
    private final String fileName;
    private final int datasetCount;
    private final boolean hasError;
    private final String errorMessage;
    private final boolean executable;

    public PlaybookSummaryDto(
        final String file,
        final String fileName,
        final int datasetCount,
        final boolean hasError,
        final String errorMessage)
    {
        this(file, fileName, datasetCount, hasError, errorMessage, !hasError);
    }

    /**
     * Constructs a {@link PlaybookSummaryDto} with explicit executability state.
     *
     * @param file relative file path under test resources
     * @param fileName simple file name
     * @param datasetCount count of parsed datasets
     * @param hasError whether parsing failed with a YAML syntax error
     * @param errorMessage parse error message when {@code hasError} is true
     * @param executable whether the file contains executable steps
     */
    public PlaybookSummaryDto(
        final String file,
        final String fileName,
        final int datasetCount,
        final boolean hasError,
        final String errorMessage,
        final boolean executable)
    {
        this.file = file;
        this.fileName = fileName;
        this.datasetCount = datasetCount;
        this.hasError = hasError;
        this.errorMessage = errorMessage;
        this.executable = !hasError && executable;
    }

    public String getFile()
    {
        return file;
    }

    public String getFileName()
    {
        return fileName;
    }

    public int getDatasetCount()
    {
        return datasetCount;
    }

    public boolean isHasError()
    {
        return hasError;
    }

    public String getErrorMessage()
    {
        return errorMessage;
    }

    /**
     * Returns whether this playbook declares executable steps and can be run standalone.
     *
     * @return {@code true} if executable and free of syntax errors
     */
    public boolean isExecutable()
    {
        return executable;
    }
}
