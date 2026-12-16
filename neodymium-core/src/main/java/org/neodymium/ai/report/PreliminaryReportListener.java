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
package org.neodymium.ai.report;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.aeonbits.owner.Accessible;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.client.SutAttachment;
import org.neodymium.ai.client.TokenUsage;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.event.ExecutionEvent;
import org.neodymium.ai.event.ExecutionListener;
import org.neodymium.ai.event.diagnostic.DiagnosticErrorEvent;
import org.neodymium.ai.event.diagnostic.DiagnosticWarningEvent;
import org.neodymium.ai.event.llm.LlmResponseReceivedEvent;
import org.neodymium.ai.event.structural.ActionExecutedEvent;
import org.neodymium.ai.event.structural.SessionFinishedEvent;
import org.neodymium.ai.event.structural.StateCapturedEvent;
import org.neodymium.ai.event.structural.StepFinishedEvent;
import org.neodymium.ai.event.structural.StepStartedEvent;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.playbook.linter.PlaybookLinterFinding;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.pipeline.ExecutionContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.neodymium.ai.pipeline.StepStats;
import org.neodymium.ai.prompt.LlmResponseSanitizer;
import org.neodymium.ai.prompt.VisualRcaResult;
import org.neodymium.ai.telemetry.MetricsCollector;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolDefinition;
import org.neodymium.ai.util.AtomicFileUtils;
import org.neodymium.util.Neodymium;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Execution event listener subscribed to {@link org.neodymium.ai.event.ExecutionEventBus}
 * that incrementally aggregates step actions, LLM invocations, token metrics, diagnostic errors,
 * and state screenshots, generating standalone HTML, Markdown, and JSON test reports to disk
 * upon session finish.
 *
 * @author AI-generated: Gemini 3.7 Flash
 * @author Xceptance GmbH 2026
 */
public final class PreliminaryReportListener implements ExecutionListener
{
    private static final Logger LOGGER = LoggerFactory.getLogger(PreliminaryReportListener.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final DateTimeFormatter FILE_TIMESTAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.US);
    private static final Pattern NUMERIC_PATTERN = Pattern.compile("^\\d+$");
    private static final Pattern SUREFIRE_JVM_RUN_FORK_PATTERN = Pattern.compile("-jvmRun(\\d+)(?:\\s|$)");
    private static final AtomicLong REPORT_FILE_SEQUENCE = new AtomicLong(0);
    private static final String PROCESS_TAG = computeProcessTag();

    private static String computeProcessTag()
    {
        final long pid = ProcessHandle.current().pid();
        final String rawFork = System.getProperty("surefire.forkNumber");
        if (rawFork != null && NUMERIC_PATTERN.matcher(rawFork.trim()).matches())
        {
            return "f" + rawFork.trim() + "-p" + pid;
        }
        final String sunJavaCommand = System.getProperty("sun.java.command");
        if (sunJavaCommand != null && !sunJavaCommand.isBlank())
        {
            final Matcher matcher = SUREFIRE_JVM_RUN_FORK_PATTERN.matcher(sunJavaCommand);
            if (matcher.find())
            {
                return "f" + matcher.group(1) + "-p" + pid;
            }
        }
        return "p" + pid;
    }

    private final boolean isCustomOutputDirectory;
    private final Path outputDirectory;
    private final Set<DiskReportFormat> formats;
    private final boolean enabled;
    private final TestExecutionReport report = new TestExecutionReport();
    private final HtmlReportGenerator htmlGenerator = new HtmlReportGenerator();
    private final MarkdownReportGenerator markdownGenerator = new MarkdownReportGenerator();
    private final JsonReportGenerator jsonGenerator = new JsonReportGenerator();
    private final HtmlIndexReportGenerator indexGenerator = new HtmlIndexReportGenerator();

    private final Map<String, String> canonicalSystemPrompts = new ConcurrentHashMap<>();
    private TestExecutionReport.ReportStepEntry currentStep;
    private TestExecutionReport.ReportStepEntry currentParentStep;
    private final AtomicBoolean reportFlushed = new AtomicBoolean(false);
    private String lastBaseFileName;
    private int flushCount = 0;

    /**
     * Constructs a PreliminaryReportListener reading defaults from {@link AiConfiguration}.
     */
    public PreliminaryReportListener()
    {
        final AiConfiguration config = AiConfiguration.getInstance();
        this.enabled = config.isDiskReportEnabled();
        this.outputDirectory = Paths.get(config.getDiskReportDirectory());
        this.formats = DiskReportFormat.parseFormats(config.getDiskReportFormat());
        this.isCustomOutputDirectory = false;
        this.report.setStartTimeMs(System.currentTimeMillis());
    }

    /**
     * Constructs a PreliminaryReportListener with custom output directory and format set.
     *
     * @param outputDirectory output folder path
     * @param formats set of active report formats
     */
    public PreliminaryReportListener(final Path outputDirectory, final Set<DiskReportFormat> formats)
    {
        this(outputDirectory, formats, true);
    }

    /**
     * Constructs a PreliminaryReportListener with explicit directory, formats, and enabled flag.
     *
     * @param outputDirectory the target folder where preliminary report files are stored
     * @param formats the set of report formats to produce (HTML, Markdown, JSON)
     * @param enabled whether report emission is active
     */
    public PreliminaryReportListener(final Path outputDirectory, final Set<DiskReportFormat> formats, final boolean enabled)
    {
        this.isCustomOutputDirectory = outputDirectory != null;
        this.outputDirectory = outputDirectory != null ? outputDirectory : Paths.get(AiConfiguration.getInstance().getDiskReportDirectory());
        this.formats = formats != null ? formats : Set.of(DiskReportFormat.HTML, DiskReportFormat.MARKDOWN, DiskReportFormat.JSON);
        this.enabled = enabled;
        this.report.setStartTimeMs(System.currentTimeMillis());
    }

    public boolean isEnabled()
    {
        return this.enabled;
    }

    public Path getOutputDirectory()
    {
        return this.outputDirectory;
    }

    public Set<DiskReportFormat> getFormats()
    {
        return Collections.unmodifiableSet(this.formats);
    }

    public TestExecutionReport getReport()
    {
        return this.report;
    }

    /**
     * Returns the base filename of the most recently written report (without extension).
     *
     * @return the last generated base filename, or {@code null} if not yet flushed
     */
    public String getLastBaseFileName()
    {
        return this.lastBaseFileName;
    }

    /**
     * Returns the total count of times generated reports were flushed to disk.
     *
     * @return the flush count
     */
    public int getFlushCount()
    {
        return this.flushCount;
    }

    @Override
    public void onEvent(final ExecutionEvent event)
    {
        if (!this.enabled || event == null)
        {
            return;
        }

        try
        {
            handleEvent(event);
        }
        catch (final Throwable t)
        {
            LOGGER.warn("PreliminaryReportListener encountered error while processing event {}: {}", event.getClass().getSimpleName(), t.getMessage(), t);
        }
    }

