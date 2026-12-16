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
package com.xceptance.neodymium.ai.console;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.neodymium.util.TagUtils;

import org.neodymium.ai.action.Action;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.config.ExecutionMode;
import org.openqa.selenium.HasCapabilities;
import org.openqa.selenium.WebDriver;

import com.codeborne.selenide.WebDriverRunner;
import com.xceptance.neodymium.aura.AuraFileService;
import com.xceptance.neodymium.util.Neodymium;
import org.neodymium.ai.model.Playbook;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.pipeline.StepStats;
import org.neodymium.ai.playbook.linter.PlaybookLinterFinding;
import org.neodymium.ai.prompt.VerificationResult;
import org.neodymium.ai.report.SystemPromptDeduplicator;
import org.neodymium.ai.report.TestExecutionReport;
import org.neodymium.ai.report.TestExecutionReport.CategoryTokenUsage;
import org.neodymium.ai.report.TestExecutionReport.ReportActionEntry;
import org.neodymium.ai.report.TestExecutionReport.ReportLlmCallEntry;
import org.neodymium.ai.report.TestExecutionReport.ReportMetrics;
import org.neodymium.ai.report.TestExecutionReport.ReportScreenshotEntry;
import org.neodymium.ai.report.TestExecutionReport.ReportStepEntry;
import org.neodymium.ai.runner.StateMachineRunner;
import org.neodymium.ai.session.AiSession;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Utility serializing active {@link AiSession} and {@link ExecutionContext} state into
 * the JSON format expected by the Interactive Console UI ({@code interactive_console.js}).
 *
 * @author AI-generated: Gemini 3.6 Flash
 * @author Xceptance GmbH 2026
 */
public final class InteractiveStateBuilder
{
    private static final Gson GSON = new Gson();

    private InteractiveStateBuilder()
    {
    }

    /**
     * Builds a minified state JSON string from the given session, execution context, and current step index.
     *
     * @param session the active AI session
     * @param context the thread-isolated execution context
     * @param runId the active test run identifier
     * @param activeStepIndex index of the currently active step
     * @param runnerStatus overall run status string ("running", "paused", "passed", "failed")
     * @return state JSON string
     */
    public static String buildStateJson(
        final AiSession session,
        final ExecutionContext context,
        final String runId,
        final int activeStepIndex,
        final String runnerStatus
    )
    {
        return buildStateJson(session, context, runId, activeStepIndex, runnerStatus, null);
    }

    public static String buildStateJson(
        final AiSession session,
        final ExecutionContext context,
        final String runId,
        final int activeStepIndex,
        final String runnerStatus,
        final String pauseId
    )
    {
        final TestExecutionReport report = context != null
            ? (TestExecutionReport) context.getTransientData().get("testExecutionReport")
            : null;
        return buildStateJson(session, context, runId, activeStepIndex, runnerStatus, pauseId, report);
    }

