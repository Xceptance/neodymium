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
package org.neodymium.ai.report.upload;

import java.nio.file.Path;
import java.util.List;

/**
 * Immutable, lightweight upload task holding file path references rather than raw payload bytes
 * to prevent memory pressure when queueing large browser test artifacts.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
public final class ResultUploadTask
{
    public enum TaskType
    {
        START_RUN,
        EXECUTION,
        FINISH_RUN
    }

    private final TaskType type;
    private final String runId;
    private final String testLabel;
    private final String batchName;
    private final String environment;
    private final String triggerSource;
    private final String testClass;
    private final String areaName;
    private final Path executionJsonPath;
    private final Path attachmentRootDir;
    private final List<Path> attachmentPaths;

    private ResultUploadTask(
        final TaskType type,
        final String runId,
        final String testLabel,
        final String batchName,
        final String environment,
        final String triggerSource,
        final String areaName,
        final String testClass,
        final Path executionJsonPath,
        final Path attachmentRootDir,
        final List<Path> attachmentPaths)
    {
        this.type = type;
        this.runId = runId;
        this.testLabel = testLabel;
        this.batchName = batchName;
        this.environment = environment;
        this.triggerSource = triggerSource;
        this.areaName = areaName;
        this.testClass = testClass;
        this.executionJsonPath = executionJsonPath;
        this.attachmentRootDir = attachmentRootDir;
        this.attachmentPaths = attachmentPaths != null ? List.copyOf(attachmentPaths) : List.of();
    }

    public static ResultUploadTask startRun(
        final String runId,
        final String batchName,
        final String environment,
        final String triggerSource)
    {
        return new ResultUploadTask(
            TaskType.START_RUN,
            runId,
            runId,
            batchName,
            environment,
            triggerSource,
            null,
            null,
            null,
            null,
            List.of()
        );
    }

    public static ResultUploadTask execution(
        final String runId,
        final String testClass,
        final String testLabel,
        final Path executionJsonPath,
        final List<Path> attachmentPaths)
    {
        final Path defaultRoot = executionJsonPath != null ? executionJsonPath.getParent() : null;
        return execution(runId, null, testClass, testLabel, executionJsonPath, defaultRoot, attachmentPaths);
    }

    public static ResultUploadTask execution(
        final String runId,
        final String areaName,
        final String testClass,
        final String testLabel,
        final Path executionJsonPath,
        final Path attachmentRootDir,
        final List<Path> attachmentPaths)
    {
        return new ResultUploadTask(
            TaskType.EXECUTION,
            runId,
            testLabel,
            null,
            null,
            null,
            areaName,
            testClass,
            executionJsonPath,
            attachmentRootDir,
            attachmentPaths
        );
    }

    public static ResultUploadTask finishRun(final String runId)
    {
        return new ResultUploadTask(
            TaskType.FINISH_RUN,
            runId,
            runId,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            List.of()
        );
    }

    public TaskType getType()
    {
        return type;
    }

    public String getRunId()
    {
        return runId;
    }

    public String getTestLabel()
    {
        return testLabel;
    }

    public String getBatchName()
    {
        return batchName;
    }

    public String getEnvironment()
    {
        return environment;
    }

    public String getTriggerSource()
    {
        return triggerSource;
    }

    public String getAreaName()
    {
        return areaName;
    }

    public String getTestClass()
    {
        return testClass;
    }

    public Path getExecutionJsonPath()
    {
        return executionJsonPath;
    }

    public Path getAttachmentRootDir()
    {
        return attachmentRootDir;
    }

    public List<Path> getAttachmentPaths()
    {
        return attachmentPaths;
    }
}