    private void handleEvent(final ExecutionEvent event)
    {
        final ExecutionContext activeCtx = ExecutionContext.getActiveContext();

        if (event instanceof StepStartedEvent stepStarted)
        {
            if (this.currentStep != null && "RUNNING".equalsIgnoreCase(this.currentStep.getStatus()))
            {
                this.currentStep.setStatus("SUCCESS");
                if (this.currentStep.getDurationMs() <= 0 && this.currentStep.getStartTimeMs() > 0)
                {
                    this.currentStep.setDurationMs(Math.max(1, System.currentTimeMillis() - this.currentStep.getStartTimeMs()));
                }
            }

            final PlaybookStep pbStep = stepStarted.getStep();
            final String rawInstruction = pbStep != null ? pbStep.getRawInstruction() : null;
            final String stepInstruction = pbStep != null ? pbStep.getInstruction() : rawInstruction;
            String resolvedInstruction = stepInstruction;

            if (activeCtx != null && activeCtx.getSessionData() != null && stepInstruction != null)
            {
                try
                {
                    resolvedInstruction = activeCtx.getSessionData().resolveAvailableVariables(stepInstruction);
                }
                catch (final Exception ignored)
                {
                }
            }

            final TestExecutionReport.ReportStepEntry stepEntry = new TestExecutionReport.ReportStepEntry(stepStarted.getStepIndex(), resolvedInstruction);
            stepEntry.setRawInstruction(rawInstruction);
            stepEntry.setStartTimeMs(System.currentTimeMillis());
            stepEntry.setStatus("RUNNING");

            if (pbStep != null)
            {
                stepEntry.setSourceFile(pbStep.getSourceFile());
                stepEntry.setLineNumber(pbStep.getLineNumber());
                stepEntry.setBug(pbStep.isBug());
                stepEntry.setBugDetails(pbStep.getBugDetails());
                stepEntry.setOptional(pbStep.isOptional());
                stepEntry.setContinueOnError(pbStep.isContinueOnError());
                stepEntry.setNoHealing(pbStep.isNoHealing());
                stepEntry.setVisual(pbStep.isVisualOrLayoutStep());
                stepEntry.setMarker(pbStep.isMarker());
                stepEntry.setBlock(pbStep.getBlock());

                if (pbStep.getReasoning() != null)
                {
                    stepEntry.setReasoning(pbStep.getReasoning());
                }
                if (pbStep.getReasonings() != null && !pbStep.getReasonings().isEmpty())
                {
                    stepEntry.setReasonings(pbStep.getReasonings());
                }
            }
            else if (rawInstruction != null)
            {
                final boolean isVisualInstruction = PlaybookStep.VISUAL_PATTERN.matcher(rawInstruction).find()
                    || PlaybookStep.LAYOUT_PATTERN.matcher(rawInstruction).find();
                stepEntry.setVisual(isVisualInstruction);
                final boolean isMarkerInstruction = PlaybookStep.MARKER_PATTERN.matcher(rawInstruction).find();
                stepEntry.setMarker(isMarkerInstruction);
            }

            if (pbStep != null && pbStep.getParent() != null)
            {
                final PlaybookStep rootPb = pbStep.getRootStep();
                TestExecutionReport.ReportStepEntry parentEntry = null;

                // Match root parent from most recent steps backwards by instruction / rawInstruction
                for (int i = this.report.getSteps().size() - 1; i >= 0; i--)
                {
                    final TestExecutionReport.ReportStepEntry entry = this.report.getSteps().get(i);
                    final boolean matchesInstruction = rootPb.getInstruction() != null
                        && (rootPb.getInstruction().equals(entry.getRawInstruction())
                            || rootPb.getInstruction().equals(entry.getInstruction()));

                    if (matchesInstruction)
                    {
                        parentEntry = entry;
                        break;
                    }
                }

                if (parentEntry == null)
                {
                    // Reconstruct parent root entry if not present yet
                    final String pRaw = rootPb.getInstruction();
                    String pResolved = pRaw;
                    if (activeCtx != null && activeCtx.getSessionData() != null && pRaw != null)
                    {
                        try
                        {
                            pResolved = activeCtx.getSessionData().resolveAvailableVariables(pRaw);
                        }
                        catch (final Exception ignored)
                        {
                        }
                    }
                    parentEntry = new TestExecutionReport.ReportStepEntry(this.report.getSteps().size(), pResolved);
                    parentEntry.setRawInstruction(pRaw);
                    parentEntry.setSourceFile(rootPb.getSourceFile());
                    parentEntry.setLineNumber(rootPb.getLineNumber());
                    parentEntry.setBlock(rootPb.getBlock());
                    parentEntry.setStatus("SUCCESS");
                    parentEntry.setBug(rootPb.isBug());
                    parentEntry.setBugDetails(rootPb.getBugDetails());
                    parentEntry.setOptional(rootPb.isOptional());
                    parentEntry.setContinueOnError(rootPb.isContinueOnError());
                    parentEntry.setNoHealing(rootPb.isNoHealing());
                    parentEntry.setVisual(rootPb.isVisualOrLayoutStep());
                    parentEntry.setMarker(rootPb.isMarker());
                    this.report.addStep(parentEntry);
                }

                // If an intermediate parent container was added to parentEntry, remove it in favor of leaf sub-steps
                if (pbStep.getParent() != null && pbStep.getParent().getInstruction() != null)
                {
                    final String parentInstruction = pbStep.getParent().getInstruction();
                    parentEntry.removeSubStepIf(sub -> parentInstruction.equals(sub.getInstruction())
                        || parentInstruction.equals(sub.getRawInstruction())
                        || (sub.getInstruction() != null && sub.getInstruction().contains("_include:")));
                }

                TestExecutionReport.ReportStepEntry existingSub = null;
                for (final TestExecutionReport.ReportStepEntry sub : parentEntry.getSubSteps())
                {
                    if ((rawInstruction != null && (rawInstruction.equals(sub.getRawInstruction()) || rawInstruction.equals(sub.getInstruction())))
                        || (pbStep.getInstruction() != null && (pbStep.getInstruction().equals(sub.getRawInstruction()) || pbStep.getInstruction().equals(sub.getInstruction()))))
                    {
                        existingSub = sub;
                        break;
                    }
                }

                if (existingSub != null)
                {
                    existingSub.setStatus("RUNNING");
                    existingSub.setStartTimeMs(System.currentTimeMillis());
                    this.currentParentStep = parentEntry;
                    this.currentStep = existingSub;
                    return;
                }

                parentEntry.addSubStep(stepEntry);
                this.currentParentStep = parentEntry;
                this.currentStep = stepEntry;
                return;
            }

            if (pbStep != null && pbStep.hasSubSteps() && stepEntry.getSubSteps().isEmpty())
            {
                for (int s = 0; s < pbStep.getSubSteps().size(); s++)
                {
                    final PlaybookStep childStep = pbStep.getSubSteps().get(s);
                    final String cRaw = childStep.getRawInstruction() != null ? childStep.getRawInstruction() : childStep.getInstruction();
                    if (cRaw != null && cRaw.contains("_include:"))
                    {
                        continue;
                    }
                    String cResolved = childStep.getInstruction() != null ? childStep.getInstruction() : cRaw;
                    if (activeCtx != null && activeCtx.getSessionData() != null && cResolved != null)
                    {
                        try
                        {
                            cResolved = activeCtx.getSessionData().resolveAvailableVariables(cResolved);
                        }
                        catch (final Exception ignored)
                        {
                        }
                    }
                    final TestExecutionReport.ReportStepEntry childEntry = new TestExecutionReport.ReportStepEntry(s, cResolved);
                    childEntry.setRawInstruction(cRaw);
                    childEntry.setSourceFile(childStep.getSourceFile());
                    childEntry.setLineNumber(childStep.getLineNumber());
                    childEntry.setBlock(childStep.getBlock());
                    childEntry.setStatus("PENDING");
                    childEntry.setBug(childStep.isBug());
                    childEntry.setBugDetails(childStep.getBugDetails());
                    childEntry.setOptional(childStep.isOptional());
                    childEntry.setContinueOnError(childStep.isContinueOnError());
                    childEntry.setNoHealing(childStep.isNoHealing());
                    childEntry.setVisual(childStep.isVisualOrLayoutStep());
                    childEntry.setMarker(childStep.isMarker());
                    stepEntry.addSubStep(childEntry);
                }
            }

            this.report.addStep(stepEntry);
            this.currentParentStep = null;
            this.currentStep = stepEntry;
        }
        else if (event instanceof StepFinishedEvent stepFinished)
        {
            final PlaybookStep pbStep = stepFinished.getStep();
            final PlaybookStepStatus status = stepFinished.getStatus();

            TestExecutionReport.ReportStepEntry targetStep = null;
            if (pbStep != null)
            {
                final String pbInstr = pbStep.getInstruction();
                final String pbRaw = pbStep.getRawInstruction();
                if (this.currentStep != null && !isTerminalCompleted(this.currentStep.getStatus()))
                {
                    final boolean matchesCurrent = (pbInstr != null && (pbInstr.equals(this.currentStep.getRawInstruction()) || pbInstr.equals(this.currentStep.getInstruction())))
                        || (pbRaw != null && (pbRaw.equals(this.currentStep.getRawInstruction()) || pbRaw.equals(this.currentStep.getInstruction())));
                    if (matchesCurrent)
                    {
                        targetStep = this.currentStep;
                    }
                }

                if (targetStep == null)
                {
                    for (int i = this.report.getSteps().size() - 1; i >= 0; i--)
                    {
                        final TestExecutionReport.ReportStepEntry rootEntry = this.report.getSteps().get(i);
                        if (!isTerminalCompleted(rootEntry.getStatus())
                            && ((pbInstr != null && (pbInstr.equals(rootEntry.getRawInstruction()) || pbInstr.equals(rootEntry.getInstruction())))
                                || (pbRaw != null && (pbRaw.equals(rootEntry.getRawInstruction()) || pbRaw.equals(rootEntry.getInstruction())))))
                        {
                            targetStep = rootEntry;
                            break;
                        }
                        for (int j = rootEntry.getSubSteps().size() - 1; j >= 0; j--)
                        {
                            final TestExecutionReport.ReportStepEntry sub = rootEntry.getSubSteps().get(j);
                            if (!isTerminalCompleted(sub.getStatus())
                                && ((pbInstr != null && (pbInstr.equals(sub.getRawInstruction()) || pbInstr.equals(sub.getInstruction())))
                                    || (pbRaw != null && (pbRaw.equals(sub.getRawInstruction()) || pbRaw.equals(sub.getInstruction())))))
                            {
                                targetStep = sub;
                                break;
                            }
                        }
                        if (targetStep != null)
                        {
                            break;
                        }
                    }
                }
            }
            else
            {
                // Only fall back to currentStep or last step when the event step is completely untracked (pbStep == null)
                targetStep = this.currentStep;
                if (targetStep == null && !this.report.getSteps().isEmpty())
                {
                    targetStep = this.report.getSteps().get(this.report.getSteps().size() - 1);
                }
            }

            if (targetStep != null)
            {
                if (isTerminalCompleted(targetStep.getStatus()))
                {
                    return;
                }
                targetStep.setStatus(status != null ? status.name() : "SUCCESS");
                if (status == PlaybookStepStatus.FAILED && !targetStep.isOptional())
                {
                    this.report.setStatus("FAILED");
                    this.report.setSuccess(false);
                }
                final boolean isStepSuccess = "SUCCESS".equalsIgnoreCase(targetStep.getStatus())
                        || "PASSED".equalsIgnoreCase(targetStep.getStatus())
                        || "HEALED".equalsIgnoreCase(targetStep.getStatus());
                if (isStepSuccess)
                {
                    targetStep.setFailureReason(null);
                }
                if (targetStep.getStartTimeMs() > 0)
                {
                    targetStep.setDurationMs(System.currentTimeMillis() - targetStep.getStartTimeMs());
                }
                if (targetStep.getDurationMs() <= 0 && !targetStep.getSubSteps().isEmpty())
                {
                    long subSum = 0;
                    for (final TestExecutionReport.ReportStepEntry sub : targetStep.getSubSteps())
                    {
                        if (sub.getDurationMs() > 0)
                        {
                            subSum += sub.getDurationMs();
                        }
                    }
                    targetStep.setDurationMs(subSum);
                }
                if (pbStep != null)
                {
                    targetStep.setBug(pbStep.isBug());
                    targetStep.setMarker(pbStep.isMarker());
                    targetStep.setVisual(pbStep.isVisualOrLayoutStep());
                    if (pbStep.getBugDetails() != null)
                    {
                        targetStep.setBugDetails(pbStep.getBugDetails());
                    }
                    if (pbStep.getReasoning() != null && !pbStep.getReasoning().isBlank())
                    {
                        targetStep.setReasoning(pbStep.getReasoning());
                    }
                    if (pbStep.getReasonings() != null && !pbStep.getReasonings().isEmpty())
                    {
                        targetStep.setReasonings(pbStep.getReasonings());
                    }
                    if (!isStepSuccess && pbStep.getFailureReason() != null)
                    {
                        targetStep.setFailureReason(pbStep.getFailureReason());
                    }
                    if (pbStep.getNotRunReason() != null)
                    {
                        targetStep.setNotRunReason(pbStep.getNotRunReason());
                    }
                    if (pbStep.getSsimScore() != null)
                    {
                        targetStep.setSsimScore(pbStep.getSsimScore());
                    }
                    if (pbStep.getSsimMinScore() != null)
                    {
                        targetStep.setSsimMinScore(pbStep.getSsimMinScore());
                    }
                    else if (pbStep.getSsimScore() != null)
                    {
                        targetStep.setSsimMinScore(AiConfiguration.getInstance().getVisualSsimMinScore());
                    }
                    if (pbStep.getBaselineMatrixPng() != null)
                    {
                        targetStep.setBaselineMatrixPng(pbStep.getBaselineMatrixPng());
                    }
                    if (pbStep.getReplayMatrixPng() != null)
                    {
                        targetStep.setReplayMatrixPng(pbStep.getReplayMatrixPng());
                    }
                    if (pbStep.getScreenshotHashDim() != null)
                    {
                        targetStep.setScreenshotHashDim(pbStep.getScreenshotHashDim());
                    }
                    if (pbStep.getVerificationResult() != null && (isStepSuccess || !pbStep.getVerificationResult().passed()))
                    {
                        targetStep.setVerificationResult(pbStep.getVerificationResult());
                    }
                    else if (!isStepSuccess)
                    {
                        targetStep.setVerificationResult(null);
                    }
                    if (pbStep.getActions() != null && !pbStep.getActions().isEmpty())
                    {
                        if (isStepSuccess && targetStep.getActions().isEmpty())
                        {
                            for (final Action act : pbStep.getActions())
                            {
                                final TestExecutionReport.ReportActionEntry actionEntry = new TestExecutionReport.ReportActionEntry(
                                    act.getType(),
                                    act.getTarget(),
                                    act.getValue(),
                                    act.getDescription(),
                                    act.getReasoning(),
                                    true,
                                    null
                                );
                                if (act.getSubStepIndex() != null)
                                {
                                    actionEntry.setSubStepIndex(act.getSubStepIndex());
                                }
                                if (act.getSubStepInstruction() != null)
                                {
                                    actionEntry.setSubStepInstruction(act.getSubStepInstruction());
                                }
                                if (act.getFrame() != null && !act.getFrame().isBlank())
                                {
                                    actionEntry.setFrame(act.getFrame());
                                }
                                targetStep.addAction(actionEntry);
                            }
                        }
                        else if (!targetStep.getActions().isEmpty())
                        {
                            final List<Action> pActions = pbStep.getActions();
                            final List<TestExecutionReport.ReportActionEntry> rActions = targetStep.getActions();
                            int offset = 0;
                            if (rActions.size() > pActions.size())
                            {
                                final int candidateOffset = rActions.size() - pActions.size();
                                boolean trailingUnassigned = true;
                                for (int i = candidateOffset; i < rActions.size(); i++)
                                {
                                    final TestExecutionReport.ReportActionEntry tailEntry = rActions.get(i);
                                    if (tailEntry != null && tailEntry.getSubStepIndex() != null)
                                    {
                                        trailingUnassigned = false;
                                        break;
                                    }
                                }
                                if (trailingUnassigned)
                                {
                                    offset = candidateOffset;
                                }
                            }
                            for (int i = 0; i < pActions.size() && (offset + i) < rActions.size(); i++)
                            {
                                final Action pa = pActions.get(i);
                                final TestExecutionReport.ReportActionEntry ra = rActions.get(offset + i);
                                if (ra != null && pa != null)
                                {
                                    if (ra.getSubStepIndex() == null && pa.getSubStepIndex() != null)
                                    {
                                        ra.setSubStepIndex(pa.getSubStepIndex());
                                    }
                                    if ((ra.getSubStepInstruction() == null || ra.getSubStepInstruction().isBlank())
                                        && pa.getSubStepInstruction() != null && !pa.getSubStepInstruction().isBlank())
                                    {
                                        ra.setSubStepInstruction(pa.getSubStepInstruction());
                                    }
                                    if ((ra.getFrame() == null || ra.getFrame().isBlank())
                                        && pa.getFrame() != null && !pa.getFrame().isBlank())
                                    {
                                        ra.setFrame(pa.getFrame());
                                    }
                                }
                            }
                        }
                    }

                    if (pbStep.hasSubSteps() && targetStep.getSubSteps().isEmpty())
                    {
                        for (int s = 0; s < pbStep.getSubSteps().size(); s++)
                        {
                            final PlaybookStep childStep = pbStep.getSubSteps().get(s);
                            final String cRaw = childStep.getRawInstruction() != null ? childStep.getRawInstruction() : childStep.getInstruction();
                            String cResolved = childStep.getInstruction() != null ? childStep.getInstruction() : cRaw;
                            if (activeCtx != null && activeCtx.getSessionData() != null && cResolved != null)
                            {
                                try
                                {
                                    cResolved = activeCtx.getSessionData().resolveAvailableVariables(cResolved);
                                }
                                catch (final Exception ignored)
                                {
                                }
                            }
                            final TestExecutionReport.ReportStepEntry childEntry = new TestExecutionReport.ReportStepEntry(s, cResolved);
                            childEntry.setRawInstruction(cRaw);
                            childEntry.setSourceFile(childStep.getSourceFile());
                            childEntry.setLineNumber(childStep.getLineNumber());
                            childEntry.setBlock(childStep.getBlock());
                            childEntry.setStatus(childStep.getStatus() != null ? childStep.getStatus().name() : "PENDING");
                            if (childStep.getFailureReason() != null)
                            {
                                childEntry.setFailureReason(childStep.getFailureReason());
                            }
                            if (childStep.getDurationMs() != null && childStep.getDurationMs() > 0)
                            {
                                childEntry.setDurationMs(childStep.getDurationMs());
                            }
                            if (childStep.getActions() != null && !childStep.getActions().isEmpty())
                            {
                                for (final Action act : childStep.getActions())
                                {
                                    final TestExecutionReport.ReportActionEntry actionEntry = new TestExecutionReport.ReportActionEntry(
                                        act.getType(),
                                        act.getTarget(),
                                        act.getValue(),
                                        act.getDescription(),
                                        act.getReasoning(),
                                        true,
                                        null
                                    );
                                    if (act.getSubStepIndex() != null)
                                    {
                                        actionEntry.setSubStepIndex(act.getSubStepIndex());
                                    }
                                    else
                                    {
                                        actionEntry.setSubStepIndex(s);
                                    }
                                    if (act.getSubStepInstruction() != null)
                                    {
                                        actionEntry.setSubStepInstruction(act.getSubStepInstruction());
                                    }
                                    else
                                    {
                                        actionEntry.setSubStepInstruction(childEntry.getInstruction());
                                    }
                                    if (act.getFrame() != null && !act.getFrame().isBlank())
                                    {
                                        actionEntry.setFrame(act.getFrame());
                                    }
                                    childEntry.addAction(actionEntry);
                                }
                            }
                            childEntry.setBug(childStep.isBug());
                            childEntry.setBugDetails(childStep.getBugDetails());
                            childEntry.setOptional(childStep.isOptional());
                            childEntry.setContinueOnError(childStep.isContinueOnError());
                            childEntry.setNoHealing(childStep.isNoHealing());
                            childEntry.setVisual(childStep.isVisualOrLayoutStep());
                            childEntry.setMarker(childStep.isMarker());
                            targetStep.addSubStep(childEntry);
                        }
                    }
                    else if (pbStep.hasSubSteps() && !targetStep.getSubSteps().isEmpty())
                    {
                        final boolean isStepHealed = "HEALED".equalsIgnoreCase(targetStep.getStatus());
                        for (int s = 0; s < pbStep.getSubSteps().size() && s < targetStep.getSubSteps().size(); s++)
                        {
                            final PlaybookStep childStep = pbStep.getSubSteps().get(s);
                            final TestExecutionReport.ReportStepEntry childEntry = targetStep.getSubSteps().get(s);
                            final boolean isChildRecovered = isStepHealed
                                && !childEntry.isOptional()
                                && !childEntry.isContinueOnError()
                                && childStep.getStatus() != null
                                && childStep.getStatus() != PlaybookStepStatus.FAILED
                                && !childStep.isFailed();
                            if (isChildRecovered)
                            {
                                childEntry.removeActionIf(a -> a != null && !a.isSuccess());
                                childEntry.setFailureReason(null);
                            }
                            if (childEntry.getActions().isEmpty() && !targetStep.getActions().isEmpty())
                            {
                                for (final TestExecutionReport.ReportActionEntry act : targetStep.getActions())
                                {
                                    if (act.getSubStepIndex() != null && act.getSubStepIndex() == s)
                                    {
                                        childEntry.addAction(act);
                                    }
                                }
                            }
                            if (childEntry.getActions().isEmpty() && childStep.getActions() != null && !childStep.getActions().isEmpty())
                            {
                                for (final Action act : childStep.getActions())
                                {
                                    final TestExecutionReport.ReportActionEntry actionEntry = new TestExecutionReport.ReportActionEntry(
                                        act.getType(),
                                        act.getTarget(),
                                        act.getValue(),
                                        act.getDescription(),
                                        act.getReasoning(),
                                        true,
                                        null
                                    );
                                    actionEntry.setHealed(act.isHealed());
                                    if (act.getExpectedTarget() != null && !act.getExpectedTarget().isBlank())
                                    {
                                        actionEntry.setExpectedTarget(act.getExpectedTarget());
                                    }
                                    if (act.getSubStepIndex() != null)
                                    {
                                        actionEntry.setSubStepIndex(act.getSubStepIndex());
                                    }
                                    else
                                    {
                                        actionEntry.setSubStepIndex(s);
                                    }
                                    if (act.getSubStepInstruction() != null)
                                    {
                                        actionEntry.setSubStepInstruction(act.getSubStepInstruction());
                                    }
                                    else
                                    {
                                        actionEntry.setSubStepInstruction(childEntry.getInstruction());
                                    }
                                    if (act.getFrame() != null && !act.getFrame().isBlank())
                                    {
                                        actionEntry.setFrame(act.getFrame());
                                    }
                                    childEntry.addAction(actionEntry);
                                }
                            }
                            if ((isStepSuccess || !targetStep.getActions().isEmpty()) && childStep.getDurationMs() != null && childStep.getDurationMs() > 0 && childEntry.getDurationMs() <= 0)
                            {
                                childEntry.setDurationMs(childStep.getDurationMs());
                            }
                            if ((isStepSuccess || !targetStep.getActions().isEmpty())
                                && childStep.getStatus() != null
                                && (childEntry.getStatus() == null
                                    || "PENDING".equalsIgnoreCase(childEntry.getStatus())
                                    || "RUNNING".equalsIgnoreCase(childEntry.getStatus())
                                    || (isChildRecovered && "FAILED".equalsIgnoreCase(childEntry.getStatus()))))
                            {
                                childEntry.setStatus(childStep.getStatus().name());
                                if (!isChildRecovered && childStep.getFailureReason() != null)
                                {
                                    childEntry.setFailureReason(childStep.getFailureReason());
                                }
                            }
                        }
                    }

                    if (!targetStep.getSubSteps().isEmpty() && !targetStep.getActions().isEmpty())
                    {
                        for (int s = 0; s < targetStep.getSubSteps().size(); s++)
                        {
                            final TestExecutionReport.ReportStepEntry sub = targetStep.getSubSteps().get(s);
                            if (sub.getActions().isEmpty())
                            {
                                for (final TestExecutionReport.ReportActionEntry act : targetStep.getActions())
                                {
                                    if (act.getSubStepIndex() != null && act.getSubStepIndex() == s)
                                    {
                                        sub.addAction(act);
                                    }
                                }
                            }
                        }
                    }

                    if (!targetStep.getSubSteps().isEmpty() && !targetStep.getScreenshots().isEmpty())
                    {
                        for (int s = 0; s < targetStep.getSubSteps().size(); s++)
                        {
                            final TestExecutionReport.ReportStepEntry sub = targetStep.getSubSteps().get(s);
                            if (sub.getScreenshots().isEmpty())
                            {
                                for (final TestExecutionReport.ReportScreenshotEntry sc : targetStep.getScreenshots())
                                {
                                    if (sc.getSubStepIndex() == s)
                                    {
                                        sub.addScreenshot(sc);
                                    }
                                }
                            }
                        }
                    }
                }

                if (!targetStep.getSubSteps().isEmpty())
                {
                    final String parentFailure = targetStep.getFailureReason() != null ? targetStep.getFailureReason() : "";
                    final boolean isAbortiveFailure = parentFailure.contains("Token budget exceeded")
                            || parentFailure.contains("timeout")
                            || parentFailure.contains("Fatal environment")
                            || parentFailure.contains("aborted");

                    boolean failureEncountered = false;
                    for (int s = 0; s < targetStep.getSubSteps().size(); s++)
                    {
                        final TestExecutionReport.ReportStepEntry sub = targetStep.getSubSteps().get(s);
                        if ("FAILED".equalsIgnoreCase(sub.getStatus()))
                        {
                            failureEncountered = true;
                            continue;
                        }
                        if ("SKIPPED".equalsIgnoreCase(sub.getStatus()) || sub.isNotRun())
                        {
                            continue;
                        }
                        if (isStepSuccess)
                        {
                            if (sub.getStatus() == null || "PENDING".equalsIgnoreCase(sub.getStatus()) || "RUNNING".equalsIgnoreCase(sub.getStatus()))
                            {
                                sub.setStatus("SUCCESS");
                            }
                        }
                        else if (isAbortiveFailure)
                        {
                            // In abortive infrastructure failures (e.g. token budget or timeout), do not fabricate SUCCESS on unexecuted steps
                            // or blame an expected bug for the parent abort
                            if (!sub.getActions().isEmpty() && sub.getActions().stream().allMatch(TestExecutionReport.ReportActionEntry::isSuccess))
                            {
                                sub.setStatus("SUCCESS");
                            }
                            else if (!failureEncountered)
                            {
                                sub.setStatus("FAILED");
                                if (sub.getFailureReason() == null)
                                {
                                    sub.setFailureReason(targetStep.getFailureReason());
                                }
                                failureEncountered = true;
                            }
                            else
                            {
                                sub.setStatus("NOT RUN");
                                sub.setNotRunReason("Not executed because of failure in step #" + (targetStep.getStepIndex() + 1));
                            }
                        }
                        else
                        {
                            if (sub.isBug())
                            {
                                sub.setStatus("FAILED");
                                if (sub.getFailureReason() == null)
                                {
                                    sub.setFailureReason(targetStep.getFailureReason());
                                }
                                failureEncountered = true;
                            }
                            else if (failureEncountered)
                            {
                                if (sub.getStatus() == null || "RUNNING".equalsIgnoreCase(sub.getStatus()))
                                {
                                    sub.setStatus("PENDING");
                                }
                            }
                            else if (!sub.getActions().isEmpty() && sub.getActions().stream().allMatch(TestExecutionReport.ReportActionEntry::isSuccess))
                            {
                                sub.setStatus("SUCCESS");
                            }
                            else if (sub.getStatus() == null || "PENDING".equalsIgnoreCase(sub.getStatus()) || "RUNNING".equalsIgnoreCase(sub.getStatus()))
                            {
                                final boolean hasLaterBug = targetStep.getSubSteps().stream().anyMatch(TestExecutionReport.ReportStepEntry::isBug);
                                sub.setStatus((isStepSuccess || hasLaterBug) ? "SUCCESS" : "NOT RUN");
                                if (!isStepSuccess && !hasLaterBug)
                                {
                                    sub.setNotRunReason("Not executed because of failure in step #" + (targetStep.getStepIndex() + 1));
                                }
                            }
                        }
                    }
                    if (!isStepSuccess && !targetStep.getActions().isEmpty() && targetStep.getSubSteps().stream().noneMatch(sub -> "FAILED".equalsIgnoreCase(sub.getStatus())))
                    {
                        final TestExecutionReport.ReportStepEntry lastSub = targetStep.getSubSteps().get(targetStep.getSubSteps().size() - 1);
                        final boolean lastSubSucceeded = "SUCCESS".equalsIgnoreCase(lastSub.getStatus())
                            && (!lastSub.getActions().isEmpty() && lastSub.getActions().stream().allMatch(TestExecutionReport.ReportActionEntry::isSuccess));
                        if (!lastSubSucceeded)
                        {
                            lastSub.setStatus("FAILED");
                            lastSub.setFailureReason(targetStep.getFailureReason());
                        }
                    }
                }

                StepStats matchedStats = null;
                if (activeCtx != null)
                {
                    @SuppressWarnings("unchecked")
                    final Map<PlaybookStep, StepStats> stepStatsMap =
                        (Map<PlaybookStep, StepStats>) activeCtx.getTransientData().get("execution.stepStatsMap");
                    if (stepStatsMap != null && pbStep != null)
                    {
                        matchedStats = stepStatsMap.get(pbStep);
                    }
                    if (matchedStats == null)
                    {
                        final Object curStatsObj = activeCtx.getTransientData().get("KEY_CURRENT_STEP_STATS");
                        if (curStatsObj instanceof StepStats curS)
                        {
                            matchedStats = curS;
                        }
                    }
                }
                if (matchedStats != null)
                {
                    mergeStepStats(targetStep, matchedStats);
                }
                if (targetStep.getContextLevels() == null && pbStep != null && pbStep.getContextLevel() != null && !pbStep.getContextLevel().isBlank())
                {
                    targetStep.setContextLevels(pbStep.getContextLevel());
                }
                recalculateMetrics();

                this.currentStep = targetStep;
                if (pbStep == null || pbStep.getParent() == null || targetStep == this.currentParentStep)
                {
                    this.currentParentStep = null;
                }
            }
        }
        else if (event instanceof ActionExecutedEvent actionExecuted)
        {
            if (this.currentStep != null && actionExecuted.getAction() != null)
            {
                final Action action = actionExecuted.getAction();
                final Action resolvedAction = actionExecuted.getResolvedAction();
                final TestExecutionReport.ReportActionEntry actionEntry = new TestExecutionReport.ReportActionEntry(
                    action.getType(),
                    action.getTarget(),
                    action.getValue(),
                    action.getDescription(),
                    action.getReasoning(),
                    actionExecuted.isSuccess(),
                    actionExecuted.getPhase()
                );
                if (resolvedAction != null)
                {
                    actionEntry.setResolvedTarget(resolvedAction.getTarget());
                    actionEntry.setResolvedValue(resolvedAction.getValue());
                }
                actionEntry.setHealed(actionExecuted.isHealed());
                final String origTarget = (resolvedAction != null && resolvedAction.getExpectedTarget() != null && !resolvedAction.getExpectedTarget().isBlank())
                    ? resolvedAction.getExpectedTarget()
                    : ((action.getExpectedTarget() != null && !action.getExpectedTarget().isBlank()) ? action.getExpectedTarget() : action.getTarget());
                actionEntry.setExpectedTarget(origTarget);
                if (actionExecuted.getPhase() != null)
                {
                    this.currentStep.setMultiStage(true);
                }
                if (action.getSubStepIndex() != null)
                {
                    actionEntry.setSubStepIndex(action.getSubStepIndex());
                }
                if (action.getSubStepInstruction() != null)
                {
                    actionEntry.setSubStepInstruction(action.getSubStepInstruction());
                }
                final String effectiveFrame = (resolvedAction != null && resolvedAction.getFrame() != null && !resolvedAction.getFrame().isBlank())
                    ? resolvedAction.getFrame()
                    : action.getFrame();
                if (effectiveFrame != null && !effectiveFrame.isBlank())
                {
                    actionEntry.setFrame(effectiveFrame);
                }
                if (actionExecuted.isHealed() && actionExecuted.isSuccess())
                {
                    final Integer targetSubIdx = action.getSubStepIndex();
                    if (targetSubIdx != null)
                    {
                        this.currentStep.removeActionIf(
                            a -> a != null && !a.isSuccess()
                                && (a.getSubStepIndex() == null || targetSubIdx.equals(a.getSubStepIndex())));
                    }
                    else
                    {
                        this.currentStep.removeActionIf(a -> a != null && !a.isSuccess());
                        for (final TestExecutionReport.ReportStepEntry subEntry : this.currentStep.getSubSteps())
                        {
                            if (subEntry != null && !subEntry.isOptional() && !subEntry.isContinueOnError())
                            {
                                subEntry.removeActionIf(a -> a != null && !a.isSuccess());
                            }
                        }
                    }
                }
                this.currentStep.addAction(actionEntry);
                if (action.getSubStepIndex() != null && !this.currentStep.getSubSteps().isEmpty())
                {
                    final int sIdx = action.getSubStepIndex();
                    if (sIdx >= 0 && sIdx < this.currentStep.getSubSteps().size())
                    {
                        final TestExecutionReport.ReportStepEntry subEntry = this.currentStep.getSubSteps().get(sIdx);
                        if (actionExecuted.isHealed() && actionExecuted.isSuccess())
                        {
                            subEntry.removeActionIf(a -> a != null && !a.isSuccess());
                        }
                        subEntry.addAction(actionEntry);
                        if (actionExecuted.isSuccess())
                        {
                            if (actionExecuted.isHealed())
                            {
                                subEntry.setStatus("HEALED");
                                subEntry.setFailureReason(null);
                            }
                            else if (!"HEALED".equalsIgnoreCase(subEntry.getStatus())
                                && !"FAILED".equalsIgnoreCase(subEntry.getStatus()))
                            {
                                subEntry.setStatus("SUCCESS");
                            }
                        }
                    }
                }
            }
        }
        else if (event instanceof LlmResponseReceivedEvent llmReceived)
        {
            final int stepIdx;
            final int subStepIdx;
            if (this.currentParentStep != null)
            {
                stepIdx = this.currentParentStep.getStepIndex();
                int sIdx = this.currentParentStep.getSubSteps().indexOf(this.currentStep);
                if (sIdx < 0 && this.currentStep != null)
                {
                    sIdx = this.currentStep.getStepIndex();
                }
                subStepIdx = sIdx;
            }
            else if (this.currentStep != null)
            {
                stepIdx = this.currentStep.getStepIndex();
                subStepIdx = -1;
            }
            else
            {
                stepIdx = -1;
                subStepIdx = -1;
            }

            final String callBlock;
            if (this.currentParentStep != null && this.currentParentStep.getBlock() != null)
            {
                callBlock = this.currentParentStep.getBlock();
            }
            else if (this.currentStep != null && this.currentStep.getBlock() != null)
            {
                callBlock = this.currentStep.getBlock();
            }
            else
            {
                callBlock = "steps";
            }

            final TestExecutionReport.ReportLlmCallEntry callEntry = new TestExecutionReport.ReportLlmCallEntry();
            callEntry.setStepIndex(stepIdx);
            callEntry.setSubStepIndex(subStepIdx);
            callEntry.setBlock(callBlock);
            callEntry.setCapability(llmReceived.getCapability());
            callEntry.setDurationMs(llmReceived.getDurationMs());

            if (llmReceived.getRequest() != null)
            {
                final String rawSystemPrompt = llmReceived.getRequest().systemMessage();
                if (rawSystemPrompt != null && !rawSystemPrompt.isBlank())
                {
                    callEntry.setSystemPrompt(this.canonicalSystemPrompts.computeIfAbsent(rawSystemPrompt, Function.identity()));
                }
                else
                {
                    callEntry.setSystemPrompt(rawSystemPrompt);
                }
                if (llmReceived.getRequest().isMultiTurn())
                {
                    callEntry.setUserPrompt(llmReceived.getRequest().dialogueConversationFormatted());
                }
                else
                {
                    callEntry.setUserPrompt(llmReceived.getRequest().userMessage());
                }
                if (llmReceived.getRequest().hasTools())
                {
                    callEntry.setAvailableTools(llmReceived.getRequest().tools().stream()
                            .map(ToolDefinition::toFormattedSummary)
                            .toList());
                }
            }

            if (llmReceived.getResponse() != null)
            {
                callEntry.setModelName(llmReceived.getResponse().modelName());
                if (llmReceived.getResponse().hasThinking())
                {
                    callEntry.setThinking(llmReceived.getResponse().thinking().trim());
                }
                else if (llmReceived.getResponse().hasToolCalls())
                {
                    for (final ToolCall tc : llmReceived.getResponse().toolCalls())
                    {
                        if ("complete_step".equals(tc.toolName()) && tc.arguments() != null && tc.arguments().hasNonNull("summary"))
                        {
                            final String s = tc.arguments().path("summary").asText("").trim();
                            if (!s.isBlank())
                            {
                                callEntry.setThinking(s);
                                break;
                            }
                        }
                    }
                }

                final String content = llmReceived.getResponse().content();
                if (callEntry.getThinking() == null && content != null && !content.isBlank())
                {
                    try
                    {
                        final String json = LlmResponseSanitizer.extractJson(content);
                        if (!json.isBlank())
                        {
                            final JsonNode node = OBJECT_MAPPER.readTree(json);
                            if (node.hasNonNull("thought") && !node.path("thought").asText().isBlank())
                            {
                                callEntry.setThinking(node.path("thought").asText().trim());
                            }
                            else if (node.hasNonNull("reasoning") && !node.path("reasoning").asText().isBlank())
                            {
                                callEntry.setThinking(node.path("reasoning").asText().trim());
                            }
                            else if (node.hasNonNull("actions") && node.path("actions").isArray() && !node.path("actions").isEmpty())
                            {
                                final JsonNode firstAction = node.path("actions").get(0);
                                if (firstAction.hasNonNull("reasoning") && !firstAction.path("reasoning").asText().isBlank())
                                {
                                    callEntry.setThinking(firstAction.path("reasoning").asText().trim());
                                }
                            }
                        }
                    }
                    catch (final Exception ignored)
                    {
                    }
                }

                if (content != null && !content.isBlank())
                {
                    if (llmReceived.getResponse().hasToolCalls())
                    {
                        callEntry.setResponseContent(content + "\n\nTool Calls: " + llmReceived.getResponse().toolCalls());
                    }
                    else
                    {
                        callEntry.setResponseContent(content);
                    }
                }
                else if (llmReceived.getResponse().hasToolCalls())
                {
                    callEntry.setResponseContent("Tool Calls: " + llmReceived.getResponse().toolCalls());
                }
                else
                {
                    callEntry.setResponseContent(content);
                }

                final TokenUsage usage = llmReceived.getResponse().tokenUsage();
                if (usage != null)
                {
                    callEntry.setInputTokens(usage.inputTokenCount());
                    callEntry.setOutputTokens(usage.outputTokenCount());
                    callEntry.setCachedTokens(usage.cachedTokenCount());
                    callEntry.setTotalTokens(usage.totalTokenCount());
                    callEntry.setEstimatedCostUsd(MetricsCollector.calculateCost(usage, llmReceived.getResponse().modelName()));
                }

                if (callEntry.getResponseContent() != null && callEntry.getResponseContent().contains("\"status\": \"CONTINUE\""))
                {
                    if (this.currentStep != null)
                    {
                        this.currentStep.setMultiStage(true);
                    }
                }
            }

            this.report.addLlmCall(callEntry);
            if (this.currentStep != null)
            {
                this.currentStep.addLlmCall(callEntry);
            }
        }
        else if (event instanceof StateCapturedEvent stateCaptured)
        {
            if (stateCaptured.getState() != null && stateCaptured.getState().getAttachments() != null)
            {
                final int stepIdx;
                final int subStepIdx;
                if (this.currentParentStep != null)
                {
                    stepIdx = this.currentParentStep.getStepIndex();
                    int sIdx = this.currentParentStep.getSubSteps().indexOf(this.currentStep);
                    if (sIdx < 0 && this.currentStep != null)
                    {
                        sIdx = this.currentStep.getStepIndex();
                    }
                    subStepIdx = sIdx;
                }
                else if (this.currentStep != null)
                {
                    stepIdx = this.currentStep.getStepIndex();
                    subStepIdx = -1;
                }
                else
                {
                    stepIdx = 0;
                    subStepIdx = -1;
                }

                final boolean isVisual = this.currentStep != null && this.currentStep.isVisual();
                final boolean isMarker = (stateCaptured.getState() != null
                    && stateCaptured.getState().getTextContent() != null
                    && stateCaptured.getState().getTextContent().startsWith("Visual Markers"))
                    || (this.currentStep != null && this.currentStep.isMarker());
                final String stepLabel = (stepIdx >= 0)
                    ? (subStepIdx >= 0 ? "Step #" + (stepIdx + 1) + "." + (subStepIdx + 1) : "Step #" + (stepIdx + 1))
                    : "Step";
                final String label = stepLabel + (isMarker ? " (Visual Markers Overlay)" : (isVisual ? " (Visual Verification)" : " Capture"));

                for (final SutAttachment attachment : stateCaptured.getState().getAttachments())
                {
                    if (attachment != null && attachment.base64Data() != null && !attachment.base64Data().isEmpty())
                    {
                        if (this.currentStep != null)
                        {
                            final boolean alreadyHas = this.currentStep.getScreenshots().stream()
                                .anyMatch(s -> s.getBase64Data() != null && s.getBase64Data().equals(attachment.base64Data()));
                            if (alreadyHas)
                            {
                                continue;
                            }
                        }

                        final TestExecutionReport.ReportScreenshotEntry screenshot = new TestExecutionReport.ReportScreenshotEntry(
                            label,
                            stepIdx,
                            attachment.mediaType() != null ? attachment.mediaType() : "image/png",
                            attachment.base64Data(),
                            System.currentTimeMillis()
                        );
                        screenshot.setSubStepIndex(subStepIdx);
                        this.report.addScreenshot(screenshot);
                        if (this.currentStep != null)
                        {
                            this.currentStep.addScreenshot(screenshot);
                        }
                        if (this.currentParentStep != null && this.currentParentStep != this.currentStep)
                        {
                            final Object curStepObj = activeCtx != null ? activeCtx.getTransientData().get(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP) : null;
                            final boolean isModelStepFailed = curStepObj instanceof PlaybookStep pb
                                && (pb.isFailed() || (pb.getParent() != null && pb.getParent().isFailed()));
                            final boolean hasExecError = activeCtx != null
                                && (activeCtx.getTransientData().get(ExecutionContext.KEY_LAST_EXECUTION_ERROR) != null
                                    || activeCtx.getTransientData().get("KEY_LAST_STEP_FAILURE") != null);

                            final boolean isFailureCapture = isModelStepFailed || hasExecError
                                || (this.currentStep != null && "FAILED".equalsIgnoreCase(this.currentStep.getStatus()))
                                || "FAILED".equalsIgnoreCase(this.currentParentStep.getStatus())
                                || "FAILED".equalsIgnoreCase(this.report.getStatus());
                            if (isFailureCapture)
                            {
                                final boolean alreadyHasParent = this.currentParentStep.getScreenshots().stream()
                                    .anyMatch(s -> s.getBase64Data() != null && s.getBase64Data().equals(attachment.base64Data()));
                                if (!alreadyHasParent)
                                {
                                    this.currentParentStep.addScreenshot(screenshot);
                                }
                            }
                        }
                        LOGGER.debug("   📸 Recorded screenshot for {}: \"{}\" | Dimensions: {}",
                            stepLabel, label, screenshot.getDimensions() != null ? screenshot.getDimensions() : "unknown");
                    }
                }
            }
        }
        else if (event instanceof DiagnosticErrorEvent errorEvent)
        {
            final String msg = errorEvent.getMessage();
            if (msg != null && (msg.startsWith("Visual RCA analysis:") || msg.startsWith("Visual RCA Diagnosis:")))
            {
                final String cleanRca = msg.replaceFirst("^Visual RCA (analysis|Diagnosis):\\s*", "").trim();
                if (this.report.getVisualRcaExplanation() == null)
                {
                    this.report.setVisualRcaExplanation(cleanRca);
                }
            }
            else if (this.report.getFailureReason() == null)
            {
                this.report.setFailureReason(msg);
            }

            if (errorEvent.getCause() != null)
            {
                if (this.report.getFailureStackTrace() == null)
                {
                    final StringWriter sw = new StringWriter();
                    errorEvent.getCause().printStackTrace(new PrintWriter(sw));
                    this.report.setFailureStackTrace(sw.toString());
                }
                if (this.report.getFailureReason() == null)
                {
                    Throwable root = errorEvent.getCause();
                    while (root.getCause() != null && root != root.getCause())
                    {
                        root = root.getCause();
                    }
                    this.report.setFailureReason(root.getMessage() != null ? root.getMessage() : root.toString());
                }
            }
        }
        else if (event instanceof DiagnosticWarningEvent warningEvent)
        {
            this.report.addWarning(warningEvent.getMessage());
        }
        else if (event instanceof SessionFinishedEvent sessionFinished)
        {
            final long now = System.currentTimeMillis();
            this.report.setEndTimeMs(now);
            final long totalDuration = (this.report.getStartTimeMs() > 0)
                ? Math.max(sessionFinished.getDurationMs(), now - this.report.getStartTimeMs())
                : sessionFinished.getDurationMs();
            this.report.setDurationMs(totalDuration);

            final boolean hasFailingSteps = hasNonOptionalFailedSteps();
            final boolean wasAlreadyFailed = "FAILED".equalsIgnoreCase(this.report.getStatus()) || hasFailingSteps;
            final boolean cumulativeSuccess = !wasAlreadyFailed && sessionFinished.isSuccess();
            this.report.setSuccess(cumulativeSuccess);
            this.report.setStatus(cumulativeSuccess ? "PASSED" : "FAILED");
            this.report.addWarnings(sessionFinished.getWarnings());

            if (cumulativeSuccess)
            {
                this.report.setFailureReason(null);
                this.report.setFailureStackTrace(null);
            }

            populateContextMetadata();
            resolveUnfinishedSteps();
            recalculateMetrics();

            if (!this.report.isExpectedFailure()
                && (hasNonOptionalFailedSteps() || (this.report.getMetrics() != null && this.report.getMetrics().getFailedSteps() > 0)))
            {
                this.report.setSuccess(false);
                this.report.setStatus("FAILED");
            }

            flushReport();
        }
    }