    public static String buildStateJson(
        final AiSession session,
        final ExecutionContext context,
        final String runId,
        final int activeStepIndex,
        final String runnerStatus,
        final String pauseId,
        final TestExecutionReport report
    )
    {
        final TestExecutionReport execReport = report != null
            ? report
            : (context != null ? (TestExecutionReport) context.getTransientData().get("testExecutionReport") : null);

        final JsonObject state = new JsonObject();
        state.addProperty("runId", runId != null ? runId : "live-run");
        state.addProperty("status", runnerStatus != null ? runnerStatus : "running");
        state.addProperty("currentStepIndex", activeStepIndex);
        if (pauseId != null && !pauseId.isEmpty())
        {
            state.addProperty("pauseId", pauseId);
        }

        // Test Info metadata
        final JsonArray tags = new JsonArray();
        if (context != null)
        {
            final String testClass = (String) context.getTransientData().get("testClass");
            final String testMethod = (String) context.getTransientData().get("testMethod");
            String datasetLabel = (String) context.getTransientData().get(ExecutionContext.KEY_ACTIVE_DATASET_LABEL);
            if (datasetLabel == null || datasetLabel.isEmpty())
            {
                datasetLabel = (String) context.getTransientData().get("datasetLabel");
            }
            if (datasetLabel == null || datasetLabel.isEmpty())
            {
                datasetLabel = (String) context.getTransientData().get("datasetId");
            }
            final String yamlSource = (String) context.getTransientData().get("yamlSource");
            final String playbookFileRaw = (String) context.getTransientData().get("playbookFile");
            final String playbookRecordingFile = (String) context.getTransientData().get("playbookRecordingFile");
            final String playbookFile = playbookFileRaw != null ? playbookFileRaw : yamlSource;
            final String simpleClass = testClass != null && testClass.contains(".") ? testClass.substring(testClass.lastIndexOf('.') + 1) : testClass;

            String testName = (String) context.getTransientData().get("testName");
            if (testName == null || testName.isEmpty())
            {
                if (playbookFile != null && !playbookFile.isEmpty())
                {
                    testName = playbookFile + (datasetLabel != null && !datasetLabel.isEmpty() ? " · " + datasetLabel : "");
                }
                else if (simpleClass != null)
                {
                    testName = simpleClass + (datasetLabel != null && !datasetLabel.isEmpty() ? " · " + datasetLabel : "");
                }
                else
                {
                    testName = "Live Test Run";
                }
            }
            state.addProperty("testName", testName);

            if (playbookFile != null)
            {
                state.addProperty("playbookFile", playbookFile);
            }
            if (playbookRecordingFile != null)
            {
                state.addProperty("playbookRecordingFile", playbookRecordingFile);
            }
            final String playbookContent = (String) context.getTransientData().get("playbookContent");
            if (playbookContent != null && !playbookContent.isEmpty())
            {
                state.addProperty("playbookContent", playbookContent);
            }
            if (testClass != null)
            {
                state.addProperty("testClass", testClass);
                if (simpleClass != null)
                {
                    state.addProperty("simpleClassName", simpleClass);
                }
                state.addProperty("testFile", testClass + (testMethod != null ? "#" + testMethod : ""));
            }
            if (testMethod != null && !testMethod.isEmpty())
            {
                state.addProperty("testMethod", testMethod);
            }

            if (datasetLabel != null && !datasetLabel.isEmpty())
            {
                state.addProperty("title", datasetLabel);
                state.addProperty("testId", datasetLabel);
                state.addProperty("datasetId", datasetLabel);
            }
            else if (testName != null && !testName.isEmpty())
            {
                state.addProperty("title", testName);
            }
            else
            {
                state.addProperty("title", "Default");
            }

            @SuppressWarnings("unchecked")
            final Map<String, List<String>> transientTags = context != null
                ? (Map<String, List<String>>) context.getTransientData().get("variationTags")
                : null;
            final Map<String, List<String>> cliOverrides = TagUtils.getSystemPropertyOverrides();
            final Map<String, List<String>> variationTags = new LinkedHashMap<>();
            if (transientTags != null)
            {
                variationTags.putAll(transientTags);
            }
            if (cliOverrides != null && !cliOverrides.isEmpty())
            {
                for (final Map.Entry<String, List<String>> cliEntry : cliOverrides.entrySet())
                {
                    variationTags.put(cliEntry.getKey(), cliEntry.getValue());
                }
            }
            final String sysBatch = System.getProperty("batchName", System.getProperty("neodymium.batchName", null));
            if (sysBatch != null && !sysBatch.isBlank() && !"Default".equalsIgnoreCase(sysBatch.trim()) && !"Unknown".equalsIgnoreCase(sysBatch.trim()) && !"Queue".equalsIgnoreCase(sysBatch.trim()))
            {
                final String cleanBatch = sysBatch.trim();
                if (!variationTags.containsKey("Suite") && !variationTags.containsKey("suite") && !variationTags.containsKey("batch"))
                {
                    variationTags.put("Suite", List.of(cleanBatch));
                }
                state.addProperty("batchName", cleanBatch);
            }

            String extractedArea = null;
            String extractedSubArea = null;
            if (!variationTags.isEmpty())
            {
                final JsonObject tagsObj = new JsonObject();
                for (final Map.Entry<String, List<String>> entry : variationTags.entrySet())
                {
                    final JsonArray arr = new JsonArray();
                    for (final String v : entry.getValue())
                    {
                        arr.add(v);
                    }
                    tagsObj.add(entry.getKey(), arr);
                    if (extractedArea == null && "area".equalsIgnoreCase(entry.getKey()) && entry.getValue() != null && !entry.getValue().isEmpty())
                    {
                        final String primary = entry.getValue().get(0);
                        if (primary != null && !primary.isBlank())
                        {
                            final String trimmed = primary.trim();
                            extractedArea = trimmed.startsWith("@") ? trimmed : "@" + trimmed;
                        }
                        if (entry.getValue().size() > 1)
                        {
                            final String secondary = entry.getValue().get(1);
                            if (secondary != null && !secondary.isBlank())
                            {
                                final String trimmedSec = secondary.trim();
                                extractedSubArea = trimmedSec.startsWith("@") ? trimmedSec : "@" + trimmedSec;
                            }
                        }
                    }
                }
                state.add("tags", tagsObj);
            }

            if (playbookFile != null && !playbookFile.isBlank() && (extractedArea == null || extractedSubArea == null))
            {
                final List<String> fileAreas = AuraFileService.extractAreaTagsFromFileSystem(playbookFile);
                if (!fileAreas.isEmpty())
                {
                    if (extractedArea == null)
                    {
                        extractedArea = fileAreas.get(0).trim();
                    }
                    if (extractedSubArea == null && fileAreas.size() > 1)
                    {
                        extractedSubArea = fileAreas.get(1).trim();
                    }
                }
            }

            if (extractedArea != null && !state.has("areaName"))
            {
                state.addProperty("areaName", extractedArea);
            }
            if (extractedSubArea != null && !state.has("subArea"))
            {
                state.addProperty("subArea", extractedSubArea);
            }

            if (testClass != null)
            {
                tags.add(simpleClass);
            }
            if (testMethod != null)
            {
                tags.add(testMethod);
            }
            if (datasetLabel != null && !datasetLabel.isEmpty())
            {
                tags.add("Dataset: " + datasetLabel);
            }
        }
        state.add("junitTags", tags);

        // Browser information
        String browser = context != null ? (String) context.getTransientData().get("browser") : null;
        if (browser == null || browser.isEmpty())
        {
            try
            {
                browser = Neodymium.getBrowserProfileName();
            }
            catch (final Throwable ignored)
            {
            }
        }
        if (browser == null || browser.isEmpty())
        {
            try
            {
                browser = Neodymium.getBrowserName();
            }
            catch (final Throwable ignored)
            {
            }
        }
        if (browser == null || browser.isEmpty())
        {
            if (WebDriverRunner.hasWebDriverStarted())
            {
                try
                {
                    final WebDriver webDriver = WebDriverRunner.getWebDriver();
                    if (webDriver instanceof HasCapabilities capabilities)
                    {
                        browser = capabilities.getCapabilities().getBrowserName();
                    }
                }
                catch (final Throwable ignored)
                {
                }
            }
        }

        if (browser != null && !browser.isEmpty())
        {
            state.addProperty("browser", browser);
        }

        // Execution mode
        Object modeObj = context != null ? context.getTransientData().get(ExecutionContext.KEY_EXECUTION_MODE) : null;
        if (modeObj == null && context != null)
        {
            modeObj = context.getTransientData().get("executionMode");
        }
        if (modeObj == null)
        {
            try
            {
                modeObj = AiConfiguration.getInstance().getExecutionMode();
            }
            catch (final Throwable ignored)
            {
            }
        }
        if (modeObj != null)
        {
            final String modeStr = modeObj.toString();
            state.addProperty("executionMode", modeStr);
        }

        // Test execution start time
        final long testStartTimeMs = context != null ? context.getStartTimeMs() : System.currentTimeMillis();
        state.addProperty("startTime", Instant.ofEpochMilli(testStartTimeMs).toString());

        // Execution thread name for multi-threaded timeline lane grouping
        final String executionThreadName = (context != null && context.getThreadName() != null && !context.getThreadName().isBlank())
            ? context.getThreadName()
            : Thread.currentThread().getName();
        if (executionThreadName != null && !executionThreadName.isBlank())
        {
            state.addProperty("threadName", executionThreadName);
        }

        // Data bindings from SessionData
        if (context != null && context.getSessionData() != null)
        {
            final JsonObject bindings = new JsonObject();
            for (final Map.Entry<String, String> entry : context.getSessionData().getAllVariables().entrySet())
            {
                bindings.addProperty(entry.getKey(), entry.getValue());
            }
            state.add("dataBindings", bindings);

            final JsonObject localBindings = new JsonObject();
            for (final Map.Entry<String, String> entry : context.getSessionData().getStaticDataVariables().entrySet())
            {
                localBindings.addProperty(entry.getKey(), entry.getValue());
            }
            state.add("localDataBindings", localBindings);
        }

        // Playbook steps block
        final JsonObject blocks = new JsonObject();
        final JsonArray beforeArray = new JsonArray();
        final JsonArray stepsArray = new JsonArray();
        final JsonArray afterArray = new JsonArray();

        if (context != null)
        {
            @SuppressWarnings("unchecked")
            List<PlaybookStep> beforeSteps = (List<PlaybookStep>) context.getTransientData().get("playbook.beforeSteps");
            if (beforeSteps == null)
            {
                final Object pbObj = context.getTransientData().get(ExecutionContext.KEY_PLAYBOOK);
                if (pbObj instanceof Playbook pb && !pb.getBeforeSteps().isEmpty())
                {
                    beforeSteps = pb.getBeforeSteps();
                }
            }
            @SuppressWarnings("unchecked")
            final List<PlaybookStep> mainSteps = (List<PlaybookStep>) context.getTransientData().get("playbook.mainSteps");
            @SuppressWarnings("unchecked")
            final List<PlaybookStep> sessionSteps = (List<PlaybookStep>) context.getTransientData().get("playbook.steps");

            List<PlaybookStep> playbookSteps;
            if (mainSteps != null && !mainSteps.isEmpty())
            {
                if (sessionSteps != null && !sessionSteps.isEmpty())
                {
                    final Set<PlaybookStep> seen = Collections.newSetFromMap(new IdentityHashMap<>());
                    final List<PlaybookStep> merged = new ArrayList<>();
                    for (final PlaybookStep s : sessionSteps)
                    {
                        if (s != null && seen.add(s))
                        {
                            merged.add(s);
                        }
                    }
                    for (final PlaybookStep s : mainSteps)
                    {
                        if (s != null && seen.add(s))
                        {
                            merged.add(s);
                        }
                    }
                    playbookSteps = merged;
                }
                else
                {
                    playbookSteps = mainSteps;
                }
            }
            else if (sessionSteps != null && !sessionSteps.isEmpty())
            {
                playbookSteps = sessionSteps;
            }
            else
            {
                final Object pbObj = context.getTransientData().get(ExecutionContext.KEY_PLAYBOOK);
                if (pbObj instanceof Playbook pb)
                {
                    playbookSteps = pb.getSteps();
                }
                else
                {
                    playbookSteps = null;
                }
            }
            @SuppressWarnings("unchecked")
            final List<PlaybookStep> flatSteps = (List<PlaybookStep>) context.getTransientData().get("playbook.flatSteps");
            @SuppressWarnings("unchecked")
            List<PlaybookStep> afterSteps = (List<PlaybookStep>) context.getTransientData().get("playbook.afterSteps");
            if (afterSteps == null)
            {
                final Object pbObj = context.getTransientData().get(ExecutionContext.KEY_PLAYBOOK);
                if (pbObj instanceof Playbook pb && !pb.getAfterSteps().isEmpty())
                {
                    afterSteps = pb.getAfterSteps();
                }
            }

            PlaybookStep currentStep = null;
            final Object curObj = context.getTransientData().get(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP);
            if (curObj instanceof PlaybookStep ps)
            {
                currentStep = ps;
            }

            boolean beforeActive = false;
            boolean stepsActive = false;
            boolean afterActive = false;

            if (currentStep != null)
            {
                final PlaybookStep root = currentStep.getRootStep() != null ? currentStep.getRootStep() : currentStep;
                if (beforeSteps != null && (beforeSteps.contains(root) || beforeSteps.contains(currentStep)))
                {
                    beforeActive = true;
                }
                else if (afterSteps != null && (afterSteps.contains(root) || afterSteps.contains(currentStep)))
                {
                    afterActive = true;
                }
                else
                {
                    stepsActive = true;
                }
            }
            else
            {
                if (beforeSteps != null && beforeSteps.stream().anyMatch(s -> s.getStatus() == PlaybookStepStatus.RUNNING))
                {
                    beforeActive = true;
                }
                else if (afterSteps != null && afterSteps.stream().anyMatch(s -> s.getStatus() == PlaybookStepStatus.RUNNING))
                {
                    afterActive = true;
                }
                else if (beforeSteps != null && beforeSteps.stream().anyMatch(s -> s.getStatus() == PlaybookStepStatus.PENDING)
                    && (playbookSteps == null || playbookSteps.stream().allMatch(s -> s.getStatus() == PlaybookStepStatus.PENDING)))
                {
                    beforeActive = true;
                }
                else
                {
                    stepsActive = true;
                }
            }

            final boolean beforePassed = !beforeActive && (stepsActive || afterActive);
            final boolean stepsPassed = !beforeActive && !stepsActive && afterActive;

            int globalIndex = 0;
            boolean sectionFailed = false;
            String firstFailedStepLabel = null;
            if (beforeSteps != null)
            {
                for (int i = 0; i < beforeSteps.size(); i++)
                {
                    final PlaybookStep step = beforeSteps.get(i);
                    final JsonObject stepObj = serializeStep(step, i, globalIndex, activeStepIndex, context, "before", beforeActive, beforePassed, execReport, runnerStatus, sectionFailed, firstFailedStepLabel, currentStep);
                    if (stepObj.has("status") && "failed".equalsIgnoreCase(stepObj.get("status").getAsString()))
                    {
                        sectionFailed = true;
                        if (firstFailedStepLabel == null)
                        {
                            firstFailedStepLabel = stepObj.has("index") ? "#" + stepObj.get("index").getAsInt() : "#" + (globalIndex + 1);
                        }
                    }
                    beforeArray.add(stepObj);
                    globalIndex++;
                }
            }

            final List<PlaybookStep> stepsToSerialize;
            if (playbookSteps != null && !playbookSteps.isEmpty())
            {
                stepsToSerialize = playbookSteps;
            }
            else if (flatSteps != null)
            {
                stepsToSerialize = new ArrayList<>();
                for (final PlaybookStep step : flatSteps)
                {
                    if (step != null && step.getParent() != null && (flatSteps.contains(step.getParent()) || flatSteps.contains(step.getRootStep())))
                    {
                        continue;
                    }
                    stepsToSerialize.add(step);
                }
            }
            else
            {
                stepsToSerialize = null;
            }

            if (stepsToSerialize != null)
            {
                final Set<PlaybookStep> beforeSet = beforeSteps != null ? new HashSet<>(beforeSteps) : Collections.emptySet();
                final Set<PlaybookStep> afterSet = afterSteps != null ? new HashSet<>(afterSteps) : Collections.emptySet();
                int blockStepIndex = 0;
                for (int i = 0; i < stepsToSerialize.size(); i++)
                {
                    final PlaybookStep step = stepsToSerialize.get(i);
                    if (step == null)
                    {
                        continue;
                    }
                    final String block = step.getBlock();
                    final PlaybookStep root = step.getRootStep() != null ? step.getRootStep() : step;
                    if ("before".equalsIgnoreCase(block)
                        || "after".equalsIgnoreCase(block)
                        || beforeSet.contains(step)
                        || beforeSet.contains(root)
                        || afterSet.contains(step)
                        || afterSet.contains(root))
                    {
                        continue;
                    }
                    final JsonObject stepObj = serializeStep(step, blockStepIndex, globalIndex, activeStepIndex, context, "playbook", stepsActive, stepsPassed, execReport, runnerStatus, sectionFailed, firstFailedStepLabel, currentStep);
                    if (stepObj.has("status") && "failed".equalsIgnoreCase(stepObj.get("status").getAsString()))
                    {
                        sectionFailed = true;
                        if (firstFailedStepLabel == null)
                        {
                            firstFailedStepLabel = stepObj.has("index") ? "#" + stepObj.get("index").getAsInt() : "#" + (globalIndex + 1);
                        }
                    }
                    stepsArray.add(stepObj);
                    globalIndex++;
                    blockStepIndex++;
                }
            }

            if (afterSteps != null)
            {
                for (int i = 0; i < afterSteps.size(); i++)
                {
                    final PlaybookStep step = afterSteps.get(i);
                    final JsonObject stepObj = serializeStep(step, i, globalIndex, activeStepIndex, context, "after", afterActive, false, execReport, runnerStatus, sectionFailed, firstFailedStepLabel, currentStep);
                    if (stepObj.has("status") && "failed".equalsIgnoreCase(stepObj.get("status").getAsString()))
                    {
                        sectionFailed = true;
                        if (firstFailedStepLabel == null)
                        {
                            firstFailedStepLabel = stepObj.has("index") ? "#" + stepObj.get("index").getAsInt() : "#" + (globalIndex + 1);
                        }
                    }
                    afterArray.add(stepObj);
                    globalIndex++;
                }
            }
        }

        blocks.add("before", beforeArray);
        blocks.add("steps", stepsArray);
        blocks.add("after", afterArray);
        state.add("blocks", blocks);

        final boolean hasHealedReport = (execReport != null && execReport.getMetrics() != null && execReport.getMetrics().getHealedSteps() > 0)
            || (context != null && Boolean.TRUE.equals(context.getTransientData().get(ExecutionContext.KEY_IS_HEALED_STEP)));
        boolean anyStepHealed = hasHealedReport;
        if (!anyStepHealed)
        {
            for (final JsonArray arr : List.of(beforeArray, stepsArray, afterArray))
            {
                for (final JsonElement elem : arr)
                {
                    if (elem.isJsonObject())
                    {
                        final JsonObject stepObj = elem.getAsJsonObject();
                        final String st = stepObj.has("status") && !stepObj.get("status").isJsonNull() ? stepObj.get("status").getAsString() : "";
                        final boolean isHealed = (stepObj.has("healed") && !stepObj.get("healed").isJsonNull() && stepObj.get("healed").getAsBoolean()) || "healed".equalsIgnoreCase(st);
                        if (isHealed)
                        {
                            anyStepHealed = true;
                            break;
                        }
                    }
                }
                if (anyStepHealed)
                {
                    break;
                }
            }
        }
        if (anyStepHealed && state.has("status") && ("passed".equalsIgnoreCase(state.get("status").getAsString()) || "succeeded".equalsIgnoreCase(state.get("status").getAsString())))
        {
            state.addProperty("status", "healed");
        }

        final boolean isExpectedFailure = execReport != null && execReport.isExpectedFailure();
        if (isExpectedFailure)
        {
            state.addProperty("status", "passed");
            state.addProperty("expectedFailure", true);
        }
        else
        {
            boolean anyStepFailed = (execReport != null && ("FAILED".equalsIgnoreCase(execReport.getStatus()) || "ERROR".equalsIgnoreCase(execReport.getStatus())));
            if (!anyStepFailed)
            {
                for (final JsonArray arr : List.of(beforeArray, stepsArray, afterArray))
                {
                    for (final JsonElement elem : arr)
                    {
                        if (elem.isJsonObject())
                        {
                            final JsonObject stepObj = elem.getAsJsonObject();
                            final String st = stepObj.has("status") && !stepObj.get("status").isJsonNull() ? stepObj.get("status").getAsString() : "";
                            final boolean optional = stepObj.has("optional") && !stepObj.get("optional").isJsonNull() && stepObj.get("optional").getAsBoolean();
                            final boolean stepExpectedFailure = stepObj.has("expectedFailure") && !stepObj.get("expectedFailure").isJsonNull() && stepObj.get("expectedFailure").getAsBoolean();
                            if ("failed".equalsIgnoreCase(st) && !optional && !stepExpectedFailure)
                            {
                                anyStepFailed = true;
                                break;
                            }
                        }
                    }
                    if (anyStepFailed)
                    {
                        break;
                    }
                }
            }
            final boolean isExecutionFinished = (execReport != null && ("FAILED".equalsIgnoreCase(execReport.getStatus()) || "ERROR".equalsIgnoreCase(execReport.getStatus())))
                || (state.has("status") && ("passed".equalsIgnoreCase(state.get("status").getAsString()) || "succeeded".equalsIgnoreCase(state.get("status").getAsString())));
            if (anyStepFailed && (isExecutionFinished || "failed".equalsIgnoreCase(runnerStatus)))
            {
                state.addProperty("status", "failed");
            }
        }

        final Set<String> mergedWarnings = new LinkedHashSet<>();
        if (execReport != null && execReport.getWarnings() != null)
        {
            for (final String w : execReport.getWarnings())
            {
                if (w != null && !w.isBlank())
                {
                    mergedWarnings.add(w.trim());
                }
            }
        }
        if (context != null)
        {
            for (final String w : StateMachineRunner.collectSessionWarnings(context))
            {
                if (w != null && !w.isBlank())
                {
                    mergedWarnings.add(w.trim());
                }
            }
        }

        // Enrich with TestExecutionReport data if available
        if (execReport != null)
        {
            state.add("metrics", serializeMetrics(execReport.getMetrics()));
            state.add("llmCalls", serializeLlmCalls(execReport.getLlmCalls()));
            state.add("screenshots", serializeScreenshots(execReport.getScreenshots()));
            state.add("warnings", serializeWarnings(new ArrayList<>(mergedWarnings)));

            if (execReport.getFailureReason() != null && !execReport.getFailureReason().isBlank())
            {
                state.addProperty("error", execReport.getFailureReason());
                state.addProperty("failureReason", execReport.getFailureReason());
                state.addProperty("errorMessage", execReport.getFailureReason());
            }
            if (execReport.getFailureStackTrace() != null && !execReport.getFailureStackTrace().isBlank())
            {
                state.addProperty("failureStackTrace", execReport.getFailureStackTrace());
            }
            if (execReport.getVisualRcaExplanation() != null && !execReport.getVisualRcaExplanation().isBlank())
            {
                state.addProperty("visualRcaExplanation", execReport.getVisualRcaExplanation());
            }
            if (execReport.getDurationMs() > 0)
            {
                state.addProperty("duration", execReport.getDurationMs());
            }
            if (execReport.getEndTimeMs() > 0)
            {
                state.addProperty("endTime", Instant.ofEpochMilli(execReport.getEndTimeMs()).toString());
            }
        }
        else if (!mergedWarnings.isEmpty())
        {
            state.add("warnings", serializeWarnings(new ArrayList<>(mergedWarnings)));
        }

        final AiConfiguration aiConfig = AiConfiguration.getInstance();
        if (aiConfig.isLinterEnabled())
        {
            List<PlaybookLinterFinding> linterFindings = null;
            if (execReport != null && !execReport.getLinterFindings().isEmpty())
            {
                linterFindings = execReport.getLinterFindings();
            }
            else if (context != null && context.getTransientData() != null)
            {
                @SuppressWarnings("unchecked")
                final List<PlaybookLinterFinding> ctxFindings =
                    (List<PlaybookLinterFinding>) context.getTransientData().get(ExecutionContext.KEY_PLAYBOOK_LINTER_FINDINGS);
                linterFindings = ctxFindings;
            }
            state.add("linterFindings", serializeLinterFindings(linterFindings));
        }

        if (aiConfig.isPostFlightLinterEnabled())
        {
            List<PlaybookLinterFinding> postFlightFindings = null;
            if (execReport != null && !execReport.getPostFlightFindings().isEmpty())
            {
                postFlightFindings = execReport.getPostFlightFindings();
            }
            else if (context != null && context.getTransientData() != null)
            {
                @SuppressWarnings("unchecked")
                final List<PlaybookLinterFinding> ctxFindings =
                    (List<PlaybookLinterFinding>) context.getTransientData().get(ExecutionContext.KEY_POST_FLIGHT_LINTER_FINDINGS);
                postFlightFindings = ctxFindings;
            }
            state.add("postFlightFindings", serializeLinterFindings(postFlightFindings));
        }

        // Top-level reasoning property for the active step
        String topReasoning = null;
        if (context != null)
        {
            @SuppressWarnings("unchecked")
            final List<PlaybookStep> flatSteps = (List<PlaybookStep>) context.getTransientData().get("playbook.flatSteps");
            if (flatSteps != null && activeStepIndex >= 0 && activeStepIndex < flatSteps.size())
            {
                final PlaybookStep activeStep = flatSteps.get(activeStepIndex);
                if (activeStep != null && activeStep.getReasoning() != null && !activeStep.getReasoning().isBlank())
                {
                    topReasoning = activeStep.getReasoning();
                }
            }
        }
        if (topReasoning == null)
        {
            if ("running".equalsIgnoreCase(runnerStatus))
            {
                topReasoning = "AI is thinking...";
            }
            else if ("paused".equalsIgnoreCase(runnerStatus))
            {
                topReasoning = "AI planned action(s). Please review and approve.";
            }
        }
        if (topReasoning != null)
        {
            state.addProperty("reasoning", topReasoning);
        }

        // Fix suggestion fallback if generated during pause
        if (context != null)
        {
            final Object fixObj = context.getTransientData().get("lastFixSuggestion");
            if (fixObj instanceof final JsonObject fixJson)
            {
                state.add("fixSuggestion", fixJson);
            }
            else if (fixObj instanceof final String fixStr && !fixStr.isBlank())
            {
                try
                {
                    state.add("fixSuggestion", JsonParser.parseString(fixStr).getAsJsonObject());
                }
                catch (final Exception ignored)
                {
                }
            }
        }

        // Top-level failure error message fallback if not set by execReport
        if (("failed".equalsIgnoreCase(runnerStatus) || "paused".equalsIgnoreCase(runnerStatus)) && !state.has("error"))
        {
            String failureMessage = null;
            if (context != null)
            {
                final Object lastFail = context.getTransientData().get("KEY_LAST_STEP_FAILURE");
                if (lastFail instanceof final String s && !s.isBlank())
                {
                    failureMessage = s;
                }
                if (failureMessage == null)
                {
                    @SuppressWarnings("unchecked")
                    final List<PlaybookStep> flatSteps = (List<PlaybookStep>) context.getTransientData().get("playbook.flatSteps");
                    if (flatSteps != null)
                    {
                        for (final PlaybookStep s : flatSteps)
                        {
                            if (s != null && s.getFailureReason() != null && !s.getFailureReason().isBlank())
                            {
                                failureMessage = s.getFailureReason();
                                break;
                            }
                        }
                    }
                }
            }
            if (failureMessage != null)
            {
                state.addProperty("error", failureMessage);
                state.addProperty("failureReason", failureMessage);
                state.addProperty("errorMessage", failureMessage);
            }
        }

        SystemPromptDeduplicator.deduplicateGson(state);
        return GSON.toJson(state);
    }