    private boolean hasNonOptionalFailedSteps()
    {
        for (final TestExecutionReport.ReportStepEntry step : this.report.getSteps())
        {
            if ("FAILED".equalsIgnoreCase(step.getStatus()) && !step.isOptional() && !step.isExpectedFailure())
            {
                return true;
            }
            for (final TestExecutionReport.ReportStepEntry sub : step.getSubSteps())
            {
                if ("FAILED".equalsIgnoreCase(sub.getStatus()) && !sub.isOptional() && !sub.isExpectedFailure())
                {
                    return true;
                }
            }
        }
        return false;
    }

    void resolveUnfinishedSteps()
    {
        final List<TestExecutionReport.ReportStepEntry> rootSteps = this.report.getSteps();
        if (rootSteps.isEmpty())
        {
            return;
        }

        final List<TestExecutionReport.ReportStepEntry> leafSteps = new ArrayList<>();
        for (final TestExecutionReport.ReportStepEntry root : rootSteps)
        {
            collectLeafSteps(root, leafSteps);
        }

        if (this.report.isSuccess())
        {
            for (final TestExecutionReport.ReportStepEntry leaf : leafSteps)
            {
                if ("RUNNING".equalsIgnoreCase(leaf.getStatus()) || "PENDING".equalsIgnoreCase(leaf.getStatus()) || leaf.getStatus() == null)
                {
                    leaf.setStatus("SUCCESS");
                    if (leaf.getDurationMs() <= 0 && leaf.getStartTimeMs() > 0)
                    {
                        leaf.setDurationMs(Math.max(1, System.currentTimeMillis() - leaf.getStartTimeMs()));
                    }
                }
            }
        }
        else
        {
            // The session failed. Find the failing leaf step that caused the session failure.
            int failedIndex = -1;
            for (int i = 0; i < leafSteps.size(); i++)
            {
                final TestExecutionReport.ReportStepEntry leaf = leafSteps.get(i);
                if ("FAILED".equalsIgnoreCase(leaf.getStatus()) && !leaf.isOptional())
                {
                    failedIndex = i;
                    break;
                }
            }

            if (failedIndex == -1)
            {
                // No step was explicitly marked FAILED yet.
                // Find the active running step (or this.currentStep), or the last non-skipped step.
                for (int i = 0; i < leafSteps.size(); i++)
                {
                    final TestExecutionReport.ReportStepEntry leaf = leafSteps.get(i);
                    if (leaf == this.currentStep || "RUNNING".equalsIgnoreCase(leaf.getStatus()))
                    {
                        failedIndex = i;
                        break;
                    }
                }
                if (failedIndex == -1)
                {
                    failedIndex = leafSteps.size() - 1;
                }
            }

            final TestExecutionReport.ReportStepEntry failedLeaf = leafSteps.get(failedIndex);
            final String failedStepLabel = resolveStepDisplayLabel(failedLeaf, rootSteps, failedIndex);

            for (int i = 0; i < leafSteps.size(); i++)
            {
                final TestExecutionReport.ReportStepEntry leaf = leafSteps.get(i);
                if (i < failedIndex)
                {
                    // Steps executed before the failure completed successfully
                    if ("RUNNING".equalsIgnoreCase(leaf.getStatus()) || "PENDING".equalsIgnoreCase(leaf.getStatus()) || leaf.getStatus() == null)
                    {
                        leaf.setStatus("SUCCESS");
                        if (leaf.getDurationMs() <= 0 && leaf.getStartTimeMs() > 0)
                        {
                            leaf.setDurationMs(Math.max(1, System.currentTimeMillis() - leaf.getStartTimeMs()));
                        }
                    }
                }
                else if (i == failedIndex)
                {
                    // The failing step
                    leaf.setStatus("FAILED");
                    if (leaf.getFailureReason() == null && this.report.getFailureReason() != null)
                    {
                        leaf.setFailureReason(this.report.getFailureReason());
                    }
                    if (leaf.getDurationMs() <= 0 && leaf.getStartTimeMs() > 0)
                    {
                        leaf.setDurationMs(Math.max(1, System.currentTimeMillis() - leaf.getStartTimeMs()));
                    }
                }
                else
                {
                    // Steps after the failure were not executed
                    if ("RUNNING".equalsIgnoreCase(leaf.getStatus()) || "PENDING".equalsIgnoreCase(leaf.getStatus())
                        || leaf.isNotRun() || leaf.getStatus() == null)
                    {
                        leaf.setStatus("NOT RUN");
                        leaf.setFailureReason(null);
                        if (leaf.getNotRunReason() == null || leaf.getNotRunReason().isBlank())
                        {
                            leaf.setNotRunReason("Not executed because step " + failedStepLabel + " failed.");
                        }
                    }
                }
            }
        }

        // Propagate status and durations to parent steps
        for (final TestExecutionReport.ReportStepEntry root : rootSteps)
        {
            resolveParentStepStatus(root);
        }
    }

    private static boolean isTerminalCompleted(final String status)
    {
        if (status == null || status.isBlank())
        {
            return false;
        }
        final String upper = status.trim().toUpperCase();
        return "SUCCESS".equals(upper)
            || "PASSED".equals(upper)
            || "FAILED".equals(upper)
            || "HEALED".equals(upper)
            || "SKIPPED".equals(upper)
            || "NOT RUN".equals(upper)
            || "NOT_RUN".equals(upper);
    }

    private String resolveStepDisplayLabel(final TestExecutionReport.ReportStepEntry leaf, final List<TestExecutionReport.ReportStepEntry> rootSteps, final int leafIndex)
    {
        if (leaf != null)
        {
            for (int r = 0; r < rootSteps.size(); r++)
            {
                final TestExecutionReport.ReportStepEntry root = rootSteps.get(r);
                if (root == leaf)
                {
                    return "#" + (r + 1);
                }
                for (int s = 0; s < root.getSubSteps().size(); s++)
                {
                    if (root.getSubSteps().get(s) == leaf)
                    {
                        return "#" + (r + 1) + "." + (s + 1);
                    }
                }
            }
            if (leaf.getParent() != null)
            {
                final int parentIdx = Math.max(0, leaf.getParent().getStepIndex());
                final int subIdx = Math.max(0, leaf.getStepIndex());
                return "#" + (parentIdx + 1) + "." + (subIdx + 1);
            }
            if (leaf.getStepIndex() >= 0)
            {
                return "#" + (leaf.getStepIndex() + 1);
            }
        }
        return "#" + (leafIndex + 1);
    }