    private static JsonObject serializeStep(
        final PlaybookStep step,
        final int stepIndex,
        final int globalIndex,
        final int activeStepIndex,
        final ExecutionContext context,
        final String source,
        final boolean isCurrentSection,
        final boolean isPastSection,
        final TestExecutionReport report,
        final String runnerStatus,
        final boolean precedingStepFailed,
        final String firstFailedStepLabel,
        final PlaybookStep currentPlaybookStep
    )
    {
        final JsonObject obj = new JsonObject();
        obj.addProperty("id", source + "_" + stepIndex);
        obj.addProperty("index", globalIndex + 1);
        obj.addProperty("blockIndex", stepIndex);
        final String expectedBlock = "playbook".equalsIgnoreCase(source) ? "steps" : source;
        obj.addProperty("block", expectedBlock);
        final String rawInstruction = step.getInstruction() != null ? step.getInstruction() : "";
        final ExecutionContext effContext = context != null ? context : ExecutionContext.getActiveContext();
        final String resolvedInstruction = (effContext != null && effContext.getSessionData() != null)
            ? effContext.getSessionData().resolveAvailableVariables(rawInstruction)
            : rawInstruction;
        obj.addProperty("instruction", resolvedInstruction);
        obj.addProperty("line", step.getLineNumber());
        obj.addProperty("file", step.getSourceFile() != null ? step.getSourceFile() : "");
        if (step.getParent() != null)
        {
            obj.addProperty("isSubStep", true);
            if (step.getParent().getInstruction() != null)
            {
                obj.addProperty("parentInstruction", step.getParent().getInstruction());
            }
        }
        if (step.hasSubSteps())
        {
            obj.addProperty("hasSubSteps", true);
        }
        if (step.getContextLevel() != null && !step.getContextLevel().isBlank())
        {
            obj.addProperty("contextLevel", step.getContextLevel());
        }

        final ExecutionMode mode = context != null
            ? (ExecutionMode) context.getTransientData().get(ExecutionContext.KEY_EXECUTION_MODE)
            : null;

        String stepEngine = "llm";
        String origin = "LLM";

        if (step.getStatus() == PlaybookStepStatus.HEALED)
        {
            stepEngine = "healed";
            origin = "HEALED";
        }
        else if (step.getSourceFile() != null && step.getSourceFile().endsWith(".java"))
        {
            stepEngine = "java";
            origin = "JAVA";
        }
        else if ((mode != null && mode.isReplay())
            || (context != null && Boolean.TRUE.equals(context.getTransientData().get("isReplayRun")))
            || (step.getSourceFile() != null && step.getSourceFile().endsWith(".json")))
        {
            stepEngine = "recording";
            origin = "PLAYBOOK";
        }
        obj.addProperty("source", stepEngine);
        obj.addProperty("origin", origin);

        final PlaybookStep rootStep = currentPlaybookStep != null
            ? (currentPlaybookStep.getRootStep() != null ? currentPlaybookStep.getRootStep() : currentPlaybookStep)
            : null;
        final boolean isThisStepActive = currentPlaybookStep != null
            ? (step == currentPlaybookStep || step == rootStep)
            : (isCurrentSection && (stepIndex == activeStepIndex || globalIndex == activeStepIndex));

        final boolean isRunFailed = runnerStatus != null && ("failed".equalsIgnoreCase(runnerStatus) || "aborted".equalsIgnoreCase(runnerStatus));

        PlaybookStepStatus status = step.getStatus();
        if (status == null || status == PlaybookStepStatus.PENDING || status == PlaybookStepStatus.SPLITTED)
        {
            if (precedingStepFailed && isRunFailed)
            {
                status = PlaybookStepStatus.NOT_RUN;
            }
            else if (status == null)
            {
                if (isRunFailed)
                {
                    status = precedingStepFailed ? PlaybookStepStatus.NOT_RUN : PlaybookStepStatus.SKIPPED;
                }
                else if (isThisStepActive)
                {
                    status = PlaybookStepStatus.RUNNING;
                }
                else if (isPastSection || (isCurrentSection && (stepIndex < activeStepIndex || globalIndex < activeStepIndex)))
                {
                    status = PlaybookStepStatus.SUCCESS;
                }
                else
                {
                    status = PlaybookStepStatus.PENDING;
                }
            }
            else if (isThisStepActive && "running".equalsIgnoreCase(runnerStatus))
            {
                status = PlaybookStepStatus.RUNNING;
            }
        }

        final String statusStr = switch (status)
        {
            case SUCCESS -> "passed";
            case HEALED -> "healed";
            case RUNNING -> "running";
            case FAILED -> "failed";
            case SKIPPED -> "skipped";
            case NOT_RUN -> "not_run";
            case PENDING, SPLITTED -> "pending";
        };
        obj.addProperty("status", statusStr);
        if (status == PlaybookStepStatus.HEALED)
        {
            obj.addProperty("healed", true);
        }

        if (status == PlaybookStepStatus.NOT_RUN)
        {
            String reason = step.getNotRunReason();
            if (reason == null || reason.isBlank())
            {
                reason = firstFailedStepLabel != null
                    ? "Not executed because step " + firstFailedStepLabel + " failed."
                    : "Not executed due to a preceding test failure.";
            }
            obj.addProperty("notRunReason", reason);
        }
        else if (step.getNotRunReason() != null && !step.getNotRunReason().isBlank())
        {
            obj.addProperty("notRunReason", step.getNotRunReason());
        }

        Long stepStart = step.getStartTimeMs();
        if (stepStart == null && isThisStepActive && context != null)
        {
            stepStart = (Long) context.getTransientData().get("KEY_STEP_START_TIME");
        }
        if (stepStart != null && stepStart > 0 && status != PlaybookStepStatus.SKIPPED && status != PlaybookStepStatus.NOT_RUN)
        {
            obj.addProperty("startTimestamp", Instant.ofEpochMilli(stepStart).toString());
        }

        Long stepDuration = step.getDurationMs();
        if ((stepDuration == null || stepDuration == 0) && stepStart != null && stepStart > 0 && "running".equals(statusStr))
        {
            stepDuration = Math.max(0L, System.currentTimeMillis() - stepStart);
        }
        if (stepDuration != null && status != PlaybookStepStatus.SKIPPED && status != PlaybookStepStatus.NOT_RUN)
        {
            obj.addProperty("duration", stepDuration);
        }

        String stepFailureReason = step.getFailureReason();
        if ((stepFailureReason == null || stepFailureReason.isBlank()) && (status == PlaybookStepStatus.FAILED || step.isFailed()) && context != null)
        {
            final Object lastFail = context.getTransientData().get("KEY_LAST_STEP_FAILURE");
            if (lastFail instanceof final String s && !s.isBlank())
            {
                stepFailureReason = s;
            }
        }

        if (stepFailureReason != null && !stepFailureReason.isBlank())
        {
            obj.addProperty("error", stepFailureReason);
            obj.addProperty("failureReason", stepFailureReason);
            obj.addProperty("errorMessage", stepFailureReason);
        }

        if (isThisStepActive && context != null)
        {
            final String currentScreenshot = (String) context.getTransientData().get("currentScreenshot");
            if (currentScreenshot != null && !currentScreenshot.isEmpty())
            {
                obj.addProperty("screenshot", currentScreenshot);
            }
        }

        if (step.getSsimScore() != null)
        {
            obj.addProperty("ssimScore", step.getSsimScore());
        }
        if (step.getSsimMinScore() != null)
        {
            obj.addProperty("ssimMinScore", step.getSsimMinScore());
        }
        if (step.getBaselineMatrixPng() != null)
        {
            obj.addProperty("baselineMatrixPng", step.getBaselineMatrixPng());
        }
        if (step.getReplayMatrixPng() != null)
        {
            obj.addProperty("replayMatrixPng", step.getReplayMatrixPng());
        }
        if (step.getScreenshotHashDim() != null)
        {
            obj.addProperty("screenshotHashDim", step.getScreenshotHashDim());
        }

        final JsonArray actionsArray = new JsonArray();
        if (step.getActions() != null)
        {
            for (final Action action : step.getActions())
            {
                if (action != null)
                {
                    final JsonObject actObj = new JsonObject();
                    actObj.addProperty("type", action.getType() != null ? action.getType() : "");
                    actObj.addProperty("target", action.getTarget() != null ? action.getTarget() : "");
                    actObj.addProperty("value", action.getValue() != null ? action.getValue() : "");
                    actObj.addProperty("description", action.getDescription() != null ? action.getDescription() : "");
                    actObj.addProperty("reasoning", action.getReasoning() != null ? action.getReasoning() : "");
                    final String expectedTarget = action.getExpectedTarget();
                    if (expectedTarget != null && !expectedTarget.isBlank() && !expectedTarget.equals(action.getTarget()))
                    {
                        actObj.addProperty("expectedTarget", expectedTarget);
                        actObj.addProperty("originalTarget", expectedTarget);
                        actObj.addProperty("healedFrom", expectedTarget);
                    }
                    if (action.isHealed())
                    {
                        actObj.addProperty("healed", true);
                    }
                    if (action.getSubStepIndex() != null)
                    {
                        actObj.addProperty("subStepIndex", action.getSubStepIndex());
                    }
                    if (action.getSubStepInstruction() != null && !action.getSubStepInstruction().isBlank())
                    {
                        actObj.addProperty("subStepInstruction", action.getSubStepInstruction());
                    }
                    if (action.getFrame() != null && !action.getFrame().isBlank())
                    {
                        actObj.addProperty("frame", action.getFrame());
                    }
                    actionsArray.add(actObj);
                }
            }
        }

        // Attach details from matching ReportStepEntry if report is available
        final ReportStepEntry reportStep = findMatchingReportStep(
            report,
            stepIndex,
            globalIndex,
            expectedBlock,
            rawInstruction,
            resolvedInstruction
        );

        if (reportStep != null)
        {
            if (reportStep.isExpectedFailure())
            {
                obj.addProperty("expectedFailure", true);
            }
            if (reportStep.getRawInstruction() != null)
            {
                obj.addProperty("rawInstruction", reportStep.getRawInstruction());
            }
            if (reportStep.getContextLevels() != null && !reportStep.getContextLevels().isBlank())
            {
                obj.addProperty("contextLevels", reportStep.getContextLevels());
                final String cl = reportStep.getContextLevels();
                final String[] parts = cl.split("\\s*(?:→|->)\\s*");
                if (parts.length > 0 && !parts[parts.length - 1].isBlank())
                {
                    obj.addProperty("contextLevel", parts[parts.length - 1].trim());
                }
            }
            obj.addProperty("bug", reportStep.isBug());
            if (reportStep.getBugDetails() != null)
            {
                obj.addProperty("bugDetails", reportStep.getBugDetails());
            }
            obj.addProperty("optional", reportStep.isOptional());
            obj.addProperty("continueOnError", reportStep.isContinueOnError());
            obj.addProperty("noHealing", reportStep.isNoHealing());
            obj.addProperty("visual", reportStep.isVisual());
            final boolean isStepFailed = status == PlaybookStepStatus.FAILED
                || step.isFailed()
                || "FAILED".equalsIgnoreCase(reportStep.getStatus())
                || (reportStep.getSubSteps() != null && reportStep.getSubSteps().stream()
                    .anyMatch(s -> s != null && !s.isOptional() && ("FAILED".equalsIgnoreCase(s.getStatus()) || s.getFailureReason() != null)));
            final boolean isStepRunning = !isStepFailed && (status == PlaybookStepStatus.RUNNING
                || "RUNNING".equalsIgnoreCase(reportStep.getStatus())
                || (reportStep.getSubSteps() != null && reportStep.getSubSteps().stream()
                    .anyMatch(s -> s != null && "RUNNING".equalsIgnoreCase(s.getStatus()))));

            if (reportStep.isNotRun() || "NOT RUN".equalsIgnoreCase(reportStep.getStatus()) || "NOT_RUN".equalsIgnoreCase(reportStep.getStatus()))
            {
                obj.addProperty("status", "not_run");
                if (reportStep.getNotRunReason() != null && !reportStep.getNotRunReason().isBlank())
                {
                    obj.addProperty("notRunReason", reportStep.getNotRunReason());
                }
            }
            else if (isStepFailed)
            {
                obj.addProperty("status", "failed");
            }
            else if (!isStepRunning && (reportStep.isHealed() || "HEALED".equalsIgnoreCase(reportStep.getStatus())))
            {
                obj.addProperty("status", "healed");
                obj.addProperty("healed", true);
            }

            if (!reportStep.getActions().isEmpty())
            {
                final JsonArray reportActions = serializeReportActions(reportStep.getActions());
                obj.add("actions", reportActions);
                if (!isStepFailed && !isStepRunning)
                {
                    for (final JsonElement actElem : reportActions)
                    {
                        if (actElem.isJsonObject() && actElem.getAsJsonObject().has("healed") && actElem.getAsJsonObject().get("healed").getAsBoolean())
                        {
                            obj.addProperty("status", "healed");
                            obj.addProperty("healed", true);
                            break;
                        }
                    }
                }
            }
            else
            {
                obj.add("actions", actionsArray);
            }

            if (!reportStep.getScreenshots().isEmpty())
            {
                obj.add("screenshots", serializeScreenshots(reportStep.getScreenshots()));
            }
            else if (!reportStep.getSubSteps().isEmpty())
            {
                final boolean isFailing = isStepFailed || (isRunFailed && isThisStepActive);

                if (isFailing)
                {
                    final List<ReportScreenshotEntry> subScreenshots = new ArrayList<>();
                    for (final ReportStepEntry sub : reportStep.getSubSteps())
                    {
                        final boolean subFailed = sub != null
                            && ("FAILED".equalsIgnoreCase(sub.getStatus()) || sub.getFailureReason() != null);
                        if (subFailed && !sub.getScreenshots().isEmpty())
                        {
                            for (final ReportScreenshotEntry sc : sub.getScreenshots())
                            {
                                final boolean alreadyHas = subScreenshots.stream()
                                    .anyMatch(s -> s.getBase64Data() != null && s.getBase64Data().equals(sc.getBase64Data()));
                                if (!alreadyHas)
                                {
                                    subScreenshots.add(sc);
                                }
                            }
                        }
                    }
                    if (subScreenshots.isEmpty())
                    {
                        for (final ReportStepEntry sub : reportStep.getSubSteps())
                        {
                            if (sub != null && !sub.getScreenshots().isEmpty())
                            {
                                for (final ReportScreenshotEntry sc : sub.getScreenshots())
                                {
                                    final boolean alreadyHas = subScreenshots.stream()
                                        .anyMatch(s -> s.getBase64Data() != null && s.getBase64Data().equals(sc.getBase64Data()));
                                    if (!alreadyHas)
                                    {
                                        subScreenshots.add(sc);
                                    }
                                }
                            }
                        }
                    }
                    if (!subScreenshots.isEmpty())
                    {
                        obj.add("screenshots", serializeScreenshots(subScreenshots));
                    }
                }
            }
            if (!reportStep.getLlmCalls().isEmpty())
            {
                obj.add("llmCalls", serializeLlmCalls(reportStep.getLlmCalls()));
            }
            final JsonObject statsObj = serializeStepStats(reportStep, step, effContext);
            obj.add("stats", statsObj);
            if (!obj.has("contextLevels") && statsObj.has("contextLevels"))
            {
                obj.addProperty("contextLevels", statsObj.get("contextLevels").getAsString());
            }
            if (!obj.has("contextLevel") && statsObj.has("contextLevel"))
            {
                obj.addProperty("contextLevel", statsObj.get("contextLevel").getAsString());
            }
            if (!reportStep.getSubSteps().isEmpty() && (!step.hasSubSteps() && (rawInstruction != null && rawInstruction.contains("_include:"))))
            {
                obj.add("subSteps", serializeSubSteps(reportStep.getSubSteps()));
            }
        }
        else
        {
            obj.add("actions", actionsArray);
            final JsonObject statsObj = serializeStepStats(null, step, effContext);
            obj.add("stats", statsObj);
            if (!obj.has("contextLevels") && statsObj.has("contextLevels"))
            {
                obj.addProperty("contextLevels", statsObj.get("contextLevels").getAsString());
            }
            if (!obj.has("contextLevel") && statsObj.has("contextLevel"))
            {
                obj.addProperty("contextLevel", statsObj.get("contextLevel").getAsString());
            }
        }

        final boolean effectiveStepFailed = status == PlaybookStepStatus.FAILED
            || step.isFailed()
            || (obj.has("status") && "failed".equalsIgnoreCase(obj.get("status").getAsString()));
        final VerificationResult effectiveVr = (reportStep != null && reportStep.getVerificationResult() != null)
            ? reportStep.getVerificationResult()
            : step.getVerificationResult();
        if (effectiveVr != null && (!effectiveStepFailed || !effectiveVr.passed()))
        {
            obj.add("verificationResult", serializeVerificationResult(effectiveVr));
        }

        if (step.hasSubSteps() && step.getSubSteps() != null && !step.getSubSteps().isEmpty())
        {
            final JsonArray subStepsArr = new JsonArray();
            for (int sIdx = 0; sIdx < step.getSubSteps().size(); sIdx++)
            {
                final PlaybookStep sub = step.getSubSteps().get(sIdx);
                if (sub != null)
                {
                    final JsonObject subObj = new JsonObject();
                    subObj.addProperty("stepIndex", sIdx);
                    subObj.addProperty("index", sIdx + 1);
                    final String subRaw = sub.getInstruction() != null ? sub.getInstruction() : "";
                    final String subResolved = (effContext != null && effContext.getSessionData() != null)
                        ? effContext.getSessionData().resolveAvailableVariables(subRaw)
                        : subRaw;
                    subObj.addProperty("instruction", subResolved);
                    subObj.addProperty("rawInstruction", subRaw);
                    subObj.addProperty("file", sub.getSourceFile() != null ? sub.getSourceFile() : "");
                    if (sub.getLineNumber() > 0)
                    {
                        subObj.addProperty("line", sub.getLineNumber());
                    }
                    PlaybookStepStatus subStatus = sub.getStatus();
                    if (subStatus == null || subStatus == PlaybookStepStatus.PENDING)
                    {
                        if (isPastSection || (isCurrentSection && (stepIndex < activeStepIndex || globalIndex < activeStepIndex)))
                        {
                            subStatus = PlaybookStepStatus.SUCCESS;
                        }
                        else if (status == PlaybookStepStatus.NOT_RUN || (precedingStepFailed && isRunFailed))
                        {
                            subStatus = PlaybookStepStatus.NOT_RUN;
                        }
                    }
                    final String subStatusStr = switch (subStatus != null ? subStatus : PlaybookStepStatus.PENDING)
                    {
                        case SUCCESS -> "passed";
                        case HEALED -> "healed";
                        case RUNNING -> "running";
                        case FAILED -> "failed";
                        case SKIPPED -> "skipped";
                        case NOT_RUN -> "not_run";
                        case PENDING, SPLITTED -> "pending";
                    };
                    subObj.addProperty("status", subStatusStr);
                    if (sub.getNotRunReason() != null && !sub.getNotRunReason().isBlank())
                    {
                        subObj.addProperty("notRunReason", sub.getNotRunReason());
                    }
                    else if (subStatus == PlaybookStepStatus.NOT_RUN && firstFailedStepLabel != null)
                    {
                        subObj.addProperty("notRunReason", "Not executed because step " + firstFailedStepLabel + " failed.");
                    }
                    if (sub.getContextLevel() != null && !sub.getContextLevel().isBlank())
                    {
                        subObj.addProperty("contextLevel", sub.getContextLevel());
                        subObj.addProperty("contextLevels", sub.getContextLevel());
                    }
                    subObj.addProperty("startTimeMs", sub.getStartTimeMs() != null ? sub.getStartTimeMs() : 0L);
                    subObj.addProperty("durationMs", sub.getDurationMs() != null ? sub.getDurationMs() : 0L);
                    if (sub.getReasoning() != null && !sub.getReasoning().isBlank())
                    {
                        subObj.addProperty("reasoning", sub.getReasoning());
                    }
                    if (sub.getReasonings() != null && !sub.getReasonings().isEmpty())
                    {
                        final List<String> subReasonings = new ArrayList<>(sub.getReasonings());
                        final JsonArray subReasoningsArr = new JsonArray();
                        for (final String sr : subReasonings)
                        {
                            if (sr != null && !sr.isBlank())
                            {
                                subReasoningsArr.add(sr.trim());
                            }
                        }
                        if (!subReasoningsArr.isEmpty())
                        {
                            subObj.add("reasonings", subReasoningsArr);
                        }
                    }
                    if (sub.getFailureReason() != null && !sub.getFailureReason().isBlank())
                    {
                        subObj.addProperty("failureReason", sub.getFailureReason());
                        subObj.addProperty("error", sub.getFailureReason());
                        subObj.addProperty("errorMessage", sub.getFailureReason());
                    }
                    if (sub.getActions() != null && !sub.getActions().isEmpty())
                    {
                        final JsonArray subActArr = new JsonArray();
                        for (final Action subAct : sub.getActions())
                        {
                            if (subAct != null)
                            {
                                final JsonObject actObj = new JsonObject();
                                actObj.addProperty("type", subAct.getType() != null ? subAct.getType() : "");
                                actObj.addProperty("target", subAct.getTarget() != null ? subAct.getTarget() : "");
                                actObj.addProperty("value", subAct.getValue() != null ? subAct.getValue() : "");
                                actObj.addProperty("description", subAct.getDescription() != null ? subAct.getDescription() : "");
                                actObj.addProperty("reasoning", subAct.getReasoning() != null ? subAct.getReasoning() : "");
                                if (subAct.isHealed())
                                {
                                    actObj.addProperty("healed", true);
                                }
                                subActArr.add(actObj);
                            }
                        }
                        subObj.add("actions", subActArr);
                    }
                    final ReportStepEntry repSub = (reportStep != null && reportStep.getSubSteps() != null && reportStep.getSubSteps().size() > sIdx)
                        ? reportStep.getSubSteps().get(sIdx)
                        : null;
                    if (repSub != null)
                    {
                        if (!subObj.has("actions") && !repSub.getActions().isEmpty())
                        {
                            subObj.add("actions", serializeReportActions(repSub.getActions()));
                        }
                        if (!repSub.getScreenshots().isEmpty())
                        {
                            subObj.add("screenshots", serializeScreenshots(repSub.getScreenshots()));
                        }
                        if (!repSub.getLlmCalls().isEmpty())
                        {
                            subObj.add("llmCalls", serializeLlmCalls(repSub.getLlmCalls()));
                        }
                    }
                    final VerificationResult subVr = (repSub != null && repSub.getVerificationResult() != null)
                        ? repSub.getVerificationResult()
                        : sub.getVerificationResult();
                    final boolean subFailed = subStatus == PlaybookStepStatus.FAILED
                        || sub.isFailed()
                        || "failed".equalsIgnoreCase(subStatusStr)
                        || (repSub != null && "FAILED".equalsIgnoreCase(repSub.getStatus()));
                    if (subVr != null && (!subFailed || !subVr.passed()))
                    {
                        subObj.add("verificationResult", serializeVerificationResult(subVr));
                    }
                    subStepsArr.add(subObj);
                }
            }
            obj.add("subSteps", subStepsArr);
        }
        else if (!obj.has("subSteps") && reportStep != null && !reportStep.getSubSteps().isEmpty())
        {
            obj.add("subSteps", serializeSubSteps(reportStep.getSubSteps()));
        }

        if (!obj.has("llmCalls") && reportStep == null && report != null && report.getLlmCalls() != null)
        {
            final List<ReportLlmCallEntry> matchingCalls = new ArrayList<>();
            for (final ReportLlmCallEntry call : report.getLlmCalls())
            {
                if (call != null)
                {
                    final String callBlock = call.getBlock() != null ? call.getBlock() : "steps";
                    final boolean blockMatches = expectedBlock.equalsIgnoreCase(callBlock);
                    if (blockMatches && call.getStepIndex() == globalIndex)
                    {
                        matchingCalls.add(call);
                    }
                }
            }
            if (!matchingCalls.isEmpty())
            {
                obj.add("llmCalls", serializeLlmCalls(matchingCalls));
            }
        }

        if (step.getReasoning() != null && !step.getReasoning().isBlank())
        {
            obj.addProperty("reasoning", step.getReasoning());
        }
        else if (reportStep != null && reportStep.getReasoning() != null && !reportStep.getReasoning().isBlank())
        {
            obj.addProperty("reasoning", reportStep.getReasoning());
        }
        else if (step.getActions() != null && !step.getActions().isEmpty())
        {
            final StringBuilder sb = new StringBuilder();
            for (final Action action : step.getActions())
            {
                if (action != null && action.getReasoning() != null && !action.getReasoning().isBlank())
                {
                    if (!sb.isEmpty())
                    {
                        sb.append(" ");
                    }
                    sb.append(action.getReasoning().trim());
                }
            }
            if (!sb.isEmpty())
            {
                obj.addProperty("reasoning", sb.toString());
            }
        }

        final List<String> rawReasonings = (step.getReasonings() != null && !step.getReasonings().isEmpty())
            ? step.getReasonings()
            : (reportStep != null ? reportStep.getReasonings() : null);
        if (rawReasonings != null && !rawReasonings.isEmpty())
        {
            final List<String> reasonings = new ArrayList<>(rawReasonings);
            final JsonArray reasoningsArr = new JsonArray();
            for (final String r : reasonings)
            {
                if (r != null && !r.isBlank())
                {
                    reasoningsArr.add(r.trim());
                }
            }
            if (!reasoningsArr.isEmpty())
            {
                obj.add("reasonings", reasoningsArr);
            }
        }

        return obj;
    }