    private void collectLeafSteps(final TestExecutionReport.ReportStepEntry entry, final List<TestExecutionReport.ReportStepEntry> leafList)
    {
        if (entry == null)
        {
            return;
        }
        if (entry.getSubSteps().isEmpty())
        {
            leafList.add(entry);
        }
        else
        {
            for (final TestExecutionReport.ReportStepEntry sub : entry.getSubSteps())
            {
                collectLeafSteps(sub, leafList);
            }
        }
    }

    private void resolveParentStepStatus(final TestExecutionReport.ReportStepEntry step)
    {
        if (step == null || step.getSubSteps().isEmpty())
        {
            return;
        }

        long totalSubDuration = 0;
        boolean anyFailed = false;
        boolean anyHealed = "HEALED".equalsIgnoreCase(step.getStatus());
        boolean allSuccess = true;
        boolean allSkipped = true;
        boolean allNotRun = true;
        String firstFailedReason = null;
        String firstNotRunReason = null;

        for (final TestExecutionReport.ReportStepEntry sub : step.getSubSteps())
        {
            resolveParentStepStatus(sub);
            totalSubDuration += sub.getDurationMs();
            final String subStatus = sub.getStatus();
            if ("FAILED".equalsIgnoreCase(subStatus))
            {
                if (!sub.isOptional())
                {
                    anyFailed = true;
                    allSuccess = false;
                    allSkipped = false;
                    allNotRun = false;
                    if (firstFailedReason == null && sub.getFailureReason() != null)
                    {
                        firstFailedReason = sub.getFailureReason();
                    }
                }
                else
                {
                    allSkipped = false;
                    allNotRun = false;
                }
            }
            else if ("SUCCESS".equalsIgnoreCase(subStatus) || "PASSED".equalsIgnoreCase(subStatus) || "HEALED".equalsIgnoreCase(subStatus))
            {
                if ("HEALED".equalsIgnoreCase(subStatus) || sub.isHealed())
                {
                    anyHealed = true;
                }
                allSkipped = false;
                allNotRun = false;
            }
            else if ("SKIPPED".equalsIgnoreCase(subStatus))
            {
                allSuccess = false;
                allNotRun = false;
            }
            else if ("NOT RUN".equalsIgnoreCase(subStatus) || "NOT_RUN".equalsIgnoreCase(subStatus) || "UNREACHED".equalsIgnoreCase(subStatus))
            {
                allSuccess = false;
                allSkipped = false;
                if (firstNotRunReason == null && sub.getNotRunReason() != null)
                {
                    firstNotRunReason = sub.getNotRunReason();
                }
            }
            else
            {
                allSuccess = false;
                allSkipped = false;
                allNotRun = false;
            }
        }

        if (anyFailed)
        {
            step.setStatus("FAILED");
            if (step.getFailureReason() == null)
            {
                step.setFailureReason(firstFailedReason);
            }
            if (step.getScreenshots().isEmpty())
            {
                for (final TestExecutionReport.ReportStepEntry sub : step.getSubSteps())
                {
                    if ("FAILED".equalsIgnoreCase(sub.getStatus()) && !sub.getScreenshots().isEmpty())
                    {
                        for (final TestExecutionReport.ReportScreenshotEntry sc : sub.getScreenshots())
                        {
                            final boolean alreadyHas = step.getScreenshots().stream()
                                .anyMatch(s -> s.getBase64Data() != null && s.getBase64Data().equals(sc.getBase64Data()));
                            if (!alreadyHas)
                            {
                                step.addScreenshot(sc);
                            }
                        }
                    }
                }
            }
        }
        else if (allNotRun)
        {
            step.setStatus("NOT RUN");
            step.setFailureReason(null);
            step.setNotRunReason(firstNotRunReason);
        }
        else if (allSkipped)
        {
            step.setStatus("SKIPPED");
            step.setFailureReason(null);
        }
        else if (allSuccess || (firstNotRunReason == null && !anyFailed))
        {
            step.setStatus(anyHealed ? "HEALED" : "SUCCESS");
            step.setFailureReason(null);
        }
        else
        {
            step.setStatus(this.report.isSuccess() ? (anyHealed ? "HEALED" : "SUCCESS") : "NOT RUN");
            if (!this.report.isSuccess() && step.getNotRunReason() == null)
            {
                step.setNotRunReason(firstNotRunReason);
            }
        }

        if (step.getDurationMs() <= 0)
        {
            step.setDurationMs(totalSubDuration);
        }
    }