    private static JsonObject serializeMetrics(final ReportMetrics metrics)
    {
        final JsonObject obj = new JsonObject();
        if (metrics == null)
        {
            return obj;
        }
        obj.addProperty("totalSteps", metrics.getTotalSteps());
        obj.addProperty("healedSteps", metrics.getHealedSteps());
        obj.addProperty("failedSteps", metrics.getFailedSteps());
        obj.addProperty("skippedSteps", metrics.getSkippedSteps());
        obj.addProperty("notRunSteps", metrics.getNotRunSteps());
        obj.addProperty("totalLlmCalls", metrics.getTotalLlmCalls());
        obj.addProperty("tokenUsageInput", metrics.getTokenUsageInput());
        obj.addProperty("tokenUsageOutput", metrics.getTokenUsageOutput());
        obj.addProperty("tokenUsageCached", metrics.getTokenUsageCached());
        obj.addProperty("totalTokens", metrics.getTotalTokens());
        obj.addProperty("estimatedCostUsd", metrics.getEstimatedCostUsd());
        obj.addProperty("totalReplays", metrics.getTotalReplays());
        obj.addProperty("internalCacheHits", metrics.getInternalCacheHits());
        obj.addProperty("totalEscalations", metrics.getTotalEscalations());

        if (metrics.getContextLevelCounts() != null && !metrics.getContextLevelCounts().isEmpty())
        {
            final JsonObject ctxLevels = new JsonObject();
            for (final Map.Entry<String, Integer> entry : metrics.getContextLevelCounts().entrySet())
            {
                ctxLevels.addProperty(entry.getKey(), entry.getValue());
            }
            obj.add("contextLevelCounts", ctxLevels);
        }

        final JsonObject categories = new JsonObject();
        if (metrics.getAction() != null)
        {
            categories.add("action", serializeCategoryUsage(metrics.getAction()));
        }
        if (metrics.getJudge() != null)
        {
            categories.add("judge", serializeCategoryUsage(metrics.getJudge()));
        }
        if (metrics.getVerification() != null)
        {
            categories.add("verification", serializeCategoryUsage(metrics.getVerification()));
        }
        if (metrics.getVisualRca() != null)
        {
            categories.add("visualRca", serializeCategoryUsage(metrics.getVisualRca()));
        }
        if (metrics.getLinter() != null)
        {
            categories.add("linter", serializeCategoryUsage(metrics.getLinter()));
        }
        if (metrics.getPostFlightLinter() != null)
        {
            categories.add("postFlightLinter", serializeCategoryUsage(metrics.getPostFlightLinter()));
        }
        if (metrics.getTotal() != null)
        {
            categories.add("total", serializeCategoryUsage(metrics.getTotal()));
        }
        obj.add("categories", categories);

        return obj;
    }

    private static JsonObject serializeCategoryUsage(final CategoryTokenUsage usage)
    {
        final JsonObject obj = new JsonObject();
        if (usage != null)
        {
            obj.addProperty("calls", usage.getCalls());
            obj.addProperty("inputTokens", usage.getInputTokens());
            obj.addProperty("outputTokens", usage.getOutputTokens());
            obj.addProperty("cachedTokens", usage.getCachedTokens());
            obj.addProperty("estimatedCostUsd", usage.getEstimatedCostUsd());
        }
        return obj;
    }

    private static JsonArray serializeLlmCalls(final List<ReportLlmCallEntry> calls)
    {
        final JsonArray arr = new JsonArray();
        if (calls != null)
        {
            for (final ReportLlmCallEntry call : calls)
            {
                if (call != null)
                {
                    final JsonObject callObj = new JsonObject();
                    callObj.addProperty("stepIndex", call.getStepIndex());
                    if (call.getSubStepIndex() >= 0)
                    {
                        callObj.addProperty("subStepIndex", call.getSubStepIndex());
                    }
                    callObj.addProperty("block", call.getBlock() != null ? call.getBlock() : "steps");
                    callObj.addProperty("capability", call.getCapability());
                    callObj.addProperty("modelName", call.getModelName());
                    callObj.addProperty("durationMs", call.getDurationMs());
                    callObj.addProperty("inputTokens", call.getInputTokens());
                    callObj.addProperty("outputTokens", call.getOutputTokens());
                    callObj.addProperty("cachedTokens", call.getCachedTokens());
                    callObj.addProperty("totalTokens", call.getTotalTokens());
                    callObj.addProperty("estimatedCostUsd", call.getEstimatedCostUsd());
                    callObj.addProperty("systemPrompt", call.getSystemPrompt());
                    callObj.addProperty("userPrompt", call.getUserPrompt());
                    callObj.addProperty("responseContent", call.getResponseContent());
                    if (call.getThinking() != null && !call.getThinking().isBlank())
                    {
                        callObj.addProperty("thinking", call.getThinking());
                        callObj.addProperty("reasoning", call.getThinking());
                    }
                    if (call.getAvailableTools() != null && !call.getAvailableTools().isEmpty())
                    {
                        final JsonArray toolsArr = new JsonArray();
                        for (final String tool : call.getAvailableTools())
                        {
                            toolsArr.add(tool);
                        }
                        callObj.add("availableTools", toolsArr);
                    }
                    arr.add(callObj);
                }
            }
        }
        return arr;
    }