    private void populateContextMetadata()
    {
        final ExecutionContext ctx = ExecutionContext.getActiveContext();
        if (ctx != null)
        {
            if (this.report.getTestClass() == null)
            {
                final String tc = (String) ctx.getTransientData().get("testClass");
                if (tc != null)
                {
                    this.report.setTestClass(tc);
                }
            }
            if (this.report.getTestMethod() == null)
            {
                final String tm = (String) ctx.getTransientData().get("testMethod");
                if (tm != null)
                {
                    this.report.setTestMethod(tm);
                }
            }
            if (this.report.getDatasetId() == null)
            {
                final String ds = (String) ctx.getTransientData().get(ExecutionContext.KEY_ACTIVE_DATASET_LABEL);
                if (ds != null)
                {
                    this.report.setDatasetId(ds);
                }
            }
            if (this.report.getExecutionMode() == null)
            {
                final Object mode = ctx.getTransientData().get(ExecutionContext.KEY_EXECUTION_MODE);
                if (mode != null)
                {
                    this.report.setExecutionMode(String.valueOf(mode));
                }
            }
            if (this.report.getPlaybookFile() == null)
            {
                final String pb = (String) ctx.getTransientData().get("playbookFile");
                if (pb != null)
                {
                    this.report.setPlaybookFile(pb);
                }
            }
            if (this.report.getTags().isEmpty())
            {
                final Object tagsObj = ctx.getTransientData().get("testTags");
                if (tagsObj instanceof Collection<?> col)
                {
                    for (final Object item : col)
                    {
                        if (item != null)
                        {
                            this.report.addTag(item.toString());
                        }
                    }
                }
            }
            if (this.report.getVisualRcaResult() == null)
            {
                final Object rcaResult = ctx.getTransientData().get(ExecutionContext.KEY_VISUAL_RCA_RESULT);
                if (rcaResult instanceof VisualRcaResult vr)
                {
                    this.report.setVisualRcaResult(vr);
                }
            }
            if (this.report.getVisualRcaExplanation() == null)
            {
                final String rca = (String) ctx.getTransientData().get(ExecutionContext.KEY_VISUAL_RCA_EXPLANATION);
                if (rca != null)
                {
                    this.report.setVisualRcaExplanation(rca);
                }
            }
            if (this.report.getFailureReason() == null && !this.report.isSuccess())
            {
                final Object lastErr = ctx.getTransientData().get(ExecutionContext.KEY_LAST_EXECUTION_ERROR);
                if (lastErr instanceof Throwable t)
                {
                    this.report.setFailureReason(t.getMessage() != null ? t.getMessage() : t.toString());
                    if (this.report.getFailureStackTrace() == null)
                    {
                        final StringWriter sw = new StringWriter();
                        t.printStackTrace(new PrintWriter(sw));
                        this.report.setFailureStackTrace(sw.toString());
                    }
                }
                else if (lastErr != null)
                {
                    this.report.setFailureReason(lastErr.toString());
                }
            }

            @SuppressWarnings("unchecked")
            final List<PlaybookLinterFinding> linterFindings = (List<PlaybookLinterFinding>) ctx.getTransientData().get(ExecutionContext.KEY_PLAYBOOK_LINTER_FINDINGS);
            if (linterFindings != null && !linterFindings.isEmpty())
            {
                this.report.addLinterFindings(linterFindings);
            }

            @SuppressWarnings("unchecked")
            final List<PlaybookLinterFinding> postFlightFindings = (List<PlaybookLinterFinding>) ctx.getTransientData().get(ExecutionContext.KEY_POST_FLIGHT_LINTER_FINDINGS);
            if (postFlightFindings != null && !postFlightFindings.isEmpty())
            {
                this.report.addPostFlightFindings(postFlightFindings);
            }
        }

        if (this.report.getFailureReason() == null && !this.report.isSuccess())
        {
            for (final TestExecutionReport.ReportStepEntry st : this.report.getSteps())
            {
                if (st.getFailureReason() != null && !st.getFailureReason().isBlank())
                {
                    this.report.setFailureReason(st.getFailureReason());
                    break;
                }
                for (final TestExecutionReport.ReportStepEntry subSt : st.getSubSteps())
                {
                    if (subSt.getFailureReason() != null && !subSt.getFailureReason().isBlank())
                    {
                        this.report.setFailureReason(subSt.getFailureReason());
                        break;
                    }
                }
                if (this.report.getFailureReason() != null)
                {
                    break;
                }
            }
        }

        if (this.report.getTestName() == null)
        {
            final String globalTestName = Neodymium.getTestName();
            if (globalTestName != null && !globalTestName.isBlank())
            {
                this.report.setTestName(globalTestName);
            }
            else if (this.report.getTestClass() != null)
            {
                final String simpleName = extractSimpleClassName(this.report.getTestClass());
                final String method = this.report.getTestMethod() != null ? this.report.getTestMethod() : "test";
                this.report.setTestName(simpleName + "." + method);
            }
            else
            {
                this.report.setTestName("AI_Test_Run");
            }
        }

        populateActiveProperties();
    }

    private void populateActiveProperties()
    {
        final Map<String, String> propertiesMap = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

        // 1. Neodymium configuration properties via Accessible
        try
        {
            if (Neodymium.configuration() instanceof Accessible acc)
            {
                for (final String propName : acc.propertyNames())
                {
                    final String val = acc.getProperty(propName, null);
                    if (val != null)
                    {
                        propertiesMap.put(propName, maskIfSensitive(propName, val));
                    }
                }
            }
        }
        catch (final Throwable ignored)
        {
        }

        // 2. AiConfiguration properties
        try
        {
            final AiConfiguration aiConfig = AiConfiguration.getInstance();
            if (aiConfig != null)
            {
                for (final Map.Entry<String, String> entry : aiConfig.getAllProperties().entrySet())
                {
                    if (entry.getKey() != null && entry.getValue() != null)
                    {
                        propertiesMap.put(entry.getKey(), maskIfSensitive(entry.getKey(), entry.getValue()));
                    }
                }
            }
        }
        catch (final Throwable ignored)
        {
        }

        // 3. Neodymium test data properties
        try
        {
            if (Neodymium.getData() != null)
            {
                for (final Map.Entry<String, String> entry : Neodymium.getData().entrySet())
                {
                    if (entry.getKey() != null && entry.getValue() != null)
                    {
                        propertiesMap.put(entry.getKey(), maskIfSensitive(entry.getKey(), entry.getValue()));
                    }
                }
            }
        }
        catch (final Throwable ignored)
        {
        }

        // 4. System properties (filtering standard JVM internals)
        try
        {
            final Properties sysProps = System.getProperties();
            if (sysProps != null)
            {
                for (final String key : sysProps.stringPropertyNames())
                {
                    if (isRelevantSystemProperty(key))
                    {
                        final String val = sysProps.getProperty(key);
                        if (val != null)
                        {
                            propertiesMap.put(key, maskIfSensitive(key, val));
                        }
                    }
                }
            }
        }
        catch (final Throwable ignored)
        {
        }

        this.report.setActiveProperties(propertiesMap);
    }

    private static boolean isRelevantSystemProperty(final String key)
    {
        if (key == null || key.isBlank())
        {
            return false;
        }
        final String lower = key.toLowerCase(Locale.ROOT);
        return !lower.startsWith("java.") && !lower.startsWith("sun.") && !lower.startsWith("jdk.")
            && !lower.startsWith("user.") && !lower.startsWith("os.") && !lower.startsWith("file.")
            && !lower.startsWith("path.") && !lower.startsWith("line.") && !lower.startsWith("awt.")
            && !lower.startsWith("org.gradle.") && !lower.startsWith("idea.") && !lower.startsWith("surefire.");
    }

    private static String maskIfSensitive(final String key, final String value)
    {
        if (key == null || value == null || value.isEmpty())
        {
            return value;
        }
        final String lower = key.toLowerCase(Locale.ROOT);
        if (lower.contains("apikey") || lower.contains("api_key") || lower.contains("api.key")
            || lower.contains("secret") || lower.contains("password") || lower.contains("token")
            || lower.contains("credential") || lower.contains("privatekey") || lower.contains("private_key")
            || lower.contains("passphrase") || lower.contains("authorization"))
        {
            return "••••••••";
        }
        return value;
    }

    void recalculateMetrics()
    {
        final TestExecutionReport.ReportMetrics m = this.report.getMetrics();
        final List<TestExecutionReport.ReportStepEntry> steps = this.report.getSteps();

        m.setTotalSteps(steps.size());
        int healed = 0;
        int failed = 0;
        int skipped = 0;
        int notRun = 0;

        for (final TestExecutionReport.ReportStepEntry step : steps)
        {
            final String st = step.getStatus() != null ? step.getStatus().toUpperCase() : "";
            if ("FAILED".equals(st))
            {
                if (!step.isExpectedFailure())
                {
                    failed++;
                }
            }
            else if ("SKIPPED".equals(st))
            {
                skipped++;
            }
            else if ("NOT RUN".equals(st) || "NOT_RUN".equals(st) || "UNREACHED".equals(st))
            {
                notRun++;
            }
            else if (step.isHealed())
            {
                healed++;
            }
        }
        m.setHealedSteps(healed);
        m.setFailedSteps(failed);
        m.setSkippedSteps(skipped);
        m.setNotRunSteps(notRun);

        final ExecutionContext ctx = ExecutionContext.getActiveContext();
        if (ctx != null)
        {
            final Integer replays = (Integer) ctx.getTransientData().get(ExecutionContext.KEY_TOTAL_REPLAYS);
            if (replays != null)
            {
                m.setTotalReplays(replays);
            }
            final Integer cacheHits = (Integer) ctx.getTransientData().get(ExecutionContext.KEY_INTERNAL_CACHE_HITS);
            if (cacheHits != null)
            {
                m.setInternalCacheHits(cacheHits);
            }

            final Integer stdCallsObj = (Integer) ctx.getTransientData().get(ExecutionContext.KEY_STANDARD_CALL_COUNT);
            final Integer judgeCallsObj = (Integer) ctx.getTransientData().get(ExecutionContext.KEY_JUDGE_CALL_COUNT);
            final Integer verifCallsObj = (Integer) ctx.getTransientData().get(ExecutionContext.KEY_VERIFICATION_CALL_COUNT);
            final Integer rcaCallsObj = (Integer) ctx.getTransientData().get(ExecutionContext.KEY_RCA_CALL_COUNT);
            final Integer linterCallsObj = (Integer) ctx.getTransientData().get(ExecutionContext.KEY_LINTER_CALL_COUNT);
            final Integer postFlightCallsObj = (Integer) ctx.getTransientData().get(ExecutionContext.KEY_POST_FLIGHT_LINTER_CALL_COUNT);

            final TokenUsage standardUsage = (TokenUsage) ctx.getTransientData().get(ExecutionContext.KEY_STANDARD_TOKEN_USAGE);
            final TokenUsage judgeUsage = (TokenUsage) ctx.getTransientData().get(ExecutionContext.KEY_JUDGE_TOKEN_USAGE);
            final TokenUsage verificationUsage = (TokenUsage) ctx.getTransientData().get(ExecutionContext.KEY_VERIFICATION_TOKEN_USAGE);
            final TokenUsage rcaUsage = (TokenUsage) ctx.getTransientData().get(ExecutionContext.KEY_RCA_TOKEN_USAGE);
            final TokenUsage linterUsage = (TokenUsage) ctx.getTransientData().get(ExecutionContext.KEY_LINTER_TOKEN_USAGE);
            final TokenUsage postFlightUsage = (TokenUsage) ctx.getTransientData().get(ExecutionContext.KEY_POST_FLIGHT_LINTER_TOKEN_USAGE);

            TokenUsage effectiveStandardUsage = standardUsage;
            int standardCalls = stdCallsObj != null ? stdCallsObj : (standardUsage != null ? 1 : 0);
            if (effectiveStandardUsage == null && this.report.getLlmCalls() != null && !this.report.getLlmCalls().isEmpty())
            {
                long fallbackIn = 0;
                long fallbackOut = 0;
                long fallbackCached = 0;
                long fallbackTotal = 0;
                int fallbackCalls = 0;
                for (final TestExecutionReport.ReportLlmCallEntry call : this.report.getLlmCalls())
                {
                    final String capability = call.getCapability();
                    if (!"LINTER".equalsIgnoreCase(capability) && !"POST_FLIGHT_LINTER".equalsIgnoreCase(capability)
                            && !"JUDGE".equalsIgnoreCase(capability) && !"JUDGE_DISCUSSION".equalsIgnoreCase(capability)
                            && !"VERIFICATION".equalsIgnoreCase(capability)
                            && !"RCA".equalsIgnoreCase(capability) && !"VISUAL_RCA".equalsIgnoreCase(capability))
                    {
                        fallbackIn += call.getInputTokens();
                        fallbackOut += call.getOutputTokens();
                        fallbackCached += call.getCachedTokens();
                        fallbackTotal += call.getTotalTokens();
                        fallbackCalls++;
                    }
                }
                if (fallbackCalls > 0)
                {
                    effectiveStandardUsage = new TokenUsage((int) fallbackIn, (int) fallbackOut, (int) fallbackTotal, (int) fallbackCached);
                    if (standardCalls == 0)
                    {
                        standardCalls = fallbackCalls;
                    }
                }
            }

            final int judgeCalls = judgeCallsObj != null ? judgeCallsObj : (judgeUsage != null ? 1 : 0);
            final int verificationCalls = verifCallsObj != null ? verifCallsObj : (verificationUsage != null ? 1 : 0);
            final int rcaCalls = rcaCallsObj != null ? rcaCallsObj : (rcaUsage != null ? 1 : 0);
            final int linterCalls = linterCallsObj != null ? linterCallsObj : (linterUsage != null ? 1 : 0);
            final int postFlightCalls = postFlightCallsObj != null ? postFlightCallsObj : (postFlightUsage != null ? 1 : 0);

            final String activeModel = (String) ctx.getTransientData().getOrDefault(ExecutionContext.KEY_ACTIVE_MODEL, "default");

            final TestExecutionReport.CategoryTokenUsage actCat = buildCategoryUsage(standardCalls, effectiveStandardUsage, activeModel);
            final TestExecutionReport.CategoryTokenUsage judgeCat = buildCategoryUsage(judgeCalls, judgeUsage, activeModel);
            final TestExecutionReport.CategoryTokenUsage verifCat = buildCategoryUsage(verificationCalls, verificationUsage, activeModel);
            final TestExecutionReport.CategoryTokenUsage rcaCat = buildCategoryUsage(rcaCalls, rcaUsage, activeModel);
            final TestExecutionReport.CategoryTokenUsage linterCat = buildCategoryUsage(linterCalls, linterUsage, activeModel);
            final TestExecutionReport.CategoryTokenUsage postFlightCat = buildCategoryUsage(postFlightCalls, postFlightUsage, activeModel);

            m.setAction(actCat);
            m.setJudge(judgeCat);
            m.setVerification(verifCat);
            m.setVisualRca(rcaCat);
            m.setLinter(linterCat);
            m.setPostFlightLinter(postFlightCat);

            final int totalCalls = standardCalls + judgeCalls + verificationCalls + rcaCalls + linterCalls + postFlightCalls;
            final long totalIn = actCat.getInputTokens() + judgeCat.getInputTokens() + verifCat.getInputTokens() + rcaCat.getInputTokens() + linterCat.getInputTokens() + postFlightCat.getInputTokens();
            final long totalOut = actCat.getOutputTokens() + judgeCat.getOutputTokens() + verifCat.getOutputTokens() + rcaCat.getOutputTokens() + linterCat.getOutputTokens() + postFlightCat.getOutputTokens();
            final long totalCached = actCat.getCachedTokens() + judgeCat.getCachedTokens() + verifCat.getCachedTokens() + rcaCat.getCachedTokens() + linterCat.getCachedTokens() + postFlightCat.getCachedTokens();
            final double totalCost = actCat.getEstimatedCostUsd() + judgeCat.getEstimatedCostUsd() + verifCat.getEstimatedCostUsd() + rcaCat.getEstimatedCostUsd() + linterCat.getEstimatedCostUsd() + postFlightCat.getEstimatedCostUsd();

            if (totalCalls > 0 || totalIn > 0)
            {
                m.setTotalLlmCalls(totalCalls);
                m.setTokenUsageInput(totalIn);
                m.setTokenUsageOutput(totalOut);
                m.setTokenUsageCached(totalCached);
                m.setTotalTokens(totalIn + totalOut);
                m.setEstimatedCostUsd(totalCost);

                final TestExecutionReport.CategoryTokenUsage totCat = new TestExecutionReport.CategoryTokenUsage(totalCalls, totalIn, totalOut, totalCached, totalCost);
                m.setTotal(totCat);
            }
            else
            {
                recalculateFromDirectLlmCalls(m);
            }

            @SuppressWarnings("unchecked")
            final List<StepStats> stepStatsList = (List<StepStats>) ctx.getTransientData().get("execution.stepStatsList");
            if (stepStatsList != null && !stepStatsList.isEmpty())
            {
                final Map<String, Integer> contextLevelCounts = new LinkedHashMap<>();
                int totalEscalations = 0;

                for (int i = 0; i < stepStatsList.size(); i++)
                {
                    final StepStats stats = stepStatsList.get(i);
                    totalEscalations += aggregateStepStats(stats, contextLevelCounts);

                    if (i < steps.size())
                    {
                        final TestExecutionReport.ReportStepEntry stepEntry = steps.get(i);
                        mergeStepStats(stepEntry, stats);
                    }
                }

                m.setTotalEscalations(totalEscalations);
                m.setContextLevelCounts(contextLevelCounts);
            }
        }
        else
        {
            recalculateFromDirectLlmCalls(m);
        }
    }

    private static TestExecutionReport.CategoryTokenUsage buildCategoryUsage(final int calls, final TokenUsage usage, final String modelName)
    {
        final long in = usage != null ? usage.inputTokenCount() : 0;
        final long out = usage != null ? usage.outputTokenCount() : 0;
        final long cached = usage != null ? usage.cachedTokenCount() : 0;
        final double cost = usage != null ? MetricsCollector.calculateCost(usage, modelName) : 0.0;
        return new TestExecutionReport.CategoryTokenUsage(calls, in, out, cached, cost);
    }

    private void recalculateFromDirectLlmCalls(final TestExecutionReport.ReportMetrics m)
    {
        final List<TestExecutionReport.ReportLlmCallEntry> calls = this.report.getLlmCalls();
        if (calls == null)
        {
            return;
        }

        m.setTotalLlmCalls(calls.size());

        long inTokens = 0;
        long outTokens = 0;
        long cachedTokens = 0;
        double cost = 0.0;

        int actCalls = 0;
        long actIn = 0;
        long actOut = 0;
        long actCached = 0;
        double actCost = 0.0;

        int judgeCalls = 0;
        long judgeIn = 0;
        long judgeOut = 0;
        long judgeCached = 0;
        double judgeCost = 0.0;

        int verifCalls = 0;
        long verifIn = 0;
        long verifOut = 0;
        long verifCached = 0;
        double verifCost = 0.0;

        int rcaCalls = 0;
        long rcaIn = 0;
        long rcaOut = 0;
        long rcaCached = 0;
        double rcaCost = 0.0;

        int linterCalls = 0;
        long linterIn = 0;
        long linterOut = 0;
        long linterCached = 0;
        double linterCost = 0.0;

        int postFlightCalls = 0;
        long postFlightIn = 0;
        long postFlightOut = 0;
        long postFlightCached = 0;
        double postFlightCost = 0.0;

        for (final TestExecutionReport.ReportLlmCallEntry call : calls)
        {
            inTokens += call.getInputTokens();
            outTokens += call.getOutputTokens();
            cachedTokens += call.getCachedTokens();
            cost += call.getEstimatedCostUsd();

            final String cap = call.getCapability();
            if ("RCA".equalsIgnoreCase(cap) || "VISUAL_RCA".equalsIgnoreCase(cap))
            {
                rcaIn += call.getInputTokens();
                rcaOut += call.getOutputTokens();
                rcaCached += call.getCachedTokens();
                rcaCost += call.getEstimatedCostUsd();
                rcaCalls++;
            }
            else if ("JUDGE".equalsIgnoreCase(cap) || "JUDGE_DISCUSSION".equalsIgnoreCase(cap))
            {
                judgeIn += call.getInputTokens();
                judgeOut += call.getOutputTokens();
                judgeCached += call.getCachedTokens();
                judgeCost += call.getEstimatedCostUsd();
                judgeCalls++;
            }
            else if ("VERIFICATION".equalsIgnoreCase(cap))
            {
                verifIn += call.getInputTokens();
                verifOut += call.getOutputTokens();
                verifCached += call.getCachedTokens();
                verifCost += call.getEstimatedCostUsd();
                verifCalls++;
            }
            else if ("LINTER".equalsIgnoreCase(cap))
            {
                linterIn += call.getInputTokens();
                linterOut += call.getOutputTokens();
                linterCached += call.getCachedTokens();
                linterCost += call.getEstimatedCostUsd();
                linterCalls++;
            }
            else if ("POST_FLIGHT_LINTER".equalsIgnoreCase(cap))
            {
                postFlightIn += call.getInputTokens();
                postFlightOut += call.getOutputTokens();
                postFlightCached += call.getCachedTokens();
                postFlightCost += call.getEstimatedCostUsd();
                postFlightCalls++;
            }
            else
            {
                actIn += call.getInputTokens();
                actOut += call.getOutputTokens();
                actCached += call.getCachedTokens();
                actCost += call.getEstimatedCostUsd();
                actCalls++;
            }
        }

        m.setTokenUsageInput(inTokens);
        m.setTokenUsageOutput(outTokens);
        m.setTokenUsageCached(cachedTokens);
        m.setTotalTokens(inTokens + outTokens);
        m.setEstimatedCostUsd(cost);

        final TestExecutionReport.CategoryTokenUsage totCat = new TestExecutionReport.CategoryTokenUsage(calls.size(), inTokens, outTokens, cachedTokens, cost);
        m.setTotal(totCat);
        m.setAction(new TestExecutionReport.CategoryTokenUsage(actCalls, actIn, actOut, actCached, actCost));
        m.setJudge(new TestExecutionReport.CategoryTokenUsage(judgeCalls, judgeIn, judgeOut, judgeCached, judgeCost));
        m.setVerification(new TestExecutionReport.CategoryTokenUsage(verifCalls, verifIn, verifOut, verifCached, verifCost));
        m.setVisualRca(new TestExecutionReport.CategoryTokenUsage(rcaCalls, rcaIn, rcaOut, rcaCached, rcaCost));
        m.setLinter(new TestExecutionReport.CategoryTokenUsage(linterCalls, linterIn, linterOut, linterCached, linterCost));
        m.setPostFlightLinter(new TestExecutionReport.CategoryTokenUsage(postFlightCalls, postFlightIn, postFlightOut, postFlightCached, postFlightCost));
    }

    static int aggregateStepStats(final StepStats stats, final Map<String, Integer> contextLevelCounts)
    {
        if (stats == null)
        {
            return 0;
        }
        int escalations = 0;
        final List<String> levels = stats.getContextLevels();
        if (levels != null && !levels.isEmpty())
        {
            escalations += Math.max(0, levels.size() - 1);
            String finalLevel = null;
            for (int i = levels.size() - 1; i >= 0; i--)
            {
                final String lvl = levels.get(i);
                if (lvl != null && !lvl.isBlank())
                {
                    finalLevel = lvl.trim().toUpperCase();
                    break;
                }
            }
            if (finalLevel != null)
            {
                contextLevelCounts.put(finalLevel, contextLevelCounts.getOrDefault(finalLevel, 0) + 1);
            }
        }
        for (final StepStats child : stats.getSubStats())
        {
            escalations += aggregateStepStats(child, contextLevelCounts);
        }
        return escalations;
    }