    private static JsonArray serializeScreenshots(final List<ReportScreenshotEntry> screenshots)
    {
        final JsonArray arr = new JsonArray();
        if (screenshots != null)
        {
            for (final ReportScreenshotEntry screenshot : screenshots)
            {
                if (screenshot != null)
                {
                    final JsonObject scObj = new JsonObject();
                    scObj.addProperty("label", screenshot.getName());
                    scObj.addProperty("name", screenshot.getName());
                    scObj.addProperty("stepIndex", screenshot.getStepIndex());
                    if (screenshot.getSubStepIndex() >= 0)
                    {
                        scObj.addProperty("subStepIndex", screenshot.getSubStepIndex());
                    }
                    scObj.addProperty("mediaType", screenshot.getMediaType());
                    scObj.addProperty("base64Data", screenshot.getBase64Data());
                    scObj.addProperty("timestamp", screenshot.getTimestamp());
                    arr.add(scObj);
                }
            }
        }
        return arr;
    }

    private static JsonArray serializeWarnings(final List<String> warnings)
    {
        final JsonArray arr = new JsonArray();
        if (warnings != null)
        {
            for (final String warning : warnings)
            {
                if (warning != null)
                {
                    arr.add(warning);
                }
            }
        }
        return arr;
    }

    private static JsonArray serializeLinterFindings(final List<PlaybookLinterFinding> findings)
    {
        final JsonArray arr = new JsonArray();
        if (findings != null)
        {
            for (final PlaybookLinterFinding finding : findings)
            {
                if (finding != null)
                {
                    final JsonObject obj = new JsonObject();
                    obj.addProperty("stepIndex", finding.stepIndex());
                    obj.addProperty("lineNumber", finding.lineNumber());
                    if (finding.sourceFile() != null)
                    {
                        obj.addProperty("sourceFile", finding.sourceFile());
                    }
                    obj.addProperty("rawInstruction", finding.rawInstruction());
                    obj.addProperty("resolvedInstruction", finding.resolvedInstruction());
                    if (finding.category() != null)
                    {
                        obj.addProperty("category", finding.category().name());
                    }
                    if (finding.severity() != null)
                    {
                        obj.addProperty("severity", finding.severity().name());
                    }
                    obj.addProperty("message", finding.message());
                    if (finding.suggestedRewrite() != null)
                    {
                        obj.addProperty("suggestedRewrite", finding.suggestedRewrite());
                    }
                    if (finding.scope() != null)
                    {
                        obj.addProperty("scope", finding.scope());
                    }
                    arr.add(obj);
                }
            }
        }
        return arr;
    }