    private static void mergeStepStats(final TestExecutionReport.ReportStepEntry entry, final StepStats stats)
    {
        if (entry == null || stats == null)
        {
            return;
        }
        if (stats.getDurationMs() > 0)
        {
            entry.setDurationMs(stats.getDurationMs());
        }
        final List<String> levels = stats.getContextLevels();
        if (levels != null && !levels.isEmpty())
        {
            entry.setEscalations(Math.max(0, levels.size() - 1));
            entry.setContextLevels(String.join(" → ", levels));
        }

        entry.setStandardCalls(stats.getStandardCalls());
        entry.setStandardInputTokens(stats.getStandardInputTokens());
        entry.setStandardOutputTokens(stats.getStandardOutputTokens());
        entry.setStandardCachedTokens(stats.getStandardCachedTokens());

        entry.setVerificationCalls(stats.getVerificationCalls());
        entry.setVerificationInputTokens(stats.getVerificationInputTokens());
        entry.setVerificationOutputTokens(stats.getVerificationOutputTokens());
        entry.setVerificationCachedTokens(stats.getVerificationCachedTokens());

        entry.setRcaCalls(stats.getRcaCalls());
        entry.setRcaInputTokens(stats.getRcaInputTokens());
        entry.setRcaOutputTokens(stats.getRcaOutputTokens());
        entry.setRcaCachedTokens(stats.getRcaCachedTokens());

        if (stats.isMultiStage())
        {
            entry.setMultiStage(true);
        }

        if (stats.getSubStats() != null && !stats.getSubStats().isEmpty())
        {
            for (int s = 0; s < stats.getSubStats().size(); s++)
            {
                final StepStats sub = stats.getSubStats().get(s);
                TestExecutionReport.ReportStepEntry matchingSub = null;
                for (final TestExecutionReport.ReportStepEntry existingSub : entry.getSubSteps())
                {
                    if (sub.getInstruction() != null && (sub.getInstruction().equals(existingSub.getInstruction()) || sub.getInstruction().equals(existingSub.getRawInstruction())))
                    {
                        matchingSub = existingSub;
                        break;
                    }
                }

                if (matchingSub == null && s < entry.getSubSteps().size())
                {
                    final TestExecutionReport.ReportStepEntry candidate = entry.getSubSteps().get(s);
                    if (candidate.getInstruction() == null || candidate.getInstruction().isBlank()
                        || (sub.getInstruction() != null && sub.getInstruction().equals(candidate.getInstruction())))
                    {
                        matchingSub = candidate;
                    }
                }

                if (matchingSub != null)
                {
                    if (sub.getInstruction() != null && !sub.getInstruction().isBlank())
                    {
                        if (matchingSub.getRawInstruction() == null)
                        {
                            matchingSub.setRawInstruction(matchingSub.getInstruction());
                        }
                        if (matchingSub.getInstruction() != null && matchingSub.getInstruction().contains("${"))
                        {
                            matchingSub.setInstruction(sub.getInstruction());
                        }
                    }
                    mergeStepStats(matchingSub, sub);
                    if (matchingSub.getStatus() == null || "PENDING".equalsIgnoreCase(matchingSub.getStatus()) || "RUNNING".equalsIgnoreCase(matchingSub.getStatus()))
                    {
                        matchingSub.setStatus(sub.getFailureReason() != null ? "FAILED" : "SUCCESS");
                    }
                }
                else
                {
                    final TestExecutionReport.ReportStepEntry subEntry = new TestExecutionReport.ReportStepEntry(
                        entry.getSubSteps().size(),
                        sub.getInstruction() != null ? sub.getInstruction() : "Sub-step " + (s + 1)
                    );
                    subEntry.setBlock(entry.getBlock());
                    mergeStepStats(subEntry, sub);
                    subEntry.setStatus(sub.getFailureReason() != null ? "FAILED" : "SUCCESS");
                    entry.addSubStep(subEntry);
                }
            }
        }

        if (!entry.getSubSteps().isEmpty())
        {
            if (entry.getStandardCalls() == 0 && entry.getVerificationCalls() == 0 && entry.getRcaCalls() == 0)
            {
                for (final TestExecutionReport.ReportStepEntry child : entry.getSubSteps())
                {

                    entry.setStandardCalls(entry.getStandardCalls() + child.getStandardCalls());
                    entry.setStandardInputTokens(entry.getStandardInputTokens() + child.getStandardInputTokens());
                    entry.setStandardOutputTokens(entry.getStandardOutputTokens() + child.getStandardOutputTokens());
                    entry.setStandardCachedTokens(entry.getStandardCachedTokens() + child.getStandardCachedTokens());

                    entry.setVerificationCalls(entry.getVerificationCalls() + child.getVerificationCalls());
                    entry.setVerificationInputTokens(entry.getVerificationInputTokens() + child.getVerificationInputTokens());
                    entry.setVerificationOutputTokens(entry.getVerificationOutputTokens() + child.getVerificationOutputTokens());
                    entry.setVerificationCachedTokens(entry.getVerificationCachedTokens() + child.getVerificationCachedTokens());

                    entry.setRcaCalls(entry.getRcaCalls() + child.getRcaCalls());
                    entry.setRcaInputTokens(entry.getRcaInputTokens() + child.getRcaInputTokens());
                    entry.setRcaOutputTokens(entry.getRcaOutputTokens() + child.getRcaOutputTokens());
                    entry.setRcaCachedTokens(entry.getRcaCachedTokens() + child.getRcaCachedTokens());
                }
            }
        }
    }

    /**
     * Reconciles the preliminary report status with the actual JUnit test lifecycle outcome.
     *
     * @param testPassed true if JUnit completed the test method successfully without uncaught exceptions
     * @param uncaughtException the uncaught exception if JUnit failed, or null if test passed
     */
    public synchronized void reconcileTestOutcome(final boolean testPassed, final Throwable uncaughtException)
    {
        if (this.report == null)
        {
            return;
        }

        boolean stateChanged = false;

        if (testPassed)
        {
            final boolean wasFailed = "FAILED".equalsIgnoreCase(this.report.getStatus())
                || "ERROR".equalsIgnoreCase(this.report.getStatus())
                || !this.report.isSuccess();

            if (wasFailed)
            {
                this.report.setSuccess(true);
                this.report.setStatus("PASSED");
                this.report.setExpectedFailure(true);
                for (final TestExecutionReport.ReportStepEntry step : this.report.getSteps())
                {
                    if ("FAILED".equalsIgnoreCase(step.getStatus()))
                    {
                        step.setExpectedFailure(true);
                    }
                    for (final TestExecutionReport.ReportStepEntry sub : step.getSubSteps())
                    {
                        if ("FAILED".equalsIgnoreCase(sub.getStatus()))
                        {
                            sub.setExpectedFailure(true);
                        }
                    }
                }
                stateChanged = true;
            }
        }
        else
        {
            final boolean wasPassed = this.report.isSuccess() && "PASSED".equalsIgnoreCase(this.report.getStatus());
            if (wasPassed)
            {
                this.report.setSuccess(false);
                this.report.setStatus("FAILED");
                this.report.setExpectedFailure(false);
                stateChanged = true;
            }
            if (uncaughtException != null)
            {
                final String reason = uncaughtException.getMessage() != null ? uncaughtException.getMessage() : uncaughtException.toString();
                if (!reason.equals(this.report.getFailureReason()))
                {
                    this.report.setFailureReason(reason);
                    final StringWriter sw = new StringWriter();
                    uncaughtException.printStackTrace(new PrintWriter(sw));
                    this.report.setFailureStackTrace(sw.toString());
                    stateChanged = true;
                }
            }
        }

        if (stateChanged || !this.reportFlushed.get())
        {
            recalculateMetrics();
            flushReport();
        }
    }

    /**
     * Flushes generated reports to disk across configured formats.
     */
    public synchronized void flushReport()
    {
        this.reportFlushed.set(true);
        this.flushCount++;

        try
        {
            final Path configuredDiskReportDir = Paths.get(AiConfiguration.getInstance().getDiskReportDirectory());
            final Path rootOutputDir = (this.isCustomOutputDirectory && !this.outputDirectory.equals(configuredDiskReportDir))
                ? this.outputDirectory
                : Paths.get("target/ai-results");
            if (!Files.exists(rootOutputDir))
            {
                Files.createDirectories(rootOutputDir);
            }
            if (!Files.exists(this.outputDirectory))
            {
                Files.createDirectories(this.outputDirectory);
            }

            final String baseFileName = (this.lastBaseFileName != null) ? this.lastBaseFileName : computeBaseFileName(rootOutputDir);
            this.lastBaseFileName = baseFileName;

            for (final DiskReportFormat format : this.formats)
            {
                switch (format)
                {
                    case HTML -> {
                        final String htmlContent = this.htmlGenerator.generate(this.report);
                        final Path htmlFile = rootOutputDir.resolve(baseFileName + ".html");
                        AtomicFileUtils.writeStringAtomic(htmlFile, htmlContent);
                        LOGGER.info("📊 Preliminary HTML report written: {}", htmlFile.toAbsolutePath());
                    }
                    case MARKDOWN -> {
                        final String mdContent = this.markdownGenerator.generate(this.report);
                        final Path mdFile = rootOutputDir.resolve(baseFileName + ".md");
                        AtomicFileUtils.writeStringAtomic(mdFile, mdContent);
                        LOGGER.info("📝 Preliminary Markdown report written: {}", mdFile.toAbsolutePath());
                    }
                    case JSON -> {
                        final String jsonContent = this.jsonGenerator.generate(this.report);
                        final Path jsonFile = rootOutputDir.resolve(baseFileName + ".json");
                        AtomicFileUtils.writeStringAtomic(jsonFile, jsonContent);
                        LOGGER.info("💾 Preliminary JSON report written: {}", jsonFile.toAbsolutePath());
                    }
                    case ALL -> {
                        // Handled by parseFormats expanding to HTML, MARKDOWN, JSON
                    }
                }
            }

            if (this.formats.contains(DiskReportFormat.HTML) || this.formats.contains(DiskReportFormat.ALL))
            {
                this.indexGenerator.updateIndex(rootOutputDir, this.report, baseFileName);
            }
        }
        catch (final Exception e)
        {
            LOGGER.error("Failed to write preliminary disk reports to {}: {}", this.outputDirectory, e.getMessage(), e);
        }
    }

    private String computeBaseFileName(final Path targetDir)
    {
        final StringBuilder sb = new StringBuilder();

        if (this.report.getTestClass() != null && !this.report.getTestClass().isBlank())
        {
            sb.append(extractSimpleClassName(this.report.getTestClass()));
        }
        else
        {
            sb.append("AiTest");
        }

        if (this.report.getTestMethod() != null && !this.report.getTestMethod().isBlank())
        {
            sb.append("_").append(this.report.getTestMethod());
        }

        if (this.report.getDatasetId() != null && !this.report.getDatasetId().isBlank() && !"default".equalsIgnoreCase(this.report.getDatasetId()))
        {
            sb.append("_").append(this.report.getDatasetId());
        }

        final long startTs = this.report.getStartTimeMs() > 0 ? this.report.getStartTimeMs() : System.currentTimeMillis();
        final String tsStr = FILE_TIMESTAMP_FORMATTER.format(Instant.ofEpochMilli(startTs).atZone(ZoneId.systemDefault()));
        sb.append("_").append(tsStr)
            .append("_").append(PROCESS_TAG)
            .append("_").append(REPORT_FILE_SEQUENCE.incrementAndGet());

        final String raw = sb.toString().replaceAll("[^a-zA-Z0-9._-]", "_");
        final Path checkDir = targetDir != null ? targetDir : this.outputDirectory;

        String candidate = raw;
        int counter = 1;
        while (Files.exists(checkDir.resolve(candidate + ".html"))
            || Files.exists(checkDir.resolve(candidate + ".json"))
            || Files.exists(checkDir.resolve(candidate + ".md")))
        {
            candidate = raw + "_" + counter++;
        }

        return candidate;
    }

    private static String extractSimpleClassName(final String fqcn)
    {
        if (fqcn == null)
        {
            return "TestClass";
        }
        final int lastDot = fqcn.lastIndexOf('.');
        return lastDot >= 0 ? fqcn.substring(lastDot + 1) : fqcn;
    }
}