    private static JsonArray serializeReportActions(final List<ReportActionEntry> actions)
    {
        final JsonArray arr = new JsonArray();
        if (actions != null)
        {
            for (final ReportActionEntry action : actions)
            {
                if (action != null)
                {
                    final JsonObject actObj = new JsonObject();
                    actObj.addProperty("type", action.getType() != null ? action.getType() : "");

                    final String resolvedTarget = action.getResolvedTarget();
                    final String originalTarget = action.getTarget() != null ? action.getTarget() : "";
                    final String effectiveTarget = (resolvedTarget != null && !resolvedTarget.isBlank()) ? resolvedTarget : originalTarget;
                    actObj.addProperty("target", effectiveTarget);
                    if (resolvedTarget != null && !resolvedTarget.isBlank())
                    {
                        actObj.addProperty("resolvedTarget", resolvedTarget);
                    }

                    final String resolvedValue = action.getResolvedValue();
                    final String originalValue = action.getValue() != null ? action.getValue() : "";
                    final String effectiveValue = (resolvedValue != null && !resolvedValue.isBlank()) ? resolvedValue : originalValue;
                    actObj.addProperty("value", effectiveValue);
                    if (resolvedValue != null && !resolvedValue.isBlank())
                    {
                        actObj.addProperty("resolvedValue", resolvedValue);
                    }

                    String description = action.getDescription() != null ? action.getDescription() : "";
                    if (resolvedTarget != null && !resolvedTarget.isBlank() && !originalTarget.isBlank() && description.contains(originalTarget))
                    {
                        description = description.replace(originalTarget, resolvedTarget);
                    }
                    actObj.addProperty("description", description);
                    actObj.addProperty("reasoning", action.getReasoning() != null ? action.getReasoning() : "");
                    actObj.addProperty("success", action.isSuccess());
                    if (action.isHealed())
                    {
                        actObj.addProperty("healed", true);
                    }
                    String expectedTarget = action.getExpectedTarget();
                    if ((expectedTarget == null || expectedTarget.isBlank()) && (action.isHealed() || (resolvedTarget != null && !resolvedTarget.isBlank() && !resolvedTarget.equals(originalTarget))))
                    {
                        expectedTarget = originalTarget;
                    }
                    if (expectedTarget != null && !expectedTarget.isBlank() && !expectedTarget.equals(effectiveTarget))
                    {
                        actObj.addProperty("expectedTarget", expectedTarget);
                        actObj.addProperty("originalTarget", expectedTarget);
                        actObj.addProperty("healedFrom", expectedTarget);
                    }
                    if (action.getSubStepIndex() != null)
                    {
                        actObj.addProperty("subStepIndex", action.getSubStepIndex());
                    }
                    if (action.getSubStepInstruction() != null && !action.getSubStepInstruction().isBlank())
                    {
                        actObj.addProperty("subStepInstruction", action.getSubStepInstruction());
                    }
                    if (action.getFrame() != null && !action.getFrame().isBlank())
                    {
                        actObj.addProperty("frame", action.getFrame());
                    }
                    arr.add(actObj);
                }
            }
        }
        return arr;
    }

    @SuppressWarnings("unchecked")
    private static JsonObject serializeStepStats(final ReportStepEntry step, final PlaybookStep pbStep, final ExecutionContext context)
    {
        final JsonObject obj = new JsonObject();
        StepStats matchedStats = null;
        if (context != null)
        {
            final Map<PlaybookStep, StepStats> stepStatsMap =
                (Map<PlaybookStep, StepStats>) context.getTransientData().get("execution.stepStatsMap");
            if (stepStatsMap != null && pbStep != null)
            {
                matchedStats = stepStatsMap.get(pbStep);
            }
            if (matchedStats == null)
            {
                final Object curStatsObj = context.getTransientData().get("KEY_CURRENT_STEP_STATS");
                if (curStatsObj instanceof StepStats curS)
                {
                    matchedStats = curS;
                }
            }
        }

        String statsContextLevels = null;
        int statsEscalations = 0;
        if (matchedStats != null && matchedStats.getContextLevels() != null && !matchedStats.getContextLevels().isEmpty())
        {
            final List<String> lvls = matchedStats.getContextLevels();
            statsContextLevels = String.join(" → ", lvls);
            statsEscalations = Math.max(0, lvls.size() - 1);
        }

        if (step != null)
        {
            obj.addProperty("escalations", step.getEscalations() > 0 ? step.getEscalations() : statsEscalations);
            String contextLevels = step.getContextLevels();
            if ((contextLevels == null || contextLevels.isBlank()) && statsContextLevels != null)
            {
                contextLevels = statsContextLevels;
            }
            if ((contextLevels == null || contextLevels.isBlank()) && pbStep != null && pbStep.getContextLevel() != null)
            {
                contextLevels = pbStep.getContextLevel();
            }
            if (contextLevels != null && !contextLevels.isBlank())
            {
                obj.addProperty("contextLevels", contextLevels);
                final String[] parts = contextLevels.split("\\s*(?:→|->)\\s*");
                if (parts.length > 0 && !parts[parts.length - 1].isBlank())
                {
                    obj.addProperty("contextLevel", parts[parts.length - 1].trim());
                }
            }
            obj.addProperty("standardCalls", step.getStandardCalls() > 0 ? step.getStandardCalls() : (matchedStats != null ? matchedStats.getStandardCalls() : 0));
            obj.addProperty("standardInputTokens", step.getStandardInputTokens() > 0 ? step.getStandardInputTokens() : (matchedStats != null ? matchedStats.getStandardInputTokens() : 0));
            obj.addProperty("standardOutputTokens", step.getStandardOutputTokens() > 0 ? step.getStandardOutputTokens() : (matchedStats != null ? matchedStats.getStandardOutputTokens() : 0));
            obj.addProperty("standardCachedTokens", step.getStandardCachedTokens() > 0 ? step.getStandardCachedTokens() : (matchedStats != null ? matchedStats.getStandardCachedTokens() : 0));
            obj.addProperty("verificationCalls", step.getVerificationCalls() > 0 ? step.getVerificationCalls() : (matchedStats != null ? matchedStats.getVerificationCalls() : 0));
            obj.addProperty("verificationInputTokens", step.getVerificationInputTokens() > 0 ? step.getVerificationInputTokens() : (matchedStats != null ? matchedStats.getVerificationInputTokens() : 0));
            obj.addProperty("verificationOutputTokens", step.getVerificationOutputTokens() > 0 ? step.getVerificationOutputTokens() : (matchedStats != null ? matchedStats.getVerificationOutputTokens() : 0));
            obj.addProperty("verificationCachedTokens", step.getVerificationCachedTokens() > 0 ? step.getVerificationCachedTokens() : (matchedStats != null ? matchedStats.getVerificationCachedTokens() : 0));
        }
        else if (matchedStats != null)
        {
            obj.addProperty("escalations", statsEscalations);
            String contextLevels = statsContextLevels;
            if ((contextLevels == null || contextLevels.isBlank()) && pbStep != null && pbStep.getContextLevel() != null)
            {
                contextLevels = pbStep.getContextLevel();
            }
            if (contextLevels != null && !contextLevels.isBlank())
            {
                obj.addProperty("contextLevels", contextLevels);
                final String[] parts = contextLevels.split("\\s*(?:→|->)\\s*");
                if (parts.length > 0 && !parts[parts.length - 1].isBlank())
                {
                    obj.addProperty("contextLevel", parts[parts.length - 1].trim());
                }
            }
            obj.addProperty("standardCalls", matchedStats.getStandardCalls());
            obj.addProperty("standardInputTokens", matchedStats.getStandardInputTokens());
            obj.addProperty("standardOutputTokens", matchedStats.getStandardOutputTokens());
            obj.addProperty("standardCachedTokens", matchedStats.getStandardCachedTokens());
            obj.addProperty("verificationCalls", matchedStats.getVerificationCalls());
            obj.addProperty("verificationInputTokens", matchedStats.getVerificationInputTokens());
            obj.addProperty("verificationOutputTokens", matchedStats.getVerificationOutputTokens());
            obj.addProperty("verificationCachedTokens", matchedStats.getVerificationCachedTokens());
        }
        else if (pbStep != null && pbStep.getContextLevel() != null && !pbStep.getContextLevel().isBlank())
        {
            final String contextLevels = pbStep.getContextLevel();
            obj.addProperty("contextLevels", contextLevels);
            final String[] parts = contextLevels.split("\\s*(?:→|->)\\s*");
            if (parts.length > 0 && !parts[parts.length - 1].isBlank())
            {
                obj.addProperty("contextLevel", parts[parts.length - 1].trim());
            }
        }
        return obj;
    }

    private static JsonObject serializeVerificationResult(final VerificationResult vr)
    {
        final JsonObject obj = new JsonObject();
        obj.addProperty("passed", vr.passed());

        final VerificationResult.OverallVerdict verdict = vr.getOverallVerdict();
        if (verdict != null)
        {
            final JsonObject verdictObj = new JsonObject();
            verdictObj.addProperty("passed", verdict.passed());
            if (verdict.summary() != null)
            {
                verdictObj.addProperty("summary", verdict.summary());
            }
            obj.add("overallVerdict", verdictObj);
        }

        final VerificationResult.Rubrics rubrics = vr.getRubrics();
        if (rubrics != null)
        {
            final JsonObject rubricsObj = new JsonObject();
            if (rubrics.intentMatch() != null)
            {
                rubricsObj.add("intentMatch", serializeRubricItem(rubrics.intentMatch()));
            }
            if (rubrics.visualDelta() != null)
            {
                rubricsObj.add("visualDelta", serializeRubricItem(rubrics.visualDelta()));
            }
            if (rubrics.absenceOfErrors() != null)
            {
                rubricsObj.add("absenceOfErrors", serializeRubricItem(rubrics.absenceOfErrors()));
            }
            obj.add("rubrics", rubricsObj);
        }
        return obj;
    }

    private static JsonObject serializeRubricItem(final VerificationResult.RubricItem item)
    {
        final JsonObject obj = new JsonObject();
        if (item.score() != null)
        {
            obj.addProperty("score", item.score());
        }
        if (item.analysis() != null)
        {
            obj.addProperty("analysis", item.analysis());
        }
        return obj;
    }

    private static JsonArray serializeSubSteps(final List<ReportStepEntry> subSteps)
    {
        final JsonArray arr = new JsonArray();
        if (subSteps != null)
        {
            for (final ReportStepEntry sub : subSteps)
            {
                if (sub != null)
                {
                    if (sub.getInstruction() != null && sub.getInstruction().contains("_include:"))
                    {
                        continue;
                    }
                    final JsonObject subObj = new JsonObject();
                    subObj.addProperty("stepIndex", sub.getStepIndex());
                    subObj.addProperty("index", sub.getStepIndex() >= 0 ? sub.getStepIndex() + 1 : 1);
                    subObj.addProperty("instruction", sub.getInstruction() != null ? sub.getInstruction() : "");
                    subObj.addProperty("rawInstruction", sub.getRawInstruction());
                    subObj.addProperty("file", sub.getSourceFile() != null ? sub.getSourceFile() : "");
                    if (sub.getLineNumber() > 0)
                    {
                        subObj.addProperty("line", sub.getLineNumber());
                    }
                    final String rawStatus = sub.getStatus() != null ? sub.getStatus().trim() : "pending";
                    final String normalizedStatus = "SUCCESS".equalsIgnoreCase(rawStatus) ? "passed"
                        : ("NOT RUN".equalsIgnoreCase(rawStatus) || "NOT_RUN".equalsIgnoreCase(rawStatus)) ? "not_run"
                        : rawStatus.toLowerCase(Locale.ROOT);
                    subObj.addProperty("status", normalizedStatus);
                    if (sub.getVerificationResult() != null && (!"failed".equalsIgnoreCase(normalizedStatus) || !sub.getVerificationResult().passed()))
                    {
                        subObj.add("verificationResult", serializeVerificationResult(sub.getVerificationResult()));
                    }
                    if (sub.isExpectedFailure())
                    {
                        subObj.addProperty("expectedFailure", true);
                    }
                    if (sub.getNotRunReason() != null && !sub.getNotRunReason().isBlank())
                    {
                        subObj.addProperty("notRunReason", sub.getNotRunReason());
                    }
                    subObj.addProperty("startTimeMs", sub.getStartTimeMs());
                    subObj.addProperty("durationMs", sub.getDurationMs());
                    subObj.addProperty("reasoning", sub.getReasoning());
                    if (sub.getReasonings() != null && !sub.getReasonings().isEmpty())
                    {
                        final List<String> subReasonings = new ArrayList<>(sub.getReasonings());
                        final JsonArray subReasoningsArr = new JsonArray();
                        for (final String sr : subReasonings)
                        {
                            if (sr != null && !sr.isBlank())
                            {
                                subReasoningsArr.add(sr.trim());
                            }
                        }
                        if (!subReasoningsArr.isEmpty())
                        {
                            subObj.add("reasonings", subReasoningsArr);
                        }
                    }
                    subObj.addProperty("failureReason", sub.getFailureReason());
                    if (sub.getFailureReason() != null && !sub.getFailureReason().isBlank())
                    {
                        subObj.addProperty("error", sub.getFailureReason());
                        subObj.addProperty("errorMessage", sub.getFailureReason());
                    }
                    if (sub.getContextLevels() != null && !sub.getContextLevels().isBlank())
                    {
                        subObj.addProperty("contextLevels", sub.getContextLevels());
                        final String cl = sub.getContextLevels();
                        final String[] parts = cl.split("\\s*(?:→|->)\\s*");
                        if (parts.length > 0 && !parts[parts.length - 1].isBlank())
                        {
                            subObj.addProperty("contextLevel", parts[parts.length - 1].trim());
                        }
                    }
                    if (!sub.getActions().isEmpty())
                    {
                        subObj.add("actions", serializeReportActions(sub.getActions()));
                    }
                    if (!sub.getScreenshots().isEmpty())
                    {
                        subObj.add("screenshots", serializeScreenshots(sub.getScreenshots()));
                    }
                    if (!sub.getLlmCalls().isEmpty())
                    {
                        subObj.add("llmCalls", serializeLlmCalls(sub.getLlmCalls()));
                    }
                    if (!sub.getSubSteps().isEmpty())
                    {
                        final JsonArray innerSubs = serializeSubSteps(sub.getSubSteps());
                        if (innerSubs.size() > 0)
                        {
                            subObj.add("subSteps", innerSubs);
                        }
                    }
                    arr.add(subObj);
                }
            }
        }
        return arr;
    }

    /**
     * Resolves the {@link ReportStepEntry} matching a serialized step, prioritizing exact global
     * step index matches before falling back to block-local index matches, and enforcing
     * instruction equality whenever both the step and report entry carry non-blank instruction text.
     *
     * @param report the active execution report
     * @param stepIndex block-local step index
     * @param globalIndex global flattened step index
     * @param expectedBlock target execution block name (before, steps, after)
     * @param rawInstruction raw step instruction
     * @param resolvedInstruction runtime-resolved step instruction
     * @return matching {@link ReportStepEntry}, or {@code null} if none matches
     */
    private static ReportStepEntry findMatchingReportStep(
        final TestExecutionReport report,
        final int stepIndex,
        final int globalIndex,
        final String expectedBlock,
        final String rawInstruction,
        final String resolvedInstruction
    )
    {
        if (report == null || report.getSteps() == null)
        {
            return null;
        }
        final ReportStepEntry globalMatch = findReportStepByIndex(
            report.getSteps(),
            globalIndex,
            expectedBlock,
            rawInstruction,
            resolvedInstruction
        );
        if (globalMatch != null)
        {
            return globalMatch;
        }
        return stepIndex != globalIndex
            ? findReportStepByIndex(report.getSteps(), stepIndex, expectedBlock, rawInstruction, resolvedInstruction)
            : null;
    }

    private static ReportStepEntry findReportStepByIndex(
        final List<ReportStepEntry> entries,
        final int targetIndex,
        final String expectedBlock,
        final String rawInstruction,
        final String resolvedInstruction
    )
    {
        final boolean hasStepInstruction = (rawInstruction != null && !rawInstruction.isBlank())
            || (resolvedInstruction != null && !resolvedInstruction.isBlank());
        for (final ReportStepEntry entry : entries)
        {
            if (entry == null || entry.getStepIndex() != targetIndex)
            {
                continue;
            }
            final String entryBlock = entry.getBlock();
            final boolean blockMatches = entryBlock == null || expectedBlock == null || expectedBlock.equalsIgnoreCase(entryBlock);
            if (!blockMatches)
            {
                continue;
            }
            final String entryRaw = entry.getRawInstruction();
            final String entryInst = entry.getInstruction();
            final boolean hasEntryInstruction = (entryRaw != null && !entryRaw.isBlank())
                || (entryInst != null && !entryInst.isBlank());
            final boolean matchesInstruction = (rawInstruction != null && !rawInstruction.isBlank()
                && (rawInstruction.equals(entryRaw) || rawInstruction.equals(entryInst)))
                || (resolvedInstruction != null && !resolvedInstruction.isBlank()
                    && (resolvedInstruction.equals(entryRaw) || resolvedInstruction.equals(entryInst)));
            if (matchesInstruction || !hasStepInstruction || !hasEntryInstruction)
            {
                return entry;
            }
        }
        return null;
    }
}
