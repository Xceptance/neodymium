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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.neodymium.ai.playbook.linter.LinterSeverity;
import org.neodymium.ai.playbook.linter.PlaybookLinterFinding;
import org.neodymium.ai.prompt.VisualRcaResult;

/**
 * Report generator producing standalone, interactive, single-file HTML documents
 * with a Light Mode UI, draggable and resizable step inspector, runtime variable resolution,
 * plain-text escaped prompts, sub-step hierarchy visualization, and step control badges.
 *
 * @author AI-generated: Gemini 3.7 Flash
 * @author Xceptance GmbH 2026
 */
public final class HtmlReportGenerator
{
    private static final DecimalFormat COST_FORMAT = new DecimalFormat("$#,##0.0000", DecimalFormatSymbols.getInstance(Locale.US));
    private static final DecimalFormat NUMBER_FORMAT = new DecimalFormat("#,###", DecimalFormatSymbols.getInstance(Locale.US));
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z").withZone(ZoneId.systemDefault());
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * Constructs an HtmlReportGenerator.
     */
    public HtmlReportGenerator()
    {
    }

    /**
     * Converts a test execution report to a complete self-contained HTML report with a Light Mode UI
     * and resizable interactive step inspector.
     *
     * @param report the test execution report
     * @return HTML document string
     */
    public String generate(final TestExecutionReport report)
    {
        if (report == null)
        {
            return "<!DOCTYPE html><html><body><h1>No Report Data Available</h1></body></html>";
        }

        final StringBuilder sb = new StringBuilder();
        final String testTitle = report.getTestName() != null ? report.getTestName() : "AI Test Execution";
        final boolean isPassed = report.isSuccess();
        final String statusClass = isPassed ? "status-pass" : "status-fail";
        final String statusLabel = isPassed ? "PASSED" : "FAILED";
        final TestExecutionReport.ReportMetrics m = report.getMetrics() != null ? report.getMetrics() : new TestExecutionReport.ReportMetrics();

        sb.append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n");
        sb.append("<meta charset=\"UTF-8\">\n");
        sb.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n");
        sb.append("<title>AI Test Report: ").append(escapeHtml(testTitle)).append("</title>\n");
        sb.append("<style>\n");
        appendStyles(sb);
        sb.append("</style>\n</head>\n<body>\n");

        sb.append("<div class=\"report-container\">\n");

        // 1. Top Navigation Bar / Brand Header
        sb.append("  <header class=\"report-header\">\n");
        sb.append("    <div class=\"brand-title\">\n");
        sb.append("      <span class=\"brand-icon\">⚡</span>\n");
        sb.append("      <div>\n");
        sb.append("        <h1>").append(escapeHtml(testTitle)).append("</h1>\n");
        sb.append("        <div class=\"test-meta-sub\">\n");
        if (report.getTestClass() != null)
        {
            sb.append("<span class=\"meta-badge\">Class: ").append(escapeHtml(report.getTestClass())).append("</span>");
        }
        if (report.getTestMethod() != null)
        {
            sb.append("<span class=\"meta-badge\">Method: ").append(escapeHtml(report.getTestMethod())).append("</span>");
        }
        if (report.getDatasetId() != null && !report.getDatasetId().isEmpty())
        {
            sb.append("<span class=\"meta-badge highlight\">Dataset: ").append(escapeHtml(report.getDatasetId())).append("</span>");
        }
        if (report.getExecutionMode() != null)
        {
            sb.append("<span class=\"meta-badge\">Mode: ").append(escapeHtml(report.getExecutionMode())).append("</span>");
        }
        if (report.isMarker())
        {
            sb.append("<span class=\"meta-badge highlight marker-meta-badge\" title=\"Test executed with visual element markers\">🎯 Markers</span>");
        }
        if (report.getStartTimeMs() > 0)
        {
            sb.append("<span class=\"meta-badge\">").append(TIME_FORMATTER.format(Instant.ofEpochMilli(report.getStartTimeMs()))).append("</span>");
        }
        if (report.getTags() != null && !report.getTags().isEmpty())
        {
            for (final String tag : report.getTags())
            {
                sb.append("<span class=\"meta-badge tag\">🏷️ ").append(escapeHtml(tag)).append("</span>");
            }
        }
        sb.append("        </div>\n");
        sb.append("      </div>\n");
        sb.append("    </div>\n");
        sb.append("    <div class=\"status-pill ").append(statusClass).append("\">").append(statusLabel).append("</div>\n");
        sb.append("  </header>\n");

        // 2. Summary Metric Cards
        sb.append("  <section class=\"metrics-grid\">\n");

        sb.append("    <div class=\"metric-card\">\n");
        sb.append("      <div class=\"metric-label\">Duration</div>\n");
        sb.append("      <div class=\"metric-value\">").append(NUMBER_FORMAT.format(report.getDurationMs())).append("<span class=\"unit\">ms</span></div>\n");
        sb.append("      <div class=\"metric-sub\">Status: <strong class=\"").append(statusClass).append("\">").append(statusLabel).append("</strong></div>\n");
        sb.append("    </div>\n");

        sb.append("    <div class=\"metric-card\">\n");
        sb.append("      <div class=\"metric-label\">Playbook Steps</div>\n");
        sb.append("      <div class=\"metric-value\">").append(m.getTotalSteps()).append("</div>\n");
        sb.append("      <div class=\"metric-sub\">✨ Healed: ").append(m.getHealedSteps()).append(" | ❌ Failed: ").append(m.getFailedSteps());
        if (m.getSkippedSteps() > 0)
        {
            sb.append(" | ⏭️ Skipped: ").append(m.getSkippedSteps());
        }
        if (m.getNotRunSteps() > 0)
        {
            sb.append(" | ⏹️ Not Run: ").append(m.getNotRunSteps());
        }
        sb.append("</div>\n");
        sb.append("    </div>\n");

        sb.append("    <div class=\"metric-card\">\n");
        sb.append("      <div class=\"metric-label\">LLM Invocations</div>\n");
        sb.append("      <div class=\"metric-value\">").append(m.getTotalLlmCalls()).append("</div>\n");
        sb.append("      <div class=\"metric-sub\">Tokens: ").append(NUMBER_FORMAT.format(m.getTotalTokens())).append(" (Cached: ").append(NUMBER_FORMAT.format(m.getTokenUsageCached())).append(")</div>\n");
        sb.append("    </div>\n");

        sb.append("    <div class=\"metric-card\">\n");
        sb.append("      <div class=\"metric-label\">Estimated Cost</div>\n");
        sb.append("      <div class=\"metric-value text-accent\">").append(COST_FORMAT.format(m.getEstimatedCostUsd())).append("</div>\n");
        sb.append("      <div class=\"metric-sub\">In: ").append(NUMBER_FORMAT.format(m.getTokenUsageInput())).append(" | Out: ").append(NUMBER_FORMAT.format(m.getTokenUsageOutput())).append("</div>\n");
        sb.append("    </div>\n");

        sb.append("  </section>\n");

        // 3. LLM Responsibility Breakdown Table
        sb.append("  <section class=\"card-section\">\n");
        sb.append("    <h2 class=\"section-title\">🤖 AI LLM Responsibility & Token Accounting</h2>\n");
        sb.append("    <div class=\"table-container\">\n");
        sb.append("      <table class=\"data-table\">\n");
        sb.append("        <thead><tr><th>Category</th><th>Calls</th><th>Total Tokens</th><th>Input Tokens</th><th>Output Tokens</th><th>Cached Tokens</th><th>Est. Cost</th></tr></thead>\n");
        sb.append("        <tbody>\n");

        appendHtmlCategoryRow(sb, "<strong>Total</strong>", m.getTotal(), "row-total");
        appendHtmlCategoryRow(sb, "Playbook Pre-Flight Linter", m.getLinter(), "");
        appendHtmlCategoryRow(sb, "Playbook Post-Flight Linter", m.getPostFlightLinter(), "");
        appendHtmlCategoryRow(sb, "Action (Standard Generation)", m.getAction(), "");
        appendHtmlCategoryRow(sb, "Self-Judging Validation", m.getJudge(), "");
        appendHtmlCategoryRow(sb, "Semantic Outcome Verification", m.getVerification(), "");
        appendHtmlCategoryRow(sb, "Visual Root Cause Analysis (RCA)", m.getVisualRca(), "");

        sb.append("        </tbody>\n");
        sb.append("      </table>\n");
        sb.append("    </div>\n");

        if (m.getTotalEscalations() > 0 || m.getTotalReplays() > 0 || m.getInternalCacheHits() > 0 || !m.getContextLevelCounts().isEmpty())
        {
            sb.append("    <div class=\"stats-sub-row\">\n");
            if (m.getTotalEscalations() > 0)
            {
                sb.append("      <div class=\"stats-tag\">⚡ Total Context Escalations: <strong>").append(m.getTotalEscalations()).append("</strong></div>\n");
            }
            if (m.getTotalReplays() > 0)
            {
                sb.append("      <div class=\"stats-tag\">🎟️ Replayed Steps: <strong>").append(m.getTotalReplays()).append("</strong></div>\n");
            }
            if (m.getInternalCacheHits() > 0)
            {
                sb.append("      <div class=\"stats-tag\">⚡ Prompt Cache Hits: <strong>").append(m.getInternalCacheHits()).append("</strong></div>\n");
            }
            for (final Map.Entry<String, Integer> entry : m.getContextLevelCounts().entrySet())
            {
                sb.append("      <div class=\"stats-tag level-tag\">").append(escapeHtml(entry.getKey())).append(": <strong>").append(entry.getValue()).append("</strong></div>\n");
            }
            sb.append("    </div>\n");
        }

        sb.append("  </section>\n");

        // 4. Failure Diagnostic Box (STRICTLY rendered only if the test actually failed)
        if (!isPassed && (report.getFailureReason() != null || report.getVisualRcaResult() != null || report.getVisualRcaExplanation() != null || (report.getFailureStackTrace() != null && !report.getFailureStackTrace().isBlank())))
        {
            sb.append("  <section class=\"diagnostic-box failure-box\">\n");
            sb.append("    <div class=\"box-header\">🚨 Execution Failure Details</div>\n");
            String failureReason = report.getFailureReason();
            String embeddedRca = null;
            if (failureReason != null)
            {
                final int rcaMarkerIdx = Math.max(
                    failureReason.indexOf("Visual Root Cause Analysis (RCA):"),
                    failureReason.indexOf("**Root Cause Analysis:**")
                );
                if (rcaMarkerIdx >= 0)
                {
                    embeddedRca = failureReason.substring(rcaMarkerIdx).trim();
                    failureReason = failureReason.substring(0, rcaMarkerIdx).trim();
                }
            }

            if (failureReason != null && !failureReason.isBlank())
            {
                sb.append("    <div class=\"failure-reason\"><strong>Error:</strong> ").append(escapeHtml(failureReason)).append("</div>\n");
            }

            VisualRcaResult rcaResult = report.getVisualRcaResult();
            if (rcaResult == null)
            {
                final String rawRca = report.getVisualRcaExplanation() != null ? report.getVisualRcaExplanation() : embeddedRca;
                if (rawRca != null && !rawRca.isBlank())
                {
                    rcaResult = VisualRcaResult.fromFormattedDiagnosis(rawRca);
                }
            }

            if (rcaResult != null)
            {
                sb.append("    <div class=\"visual-rca-box\">\n");
                sb.append("      <div class=\"rca-title\">🔍 Visual Root Cause Analysis (RCA)</div>\n");
                if (rcaResult.getRootCause() != null && !rcaResult.getRootCause().isBlank())
                {
                    sb.append("      <div class=\"rca-root-cause\" style=\"margin-bottom: 12px; font-size: 0.92rem; line-height: 1.5; color: var(--text);\">")
                      .append("<strong>Root Cause Diagnosis:</strong> ").append(escapeHtml(rcaResult.getRootCause().trim()))
                      .append("</div>\n");
                }
                if (rcaResult.getRubrics() != null)
                {
                    sb.append("      <div class=\"rubrics-grid\">\n");
                    final VisualRcaResult.Rubrics rubrics = rcaResult.getRubrics();
                    renderHtmlRubricCard(sb, "🎯 Target Presence Check", rubrics.targetPresence());
                    renderHtmlRubricCard(sb, "📝 Form & Validation Check", rubrics.formValidation());
                    renderHtmlRubricCard(sb, "🧭 Navigation & Flow State", rubrics.flowState());
                    renderHtmlRubricCard(sb, "🚫 Action Obstruction Check", rubrics.obstruction());
                    sb.append("      </div>\n");
                }
                sb.append("    </div>\n");
            }
            else if (report.getVisualRcaExplanation() != null || embeddedRca != null)
            {
                final String explanation = report.getVisualRcaExplanation() != null ? report.getVisualRcaExplanation() : embeddedRca;
                sb.append("    <div class=\"visual-rca-box\">\n");
                sb.append("      <div class=\"rca-title\">🔍 Visual Root Cause Analysis (RCA)</div>\n");
                sb.append("      <div class=\"rca-content\">").append(escapeHtml(explanation)).append("</div>\n");
                sb.append("    </div>\n");
            }
            if (report.getFailureStackTrace() != null && !report.getFailureStackTrace().isBlank())
            {
                sb.append("    <details class=\"stacktrace-details\">\n");
                sb.append("      <summary>View Stack Trace</summary>\n");
                sb.append("      <pre class=\"code-block\">").append(escapeHtml(report.getFailureStackTrace())).append("</pre>\n");
                sb.append("    </details>\n");
            }
            sb.append("  </section>\n");
        }

        // 5. Warnings Box (if any)
        if (!report.getWarnings().isEmpty())
        {
            sb.append("  <section class=\"diagnostic-box warning-box\">\n");
            sb.append("    <div class=\"box-header\">⚠️ Execution Warnings (").append(report.getWarnings().size()).append(")</div>\n");
            sb.append("    <ul class=\"warning-list\">\n");
            for (final String warning : report.getWarnings())
            {
                sb.append("      <li>").append(escapeHtml(warning)).append("</li>\n");
            }
            sb.append("    </ul>\n");
            sb.append("  </section>\n");
        }

        // Pre-Flight Findings Box (if any)
        final List<PlaybookLinterFinding> linterFindings = report.getLinterFindings();
        if (!linterFindings.isEmpty())
        {
            sb.append("  <details open class=\"diagnostic-box linter-box\" style=\"border-left: 4px solid #6366f1; background: var(--card-bg, #ffffff); margin-bottom: 24px; padding: 18px 24px; border-radius: 8px; box-shadow: 0 1px 3px rgba(0,0,0,0.1);\">\n");
            sb.append("    <summary class=\"box-header\" style=\"font-size: 1.15rem; font-weight: 700; color: var(--text-primary, #1e293b); cursor: pointer; user-select: none; list-style: none; display: flex; align-items: center; justify-content: space-between;\">\n");
            sb.append("      <div style=\"display: flex; align-items: center; gap: 8px;\"><span>📋 Playbook Quality & Pre-Flight Findings (").append(linterFindings.size()).append(")</span></div>\n");
            sb.append("      <span class=\"linter-toggle-icon\" style=\"font-size: 0.85rem; color: var(--text-muted); transition: transform 0.2s ease;\">▼</span>\n");
            sb.append("    </summary>\n");
            sb.append("    <div class=\"linter-content\" style=\"margin-top: 14px;\">\n");
            sb.append("      <div class=\"table-container\">\n");
            sb.append("        <table class=\"data-table\">\n");
            sb.append("          <thead><tr><th>Line / Step</th><th>Category</th><th>Severity</th><th>Message & Suggested Rewrite</th></tr></thead>\n");
            sb.append("          <tbody>\n");
            for (final PlaybookLinterFinding f : linterFindings)
            {
                final String lineLabel = f.lineNumber() > 0 ? "L" + f.lineNumber() : "Step " + f.stepIndex();
                final String sevBadge = f.severity() == LinterSeverity.ERROR
                    ? "<span class=\"badge badge-error\" style=\"background:#ef4444;color:#fff;padding:2px 8px;border-radius:4px;font-size:0.75rem;font-weight:600;\">ERROR</span>"
                    : f.severity() == LinterSeverity.WARNING
                    ? "<span class=\"badge badge-warning\" style=\"background:#f59e0b;color:#fff;padding:2px 8px;border-radius:4px;font-size:0.75rem;font-weight:600;\">WARNING</span>"
                    : "<span class=\"badge badge-info\" style=\"background:#3b82f6;color:#fff;padding:2px 8px;border-radius:4px;font-size:0.75rem;font-weight:600;\">INFO</span>";
                final String cat = f.category() != null ? f.category().name() : "GENERAL";

                sb.append("        <tr>\n");
                sb.append("          <td style=\"vertical-align:top;\"><code>").append(escapeHtml(lineLabel)).append("</code></td>\n");
                sb.append("          <td style=\"vertical-align:top;\"><span style=\"font-weight:600;font-size:0.85rem;\">").append(escapeHtml(cat)).append("</span></td>\n");
                sb.append("          <td style=\"vertical-align:top;\">").append(sevBadge).append("</td>\n");
                sb.append("          <td>\n");
                sb.append("            <div style=\"font-weight:600;margin-bottom:6px;color:var(--text-primary,#1e293b);\">").append(escapeHtml(f.message())).append("</div>\n");
                if (f.rawInstruction() != null && !f.rawInstruction().equals(f.resolvedInstruction()))
                {
                    sb.append("            <div style=\"margin:6px 0;font-size:0.85rem;background:var(--bg-muted,#f1f5f9);padding:6px 10px;border-radius:4px;border-left:3px solid #94a3b8;\">\n");
                    sb.append("              <div style=\"font-size:0.72rem;font-weight:700;color:#475569;text-transform:uppercase;letter-spacing:0.5px;margin-bottom:2px;\">Template Step:</div>\n");
                    sb.append("              <code style=\"white-space:pre-wrap;font-weight:500;color:#1e293b;\">").append(escapeHtml(f.rawInstruction())).append("</code>\n");
                    sb.append("              <div style=\"font-size:0.72rem;font-weight:700;color:#475569;text-transform:uppercase;letter-spacing:0.5px;margin-top:4px;margin-bottom:2px;\">Resolved Step:</div>\n");
                    sb.append("              <code style=\"white-space:pre-wrap;font-weight:500;color:#1e293b;\">").append(escapeHtml(f.resolvedInstruction())).append("</code>\n");
                    sb.append("            </div>\n");
                }
                else if (f.rawInstruction() != null && !f.rawInstruction().isBlank())
                {
                    sb.append("            <div style=\"margin:6px 0;font-size:0.85rem;background:var(--bg-muted,#f1f5f9);padding:6px 10px;border-radius:4px;border-left:3px solid #94a3b8;\">\n");
                    sb.append("              <div style=\"font-size:0.72rem;font-weight:700;color:#475569;text-transform:uppercase;letter-spacing:0.5px;margin-bottom:2px;\">Original Step:</div>\n");
                    sb.append("              <code style=\"white-space:pre-wrap;font-weight:500;color:#1e293b;\">").append(escapeHtml(f.rawInstruction())).append("</code>\n");
                    sb.append("            </div>\n");
                }
                if (f.suggestedRewrite() != null && !f.suggestedRewrite().isBlank())
                {
                    sb.append("            <div style=\"margin-top:6px;font-size:0.85rem;background:rgba(99,102,241,0.06);padding:6px 10px;border-radius:4px;border-left:3px solid #6366f1;\">\n");
                    sb.append("              <div style=\"font-size:0.72rem;font-weight:700;color:#4338ca;text-transform:uppercase;letter-spacing:0.5px;margin-bottom:2px;\">💡 Suggested Rewrite:</div>\n");
                    sb.append("              <code style=\"white-space:pre-wrap;font-weight:500;color:#312e81;\">").append(escapeHtml(f.suggestedRewrite())).append("</code>\n");
                    sb.append("            </div>\n");
                }
                sb.append("          </td>\n");
                sb.append("        </tr>\n");
            }
            sb.append("          </tbody>\n");
            sb.append("        </table>\n");
            sb.append("      </div>\n");
            sb.append("    </div>\n");
            sb.append("  </details>\n");
        }

        // Post-Flight Empirical Findings Box (if any)
        final List<PlaybookLinterFinding> postFlightFindings = report.getPostFlightFindings();
        if (!postFlightFindings.isEmpty())
        {
            sb.append("  <details open class=\"diagnostic-box postflight-linter-box\" style=\"border-left: 4px solid #8b5cf6; background: var(--card-bg, #ffffff); margin-bottom: 24px; padding: 18px 24px; border-radius: 8px; box-shadow: 0 1px 3px rgba(0,0,0,0.1);\">\n");
            sb.append("    <summary class=\"box-header\" style=\"font-size: 1.15rem; font-weight: 700; color: var(--text-primary, #1e293b); cursor: pointer; user-select: none; list-style: none; display: flex; align-items: center; justify-content: space-between;\">\n");
            sb.append("      <div style=\"display: flex; align-items: center; gap: 8px;\"><span>🔍 Empirical Playbook Findings (Post-Flight Telemetry) (").append(postFlightFindings.size()).append(")</span></div>\n");
            sb.append("      <span class=\"linter-toggle-icon\" style=\"font-size: 0.85rem; color: var(--text-muted); transition: transform 0.2s ease;\">▼</span>\n");
            sb.append("    </summary>\n");
            sb.append("    <div class=\"linter-content\" style=\"margin-top: 14px;\">\n");
            sb.append("      <div class=\"table-container\">\n");
            sb.append("        <table class=\"data-table\">\n");
            sb.append("          <thead><tr><th>Line / Step</th><th>Category</th><th>Severity</th><th>Telemetry & Suggested Rewrite</th></tr></thead>\n");
            sb.append("          <tbody>\n");
            for (final PlaybookLinterFinding f : postFlightFindings)
            {
                final String lineLabel = f.lineNumber() > 0 ? "L" + f.lineNumber() : "Step " + f.stepIndex();
                final String sevBadge = f.severity() == LinterSeverity.ERROR
                    ? "<span class=\"badge badge-error\" style=\"background:#ef4444;color:#fff;padding:2px 8px;border-radius:4px;font-size:0.75rem;font-weight:600;\">ERROR</span>"
                    : f.severity() == LinterSeverity.WARNING
                    ? "<span class=\"badge badge-warning\" style=\"background:#f59e0b;color:#fff;padding:2px 8px;border-radius:4px;font-size:0.75rem;font-weight:600;\">WARNING</span>"
                    : "<span class=\"badge badge-info\" style=\"background:#3b82f6;color:#fff;padding:2px 8px;border-radius:4px;font-size:0.75rem;font-weight:600;\">INFO</span>";
                final String cat = f.category() != null ? f.category().name() : "GENERAL";

                sb.append("        <tr>\n");
                sb.append("          <td style=\"vertical-align:top;\"><code>").append(escapeHtml(lineLabel)).append("</code></td>\n");
                sb.append("          <td style=\"vertical-align:top;\"><span style=\"font-weight:600;font-size:0.85rem;\">").append(escapeHtml(cat)).append("</span></td>\n");
                sb.append("          <td style=\"vertical-align:top;\">").append(sevBadge).append("</td>\n");
                sb.append("          <td>\n");
                sb.append("            <div style=\"font-weight:600;margin-bottom:6px;color:var(--text-primary,#1e293b);\">").append(escapeHtml(f.message())).append("</div>\n");
                if (f.rawInstruction() != null && !f.rawInstruction().equals(f.resolvedInstruction()))
                {
                    sb.append("            <div style=\"margin:6px 0;font-size:0.85rem;background:var(--bg-muted,#f1f5f9);padding:6px 10px;border-radius:4px;border-left:3px solid #94a3b8;\">\n");
                    sb.append("              <div style=\"font-size:0.72rem;font-weight:700;color:#475569;text-transform:uppercase;letter-spacing:0.5px;margin-bottom:2px;\">Template Step:</div>\n");
                    sb.append("              <code style=\"white-space:pre-wrap;font-weight:500;color:#1e293b;\">").append(escapeHtml(f.rawInstruction())).append("</code>\n");
                    sb.append("              <div style=\"font-size:0.72rem;font-weight:700;color:#475569;text-transform:uppercase;letter-spacing:0.5px;margin-top:4px;margin-bottom:2px;\">Resolved Step:</div>\n");
                    sb.append("              <code style=\"white-space:pre-wrap;font-weight:500;color:#1e293b;\">").append(escapeHtml(f.resolvedInstruction())).append("</code>\n");
                    sb.append("            </div>\n");
                }
                else if (f.rawInstruction() != null && !f.rawInstruction().isBlank())
                {
                    sb.append("            <div style=\"margin:6px 0;font-size:0.85rem;background:var(--bg-muted,#f1f5f9);padding:6px 10px;border-radius:4px;border-left:3px solid #94a3b8;\">\n");
                    sb.append("              <div style=\"font-size:0.72rem;font-weight:700;color:#475569;text-transform:uppercase;letter-spacing:0.5px;margin-bottom:2px;\">Original Step:</div>\n");
                    sb.append("              <code style=\"white-space:pre-wrap;font-weight:500;color:#1e293b;\">").append(escapeHtml(f.rawInstruction())).append("</code>\n");
                    sb.append("            </div>\n");
                }
                if (f.suggestedRewrite() != null && !f.suggestedRewrite().isBlank())
                {
                    sb.append("            <div style=\"margin-top:6px;font-size:0.85rem;background:rgba(139,92,246,0.06);padding:6px 10px;border-radius:4px;border-left:3px solid #8b5cf6;\">\n");
                    sb.append("              <div style=\"font-size:0.72rem;font-weight:700;color:#6d28d9;text-transform:uppercase;letter-spacing:0.5px;margin-bottom:2px;\">💡 Suggested Rewrite:</div>\n");
                    sb.append("              <code style=\"white-space:pre-wrap;font-weight:500;color:#4c1d95;\">").append(escapeHtml(f.suggestedRewrite())).append("</code>\n");
                    sb.append("            </div>\n");
                }
                sb.append("          </td>\n");
                sb.append("        </tr>\n");
            }
            sb.append("          </tbody>\n");
            sb.append("        </table>\n");
            sb.append("      </div>\n");
            sb.append("    </div>\n");
            sb.append("  </details>\n");
        }

        // 6. Interactive Execution Steps Section with Resizable Split Inspector
        final List<TestExecutionReport.ReportStepEntry> steps = report.getSteps();
        sb.append("  <section class=\"steps-section\">\n");
        sb.append("    <div class=\"section-header-row\">\n");
        sb.append("      <h2 class=\"section-title\">Execution Steps (").append(steps.size()).append(")</h2>\n");
        sb.append("      <div class=\"section-header-actions\">\n");
        sb.append("        <button class=\"btn-toggle-inspector\" id=\"btnToggleInspector\" onclick=\"toggleInspector()\">🔍 Toggle Step Inspector</button>\n");
        sb.append("      </div>\n");
        sb.append("    </div>\n");

        if (steps.isEmpty())
        {
            sb.append("    <div class=\"empty-state\">No step records captured for this execution.</div>\n");
        }
        else
        {
            sb.append("    <div class=\"steps-split-layout\" id=\"stepsSplitLayout\">\n");

            // Left Column: Full-Width Step List
            sb.append("      <div class=\"steps-master-pane\" id=\"stepsMasterList\">\n");
            String currentBlock = null;
            final boolean hasMultipleBlocks = steps.stream().map(s -> s.getBlock() != null ? s.getBlock().toLowerCase() : "steps").distinct().count() > 1;
            for (int i = 0; i < steps.size(); i++)
            {
                final TestExecutionReport.ReportStepEntry step = steps.get(i);
                if (hasMultipleBlocks)
                {
                    final String effBlock = (step.getBlock() != null && !step.getBlock().isBlank()) ? step.getBlock().toLowerCase() : "steps";
                    if (!effBlock.equals(currentBlock))
                    {
                        currentBlock = effBlock;
                        final String icon = "before".equals(effBlock) ? "⚡" : "after".equals(effBlock) ? "🧹" : "🎯";
                        final String title = "before".equals(effBlock) ? "Before Block" : "after".equals(effBlock) ? "After Block" : "Core Steps";
                        sb.append("        <div class=\"step-block-separator step-block-").append(escapeHtml(effBlock)).append("\" style=\"margin: 16px 0 8px 0; padding: 6px 12px; background: rgba(0,0,0,0.04); border-radius: 6px; font-weight: 600; font-size: 0.9rem; display: flex; align-items: center; gap: 6px;\">\n");
                        sb.append("          <span>").append(icon).append("</span>\n");
                        sb.append("          <span>").append(escapeHtml(title)).append("</span>\n");
                        sb.append("        </div>\n");
                    }
                }
                renderStepCardWithSubSteps(sb, step, i);
            }
            sb.append("      </div>\n");

            // Draggable Vertical Splitter
            sb.append("      <div class=\"split-resizer\" id=\"splitResizer\" title=\"Drag to adjust inspector width\"></div>\n");

            // Right Column: Step Inspector (Collapsible & Resizable)
            sb.append("      <div class=\"steps-inspector-pane\" id=\"stepInspectorPane\">\n");
            sb.append("        <div class=\"inspector-card\">\n");
            sb.append("          <div class=\"inspector-header\" id=\"inspectorHeader\">\n");
            sb.append("            <div class=\"inspector-header-top\">\n");
            sb.append("              <div class=\"inspector-header-left\">\n");
            sb.append("                <span class=\"inspector-badge\" id=\"inspStepBadge\">Step #1</span>\n");
            sb.append("                <span class=\"step-status-pill\" id=\"inspStatusPill\">SUCCESS</span>\n");
            sb.append("                <span class=\"inspector-meta\" id=\"inspDuration\">0 ms</span>\n");
            sb.append("                <span class=\"context-badge\" id=\"inspContextBadge\" style=\"display:none;\"></span>\n");
            sb.append("                <span class=\"badge-flag\" id=\"inspModeBadge\" style=\"display:none;\"></span>\n");
            sb.append("                <span class=\"badge-flag marker-badge\" id=\"inspMarkerBadge\" style=\"display:none;\" title=\"Step executed with proactive visual element markers\">🎯 MARKER</span>\n");
            sb.append("                <span class=\"badge-flag visual-badge\" id=\"inspVisualBadge\" style=\"display:none;\">📸 VISUAL</span>\n");
            sb.append("                <span class=\"badge-flag bug-badge\" id=\"inspBugBadge\" style=\"display:none;\">🐛 BUG EXPECTED</span>\n");
            sb.append("                <span class=\"badge-flag verification-badge-pass\" id=\"inspVerificationBadge\" style=\"display:none;\"></span>\n");
            sb.append("              </div>\n");
            sb.append("              <div class=\"inspector-header-controls\">\n");
            sb.append("                <div class=\"width-presets\">\n");
            sb.append("                  <button class=\"btn-preset\" onclick=\"setInspectorWidth(520)\" title=\"Standard Width (520px)\">◧ 520px</button>\n");
            sb.append("                  <button class=\"btn-preset\" onclick=\"setInspectorWidth(750)\" title=\"Wide Width (750px)\">◨ 750px</button>\n");
            sb.append("                  <button class=\"btn-preset\" onclick=\"setInspectorWidth(950)\" title=\"Max Width (950px)\">◫ 950px</button>\n");
            sb.append("                </div>\n");
            sb.append("                <button class=\"btn-close-inspector\" onclick=\"closeInspector()\" title=\"Close Inspector\">✕</button>\n");
            sb.append("              </div>\n");
            sb.append("            </div>\n");
            sb.append("            <div class=\"inspector-instruction\" id=\"inspInstruction\">Select a step</div>\n");
            sb.append("            <div class=\"inspector-raw-template\" id=\"inspRawTemplate\" style=\"display:none;\"></div>\n");
            sb.append("            <div class=\"inspector-scope-context\" id=\"inspScopeContext\" style=\"display:none;\"></div>\n");
            sb.append("            <div class=\"inspector-sub-meta\" id=\"inspSourceFile\"></div>\n");
            sb.append("            <div class=\"inspector-error-banner\" id=\"inspErrorBanner\" style=\"display:none;\"></div>\n");
            sb.append("          </div>\n");

            // Tab Navigation Bar
            sb.append("          <div class=\"inspector-tabs\">\n");
            sb.append("            <button class=\"tab-btn active\" id=\"tabBtn-llm\" onclick=\"switchInspectorTab('llm')\">🤖 LLM Details (<span id=\"tabLlmCount\">0</span>)</button>\n");
            sb.append("            <button class=\"tab-btn\" id=\"tabBtn-actions\" onclick=\"switchInspectorTab('actions')\">🎯 Actions (<span id=\"tabActionsCount\">0</span>)</button>\n");
            sb.append("            <button class=\"tab-btn\" id=\"tabBtn-visuals\" onclick=\"switchInspectorTab('visuals')\">📸 Visuals (<span id=\"tabVisualsCount\">0</span>)</button>\n");
            sb.append("            <button class=\"tab-btn\" id=\"tabBtn-verification\" onclick=\"switchInspectorTab('verification')\">🔍 Verification <span class=\"pill-verif-badge\" id=\"tabVerifBadge\" style=\"display:none;\"></span></button>\n");
            sb.append("            <button class=\"tab-btn\" id=\"tabBtn-reasoning\" onclick=\"switchInspectorTab('reasoning')\">🧠 AI Notes (<span id=\"tabNotesCount\">0</span>) <span class=\"pill-error-count\" id=\"tabErrorBadge\" style=\"display:none;\">Error</span></button>\n");
            sb.append("          </div>\n");

            // Tab Content Panels
            sb.append("          <div class=\"inspector-content\">\n");
            sb.append("            <div class=\"tab-panel active\" id=\"panel-llm\"></div>\n");
            sb.append("            <div class=\"tab-panel\" id=\"panel-actions\"></div>\n");
            sb.append("            <div class=\"tab-panel\" id=\"panel-visuals\"></div>\n");
            sb.append("            <div class=\"tab-panel\" id=\"panel-verification\"></div>\n");
            sb.append("            <div class=\"tab-panel\" id=\"panel-reasoning\"></div>\n");
            sb.append("          </div>\n");

            sb.append("        </div>\n");
            sb.append("      </div>\n");

            sb.append("    </div>\n");
        }
        sb.append("  </section>\n");

        // 7. Global LLM Interactions Summary (if any)
        final List<TestExecutionReport.ReportLlmCallEntry> llmCalls = report.getLlmCalls();
        if (!llmCalls.isEmpty())
        {
            final Map<Integer, TestExecutionReport.ReportStepEntry> stepMap = new HashMap<>();
            for (final TestExecutionReport.ReportStepEntry s : report.getSteps())
            {
                stepMap.put(s.getStepIndex(), s);
            }

            sb.append("  <section class=\"card-section\">\n");
            sb.append("    <h2 class=\"section-title\">💬 All LLM Invocations & Prompt Trace (").append(llmCalls.size()).append(")</h2>\n");
            sb.append("    <div class=\"table-container\">\n");
            sb.append("      <table class=\"data-table llm-trace-table\">\n");
            sb.append("        <thead><tr><th>#</th><th>Step</th><th>Phase / Role</th><th>Model</th><th>Duration</th><th>In Tokens</th><th>Out Tokens</th><th>Cached</th><th>Est. Cost</th></tr></thead>\n");
            sb.append("        <tbody>\n");

            int currentStepIndex = Integer.MIN_VALUE;
            int turnInStep = 0;
            int clusterColorIndex = 0;

            for (int i = 0; i < llmCalls.size(); i++)
            {
                final TestExecutionReport.ReportLlmCallEntry call = llmCalls.get(i);
                final int stepIdx = call.getStepIndex();
                final boolean isNewStep = (stepIdx != currentStepIndex);

                if (isNewStep)
                {
                    currentStepIndex = stepIdx;
                    turnInStep = 0;
                    clusterColorIndex++;

                    final TestExecutionReport.ReportStepEntry step = stepMap.get(stepIdx);
                    final String rawInstruction = step != null && step.getInstruction() != null ? step.getInstruction() : "";
                    final String instructionSnippet = rawInstruction.length() > 80 ? rawInstruction.substring(0, 77) + "..." : rawInstruction;

                    int clusterCallCount = 0;
                    long clusterTokens = 0;
                    double clusterCost = 0.0;
                    for (int j = i; j < llmCalls.size() && llmCalls.get(j).getStepIndex() == stepIdx; j++)
                    {
                        final TestExecutionReport.ReportLlmCallEntry c = llmCalls.get(j);
                        clusterCallCount++;
                        clusterTokens += (c.getTotalTokens() > 0 ? c.getTotalTokens() : (c.getInputTokens() + c.getOutputTokens()));
                        clusterCost += c.getEstimatedCostUsd();
                    }

                    final String stepLabel = stepIdx >= 0 ? "Step #" + (stepIdx + 1) : "Pre-Flight / Setup";
                    final String onclick = stepIdx >= 0 ? " onclick=\"openAndSelectStep(" + stepIdx + ", -1, 'llm')\"" : "";

                    sb.append("          <tr class=\"step-group-row\">\n");
                    sb.append("            <td colspan=\"9\">\n");
                    sb.append("              <div class=\"step-group-banner\">\n");
                    sb.append("                <span class=\"step-group-title\"").append(onclick).append(">\n");
                    sb.append("                  <span class=\"step-group-badge\">").append(escapeHtml(stepLabel)).append("</span>\n");
                    if (!instructionSnippet.isBlank())
                    {
                        sb.append("                  <span class=\"step-group-instruction\" title=\"").append(escapeHtml(rawInstruction)).append("\">").append(escapeHtml(instructionSnippet)).append("</span>\n");
                    }
                    sb.append("                </span>\n");
                    sb.append("                <span class=\"step-group-meta\">").append(clusterCallCount).append(clusterCallCount == 1 ? " call" : " calls")
                      .append(" &bull; ").append(NUMBER_FORMAT.format(clusterTokens)).append(" tokens &bull; ")
                      .append(COST_FORMAT.format(clusterCost)).append("</span>\n");
                    sb.append("              </div>\n");
                    sb.append("            </td>\n");
                    sb.append("          </tr>\n");
                }

                final String clusterRowClass = (clusterColorIndex % 2 == 0) ? "step-cluster-even" : "step-cluster-odd";
                final String rowFirstClass = isNewStep ? " step-cluster-first" : "";

                sb.append("          <tr class=\"").append(clusterRowClass).append(rowFirstClass).append("\">\n");
                sb.append("            <td>").append(i + 1).append("</td>\n");

                final int subIdx = call.getSubStepIndex();
                final String stepDisplay = stepIdx >= 0
                    ? (subIdx >= 0
                        ? "Step #" + (stepIdx + 1) + "." + (subIdx + 1)
                        : "Step #" + (stepIdx + 1))
                    : ("POST_FLIGHT_LINTER".equalsIgnoreCase(call.getCapability()) ? "Post-Flight" : "Pre-Flight");
                if (stepIdx >= 0)
                {
                    if (isNewStep)
                    {
                        sb.append("            <td><span class=\"step-ref\" onclick=\"openAndSelectStep(").append(stepIdx).append(", ").append(subIdx).append(", 'llm')\">").append(escapeHtml(stepDisplay)).append("</span></td>\n");
                    }
                    else
                    {
                        sb.append("            <td><span class=\"step-ref subcall\" onclick=\"openAndSelectStep(").append(stepIdx).append(", ").append(subIdx).append(", 'llm')\"><span class=\"step-tree-indicator\">↳</span> ").append(escapeHtml(stepDisplay)).append("</span></td>\n");
                    }
                }
                else
                {
                    sb.append("            <td><span class=\"text-muted\">").append(escapeHtml(stepDisplay)).append("</span></td>\n");
                }

                final String cap = call.getCapability() != null ? call.getCapability().trim() : "";
                final String phaseRoleHtml;
                if ("VERIFICATION".equalsIgnoreCase(cap))
                {
                    phaseRoleHtml = "<span class=\"badge-phase continuation\" title=\"Post-Execution Outcome Verification\">Verification</span>";
                }
                else if ("JUDGE".equalsIgnoreCase(cap))
                {
                    phaseRoleHtml = "<span class=\"badge-phase judge\" title=\"Step Quality Judge Evaluation\">Quality Judge</span>";
                }
                else if ("VISUAL_RCA".equalsIgnoreCase(cap))
                {
                    phaseRoleHtml = "<span class=\"badge-phase prelude\" title=\"Visual Root Cause Analysis (SSIM/Diff Diagnostics)\">Visual RCA</span>";
                }
                else if ("LINTER".equalsIgnoreCase(cap))
                {
                    phaseRoleHtml = "<span class=\"badge-phase prelude\" title=\"Pre-Flight Playbook Static & Semantic Linter\">Playbook Linter</span>";
                }
                else if ("POST_FLIGHT_LINTER".equalsIgnoreCase(cap))
                {
                    phaseRoleHtml = "<span class=\"badge-phase prelude\" title=\"Post-Flight Playbook Execution Linter\">Post-Flight Linter</span>";
                }
                else
                {
                    turnInStep++;
                    final boolean isVision = "VISION".equalsIgnoreCase(cap);
                    final String modalityBadge = isVision
                        ? "<span class=\"badge-modality vision\" title=\"Multimodal LLM Request (DOM Light + Visual Screenshot)\">Vision 📸</span>"
                        : "<span class=\"badge-modality text\" title=\"Text-Only LLM Request (Pierced DOM Light)\">Text</span>";
                    phaseRoleHtml = "<span class=\"badge-role\">Turn " + turnInStep + "</span>" + modalityBadge;
                }

                sb.append("            <td>").append(phaseRoleHtml).append("</td>\n");
                sb.append("            <td><code>").append(escapeHtml(call.getModelName() != null ? call.getModelName() : "default")).append("</code></td>\n");
                sb.append("            <td>").append(NUMBER_FORMAT.format(call.getDurationMs())).append(" ms</td>\n");
                sb.append("            <td>").append(NUMBER_FORMAT.format(call.getInputTokens())).append("</td>\n");
                sb.append("            <td>").append(NUMBER_FORMAT.format(call.getOutputTokens())).append("</td>\n");
                sb.append("            <td>").append(NUMBER_FORMAT.format(call.getCachedTokens())).append("</td>\n");
                sb.append("            <td><strong class=\"text-accent\">").append(COST_FORMAT.format(call.getEstimatedCostUsd())).append("</strong></td>\n");
                sb.append("          </tr>\n");
            }
            sb.append("        </tbody>\n");
            sb.append("      </table>\n");
            sb.append("    </div>\n");
            sb.append("  </section>\n");
        }

        // 8. Global Screenshots Gallery (if any)
        final List<TestExecutionReport.ReportScreenshotEntry> screenshots = report.getScreenshots();
        if (!screenshots.isEmpty())
        {
            sb.append("  <section class=\"card-section\">\n");
            sb.append("    <h2 class=\"section-title\">Captured Screenshots & Visual State (").append(screenshots.size()).append(")</h2>\n");
            sb.append("    <div class=\"screenshots-grid\">\n");
            for (int s = 0; s < screenshots.size(); s++)
            {
                final TestExecutionReport.ReportScreenshotEntry sc = screenshots.get(s);
                String dataSrc = sc.getBase64Data();
                if (dataSrc != null && !dataSrc.startsWith("data:"))
                {
                    dataSrc = "data:" + (sc.getMediaType() != null ? sc.getMediaType() : "image/png") + ";base64," + dataSrc;
                }
                final String scName = sc.getName() != null ? sc.getName() : "Screenshot #" + (s + 1);
                final String dims = sc.getDimensions();
                final Integer width = sc.getWidth();
                final Integer height = sc.getHeight();
                sb.append("      <div class=\"screenshot-card\">\n");
                sb.append("        <div class=\"screenshot-header\"><span>").append(escapeHtml(scName)).append("</span>");
                if (dims != null && !dims.isEmpty())
                {
                    sb.append("<span class=\"screenshot-dim-badge\">").append(escapeHtml(dims)).append("</span>");
                }
                sb.append("</div>\n");
                if (dataSrc != null)
                {
                    sb.append("        <img src=\"").append(dataSrc).append("\" alt=\"Captured screenshot\" class=\"screenshot-img\" loading=\"lazy\" onclick=\"openLightbox(this.src, '").append(escapeAttr(scName + (dims != null ? " (" + dims + ")" : ""))).append("')\" title=\"Click to view full size\" />\n");
                }
                if (width != null && height != null)
                {
                    sb.append("        <div class=\"screenshot-meta-bar\">")
                      .append("<span class=\"dim-pill\">Width: <strong>").append(width).append("px</strong></span>")
                      .append("<span class=\"dim-pill\">Height: <strong>").append(height).append("px</strong></span>")
                      .append("</div>\n");
                }
                sb.append("      </div>\n");
            }
            sb.append("    </div>\n");
            sb.append("  </section>\n");
        }

        // 9. Active Run Properties
        final Map<String, String> activeProperties = report.getActiveProperties();
        sb.append("  <section class=\"card-section properties-section\">\n");
        sb.append("    <div class=\"section-header-row\">\n");
        sb.append("      <h2 class=\"section-title\">⚙️ Active Run Properties (").append(activeProperties.size()).append(")</h2>\n");
        if (!activeProperties.isEmpty())
        {
            sb.append("      <div class=\"section-header-actions\">\n");
            sb.append("        <input type=\"text\" id=\"propSearchInput\" class=\"prop-filter-input\" placeholder=\"🔍 Search properties...\" onkeyup=\"filterProperties()\" />\n");
            sb.append("      </div>\n");
        }
        sb.append("    </div>\n");
        if (activeProperties.isEmpty())
        {
            sb.append("    <p class=\"properties-empty\">No active configuration properties were recorded for this execution.</p>\n");
        }
        else
        {
            sb.append("    <div class=\"table-container properties-table-container\">\n");
            sb.append("      <table class=\"data-table\" id=\"propertiesTable\">\n");
            sb.append("        <thead>\n");
            sb.append("          <tr><th style=\"width: 40%;\">Property Name</th><th>Active Value</th></tr>\n");
            sb.append("        </thead>\n");
            sb.append("        <tbody id=\"propertiesTableBody\">\n");
            for (final Map.Entry<String, String> prop : activeProperties.entrySet())
            {
                sb.append("          <tr>\n");
                sb.append("            <td><code class=\"prop-key\">").append(escapeHtml(prop.getKey())).append("</code></td>\n");
                sb.append("            <td><span class=\"prop-val\">").append(escapeHtml(prop.getValue())).append("</span></td>\n");
                sb.append("          </tr>\n");
            }
            sb.append("        </tbody>\n");
            sb.append("      </table>\n");
            sb.append("    </div>\n");
        }
        sb.append("  </section>\n");

        // 10. Footer
        sb.append("  <footer class=\"report-footer\">\n");
        sb.append("    Generated by <strong>Neodymium Aura AI</strong> Preliminary Disk Report Listener &bull; Xceptance GmbH 2026\n");
        sb.append("  </footer>\n");

        sb.append("</div>\n");

        // 10. Interactive Screenshot Lightbox Modal
        sb.append("  <div class=\"lightbox-overlay\" id=\"reportLightbox\" onclick=\"handleLightboxBackdropClick(event)\">\n");
        sb.append("    <div class=\"lightbox-dialog\" role=\"dialog\" aria-modal=\"true\">\n");
        sb.append("      <div class=\"lightbox-header\">\n");
        sb.append("        <div class=\"lightbox-title\" id=\"lightboxTitle\">Screenshot Preview</div>\n");
        sb.append("        <div class=\"lightbox-controls\">\n");
        sb.append("          <a id=\"lightboxDownloadBtn\" class=\"lightbox-btn\" download=\"screenshot.png\" href=\"#\" title=\"Download Screenshot\">⬇️ Download</a>\n");
        sb.append("          <button class=\"lightbox-btn lightbox-close\" onclick=\"closeLightbox()\" title=\"Close (Esc)\">✕</button>\n");
        sb.append("        </div>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"lightbox-body\">\n");
        sb.append("        <img id=\"lightboxImg\" class=\"lightbox-img\" src=\"\" alt=\"Full size preview\" />\n");
        sb.append("      </div>\n");
        sb.append("    </div>\n");
        sb.append("  </div>\n");

        // Embedded Step Data Island & Reactive Controller JS
        appendClientScript(sb, report);

        sb.append("</body>\n</html>\n");

        return sb.toString();
    }

    private static void appendHtmlCategoryRow(final StringBuilder sb, final String label, final TestExecutionReport.CategoryTokenUsage cat, final String rowClass)
    {
        final int calls = cat != null ? cat.getCalls() : 0;
        final long total = cat != null ? cat.getTotalTokens() : 0;
        final long in = cat != null ? cat.getInputTokens() : 0;
        final long out = cat != null ? cat.getOutputTokens() : 0;
        final long cached = cat != null ? cat.getCachedTokens() : 0;
        final double cost = cat != null ? cat.getEstimatedCostUsd() : 0.0;

        sb.append("          <tr class=\"").append(rowClass).append("\">\n");
        sb.append("            <td>").append(label).append("</td>\n");
        sb.append("            <td>").append(NUMBER_FORMAT.format(calls)).append("</td>\n");
        sb.append("            <td><strong>").append(NUMBER_FORMAT.format(total)).append("</strong></td>\n");
        sb.append("            <td>").append(NUMBER_FORMAT.format(in)).append("</td>\n");
        sb.append("            <td>").append(NUMBER_FORMAT.format(out)).append("</td>\n");
        sb.append("            <td>").append(NUMBER_FORMAT.format(cached)).append("</td>\n");
        sb.append("            <td><strong class=\"text-accent\">").append(COST_FORMAT.format(cost)).append("</strong></td>\n");
        sb.append("          </tr>\n");
    }

    private static void appendStepBadges(final StringBuilder sb, final TestExecutionReport.ReportStepEntry step)
    {
        if (step.getParent() == null)
        {
            final String stepMode = step.getStepMode();
            if (stepMode != null)
            {
                final String modeClass = "LLM".equalsIgnoreCase(stepMode) ? "pill-mode-llm" : "pill-mode-replay";
                final String modeIcon = "LLM".equalsIgnoreCase(stepMode) ? "🤖 " : "⚡ ";
                sb.append("              <span class=\"badge-flag ").append(modeClass).append("\">").append(modeIcon).append(escapeHtml(stepMode)).append("</span>\n");
            }
        }
        else if (step.getLlmCalls() != null && !step.getLlmCalls().isEmpty())
        {
            sb.append("              <span class=\"badge-flag pill-mode-llm\">🤖 LLM</span>\n");
        }
        if (step.isBug())
        {
            final String tooltip = step.getBugDetails() != null ? "Expected bug: " + escapeHtml(step.getBugDetails()) : "Expected bug";
            sb.append("              <span class=\"badge-flag bug-badge\" title=\"").append(tooltip).append("\">🐛 BUG EXPECTED</span>\n");
        }
        if (step.isMarker())
        {
            sb.append("              <span class=\"badge-flag marker-badge\" title=\"Step executed with proactive visual element markers\">🎯 MARKER</span>\n");
        }
        if (step.isVisual())
        {
            sb.append("              <span class=\"badge-flag visual-badge\">📸 VISUAL</span>\n");
        }
        if (step.isOptional())
        {
            sb.append("              <span class=\"badge-flag optional-badge\">OPTIONAL</span>\n");
        }
        if (step.isNoHealing())
        {
            sb.append("              <span class=\"badge-flag\">NO-HEALING</span>\n");
        }
        if (step.isContinueOnError())
        {
            sb.append("              <span class=\"badge-flag\">CONTINUE-ON-ERROR</span>\n");
        }
        if (step.isMultiStage())
        {
            sb.append("              <span class=\"badge-flag continuation-badge\" title=\"Step required dynamic multi-stage continuation (CONTINUE)\">🔄 MULTI-STAGE</span>\n");
        }
        if (step.getBlock() != null && "before".equalsIgnoreCase(step.getBlock()))
        {
            sb.append("              <span class=\"badge-flag before-badge\" style=\"background:#e0f2fe;color:#0369a1;border:1px solid #bae6fd;\">⚡ BEFORE</span>\n");
        }
        else if (step.getBlock() != null && "after".equalsIgnoreCase(step.getBlock()))
        {
            sb.append("              <span class=\"badge-flag after-badge\" style=\"background:#fef3c7;color:#b45309;border:1px solid #fde68a;\">🧹 AFTER</span>\n");
        }

        if (step.getContextLevels() != null && !step.getContextLevels().isBlank())
        {
            sb.append("              <span class=\"context-badge\">").append(escapeHtml(step.getContextLevels())).append("</span>\n");
        }
        if (step.getEscalations() > 0)
        {
            sb.append("              <span class=\"escalation-badge\">⚡ ").append(step.getEscalations()).append(" esc</span>\n");
        }
        if (step.getVerificationResult() != null && (!"FAILED".equalsIgnoreCase(step.getStatus()) || !step.getVerificationResult().passed()))
        {
            final boolean pass = step.getVerificationResult().passed();
            final String badgeCls = pass ? "verification-badge-pass" : "verification-badge-fail";
            final String badgeLabel = pass ? "🔍 VERIFIED" : "⚠️ VERIF FAILED";
            final String summary = step.getVerificationResult().getOverallVerdict() != null && step.getVerificationResult().getOverallVerdict().summary() != null
                ? escapeHtml(step.getVerificationResult().getOverallVerdict().summary())
                : badgeLabel;
            sb.append("              <span class=\"badge-flag ").append(badgeCls).append("\" title=\"").append(summary).append("\">").append(badgeLabel).append("</span>\n");
        }
    }

    private static void appendScreenshotPreviews(final StringBuilder sb, final List<TestExecutionReport.ReportScreenshotEntry> screenshots, final String labelPrefix)
    {
        if (screenshots.isEmpty())
        {
            return;
        }

        sb.append("            <div class=\"step-card-screenshots-preview\">\n");
        for (int scIdx = 0; scIdx < Math.min(3, screenshots.size()); scIdx++)
        {
            final TestExecutionReport.ReportScreenshotEntry sc = screenshots.get(scIdx);
            final String dataSrc = sc.getBase64Data() != null && sc.getBase64Data().startsWith("data:")
                ? sc.getBase64Data()
                : "data:" + (sc.getMediaType() != null ? sc.getMediaType() : "image/png") + ";base64," + (sc.getBase64Data() != null ? sc.getBase64Data() : "");
            final String scName = sc.getName() != null ? sc.getName() : labelPrefix + " Screenshot";
            final String dims = sc.getDimensions();
            final String dimAnnotation = (dims != null ? " (" + dims + ")" : "");
            final String scTitle = scName + (sc.getWidth() != null && sc.getHeight() != null ? " (Width: " + sc.getWidth() + "px, Height: " + sc.getHeight() + "px)" : dimAnnotation);
            sb.append("              <img src=\"").append(dataSrc).append("\" alt=\"Step screenshot preview\" class=\"preview-thumb\" onclick=\"event.stopPropagation(); openLightbox(this.src, '").append(escapeAttr(scName + dimAnnotation)).append("')\" title=\"").append(escapeHtml(scTitle)).append(" - Click to expand\" loading=\"lazy\" />\n");
        }
        if (screenshots.size() > 3)
        {
            sb.append("              <span class=\"preview-more-badge\">+").append(screenshots.size() - 3).append(" more</span>\n");
        }
        sb.append("            </div>\n");
    }

    private static void appendFooterTags(final StringBuilder sb, final TestExecutionReport.ReportStepEntry step, final int parentIndex, final int subIndex, final boolean hasSubSteps)
    {
        final boolean isSub = subIndex >= 0;
        final String footerClass = isSub ? "sub-step-footer" : "step-card-footer";
        int llmCount = !step.getLlmCalls().isEmpty() ? step.getLlmCalls().size() : (step.getStandardCalls() + step.getVerificationCalls() + step.getRcaCalls());
        int actionCount = step.getActions().size();
        int screenshotCount = step.getScreenshots().size();
        long inTokens = 0;
        long outTokens = 0;

        if (!step.getLlmCalls().isEmpty())
        {
            for (final TestExecutionReport.ReportLlmCallEntry call : step.getLlmCalls())
            {
                inTokens += call.getInputTokens();
                outTokens += call.getOutputTokens();
            }
        }
        else
        {
            inTokens = step.getStandardInputTokens() + step.getVerificationInputTokens() + step.getRcaInputTokens();
            outTokens = step.getStandardOutputTokens() + step.getVerificationOutputTokens() + step.getRcaOutputTokens();
        }

        if (hasSubSteps && !isSub)
        {
            if (actionCount == 0)
            {
                for (final TestExecutionReport.ReportStepEntry sub : step.getSubSteps())
                {
                    actionCount += sub.getActions().size();
                }
            }
            if (screenshotCount == 0)
            {
                for (final TestExecutionReport.ReportStepEntry sub : step.getSubSteps())
                {
                    screenshotCount += sub.getScreenshots().size();
                }
            }
            if (step.getLlmCalls().isEmpty())
            {
                int aggregatedLlmCount = 0;
                long aggregatedInTokens = 0;
                long aggregatedOutTokens = 0;
                for (final TestExecutionReport.ReportStepEntry sub : step.getSubSteps())
                {
                    aggregatedLlmCount += !sub.getLlmCalls().isEmpty() ? sub.getLlmCalls().size() : (sub.getStandardCalls() + sub.getVerificationCalls() + sub.getRcaCalls());
                    if (!sub.getLlmCalls().isEmpty())
                    {
                        for (final TestExecutionReport.ReportLlmCallEntry call : sub.getLlmCalls())
                        {
                            aggregatedInTokens += call.getInputTokens();
                            aggregatedOutTokens += call.getOutputTokens();
                        }
                    }
                    else
                    {
                        aggregatedInTokens += sub.getStandardInputTokens() + sub.getVerificationInputTokens() + sub.getRcaInputTokens();
                        aggregatedOutTokens += sub.getStandardOutputTokens() + sub.getVerificationOutputTokens() + sub.getRcaOutputTokens();
                    }
                }
                if (aggregatedLlmCount > 0)
                {
                    llmCount = aggregatedLlmCount;
                }
                if (inTokens == 0 && outTokens == 0)
                {
                    inTokens = aggregatedInTokens;
                    outTokens = aggregatedOutTokens;
                }
            }
        }

        if (inTokens == 0 && outTokens == 0)
        {
            inTokens = step.getStandardInputTokens() + step.getVerificationInputTokens() + step.getRcaInputTokens();
            outTokens = step.getStandardOutputTokens() + step.getVerificationOutputTokens() + step.getRcaOutputTokens();
        }

        if (actionCount > 0 || step.getStandardCalls() > 0 || step.getVerificationCalls() > 0 || step.getRcaCalls() > 0 || hasSubSteps || !step.getLlmCalls().isEmpty() || screenshotCount > 0 || step.getSsimScore() != null || step.getVerificationResult() != null)
        {
            sb.append("          <div class=\"").append(footerClass).append("\">\n");
            if (step.getSsimScore() != null)
            {
                final double score = step.getSsimScore();
                final double min = step.getSsimMinScore() != null ? step.getSsimMinScore() : 0.99;
                final boolean pass = score >= min;
                sb.append("            <span class=\"footer-tag ").append(pass ? "ssim-pass" : "ssim-fail").append("\">🖼️ SSIM: ")
                    .append(String.format("%.4f", score)).append(" (Min: ").append(String.format("%.2f", min)).append(")</span>\n");
            }
            if (step.getVerificationResult() != null)
            {
                final boolean pass = step.getVerificationResult().passed();
                sb.append("            <span class=\"footer-tag ").append(pass ? "verif-pass" : "verif-fail")
                  .append("\" onclick=\"event.stopPropagation(); openAndSelectStep(").append(parentIndex).append(", ").append(subIndex).append(", 'verification')\">🔍 Verification: ").append(pass ? "PASSED" : "FAILED").append("</span>\n");
            }
            if (actionCount > 0)
            {
                sb.append("            <span class=\"footer-tag\" onclick=\"event.stopPropagation(); openAndSelectStep(").append(parentIndex).append(", ").append(subIndex).append(", 'actions')\">🎯 ").append(actionCount).append(" action(s)</span>\n");
            }
            if (screenshotCount > 0)
            {
                final String firstDims = !step.getScreenshots().isEmpty()
                    ? step.getScreenshots().get(0).getDimensions()
                    : (hasSubSteps && !step.getSubSteps().isEmpty() && !step.getSubSteps().get(0).getScreenshots().isEmpty()
                        ? step.getSubSteps().get(0).getScreenshots().get(0).getDimensions()
                        : null);
                final String dimText = firstDims != null ? " (" + firstDims + ")" : "";
                sb.append("            <span class=\"footer-tag highlight\" onclick=\"event.stopPropagation(); openAndSelectStep(").append(parentIndex).append(", ").append(subIndex).append(", 'visuals')\">📸 ").append(screenshotCount).append(" screenshot(s)").append(dimText).append("</span>\n");
            }
            if (llmCount > 0)
            {
                final StringBuilder llmTag = new StringBuilder("🤖 ").append(llmCount).append(" LLM call(s)");
                if (inTokens > 0 || outTokens > 0)
                {
                    llmTag.append(", ").append(NUMBER_FORMAT.format(inTokens)).append(" in/ ").append(NUMBER_FORMAT.format(outTokens)).append(" out");
                }
                sb.append("            <span class=\"footer-tag\" onclick=\"event.stopPropagation(); openAndSelectStep(").append(parentIndex).append(", ").append(subIndex).append(", 'llm')\">").append(llmTag).append("</span>\n");
            }
            if (hasSubSteps)
            {
                sb.append("            <span class=\"footer-tag highlight\">✂️ ").append(step.getSubSteps().size()).append(" sub-step(s)</span>\n");
            }
            sb.append("          </div>\n");
        }
    }

    private static void renderStepCardWithSubSteps(final StringBuilder sb, final TestExecutionReport.ReportStepEntry step, final int index)
    {
        final String stepStatus = step.getStatus() != null ? step.getStatus().toUpperCase() : "PENDING";
        final boolean isNotRun = step.isNotRun();
        final String stepPillClass = "PASSED".equals(stepStatus) || "SUCCESS".equals(stepStatus) ? "pill-pass"
            : "HEALED".equals(stepStatus) ? "pill-heal"
            : "FAILED".equals(stepStatus) ? "pill-fail"
            : isNotRun ? "pill-not-run"
            : "SKIPPED".equals(stepStatus) ? "pill-skip" : "pill-pending";

        final boolean hasSubSteps = !step.getSubSteps().isEmpty();
        final String cardExtraClass = isNotRun ? " step-card-not-run" : "";

        sb.append("        <div class=\"step-card step-select-item").append(cardExtraClass).append("\" id=\"step-item-").append(index).append("\">\n");
        sb.append("          <div class=\"step-header\">\n");
        sb.append("            <div class=\"step-header-left\">\n");
        sb.append("              <span class=\"step-number\">#").append(index + 1).append("</span>\n");
        sb.append("              <span class=\"step-status-pill ").append(stepPillClass).append("\">").append(stepStatus).append("</span>\n");
        appendStepBadges(sb, step);
        sb.append("            </div>\n");
        sb.append("            <div class=\"step-header-right\">\n");
        long stepDuration = step.getDurationMs();
        if (stepDuration <= 0 && hasSubSteps)
        {
            for (final TestExecutionReport.ReportStepEntry sub : step.getSubSteps())
            {
                stepDuration += sub.getDurationMs();
            }
        }
        if (stepDuration > 0)
        {
            sb.append("              <span class=\"step-duration\">").append(NUMBER_FORMAT.format(stepDuration)).append(" ms</span>\n");
        }
        sb.append("              <button class=\"btn-inspect-step\" onclick=\"openAndSelectStep(").append(index).append(", -1)\">🔍 Inspect</button>\n");
        sb.append("            </div>\n");
        sb.append("          </div>\n");

        sb.append("          <div class=\"step-body\" onclick=\"openAndSelectStep(").append(index).append(", -1)\">\n");
        sb.append("            <div class=\"step-instruction-full\">").append(escapeHtml(step.getInstruction())).append("</div>\n");
        if (step.getSourceFile() != null)
        {
            sb.append("            <div class=\"step-source-meta\">📄 ").append(escapeHtml(step.getSourceFile()))
              .append(step.getLineNumber() > 0 ? ":" + step.getLineNumber() : "").append("</div>\n");
        }
        if (step.getFailureReason() != null && !step.getFailureReason().isBlank())
        {
            sb.append("            <div class=\"step-card-error-banner\">❌ <strong>Error:</strong> ")
              .append(escapeHtml(step.getFailureReason())).append("</div>\n");
        }
        if (step.getNotRunReason() != null && !step.getNotRunReason().isBlank())
        {
            sb.append("            <div class=\"step-card-not-run-banner\">⏹️ <em>")
              .append(escapeHtml(step.getNotRunReason())).append("</em></div>\n");
        }
        appendScreenshotPreviews(sb, step.getScreenshots(), "Step #" + (index + 1));
        sb.append("          </div>\n");

        // Render Action and LLM Summary tags for parent
        appendFooterTags(sb, step, index, -1, hasSubSteps);

        // Render Nested Sub-Steps Hierarchy if compound step was split
        if (hasSubSteps)
        {
            sb.append("          <div class=\"sub-steps-container\">\n");
            sb.append("            <div class=\"sub-steps-header\">Sub-Steps:</div>\n");
            for (int s = 0; s < step.getSubSteps().size(); s++)
            {
                final TestExecutionReport.ReportStepEntry sub = step.getSubSteps().get(s);
                final String subStatus = sub.getStatus() != null ? sub.getStatus().toUpperCase() : "SUCCESS";
                final boolean isSubNotRun = sub.isNotRun();
                final String subPillClass = "PASSED".equals(subStatus) || "SUCCESS".equals(subStatus) ? "pill-pass"
                    : "HEALED".equals(subStatus) ? "pill-heal"
                    : "FAILED".equals(subStatus) ? "pill-fail"
                    : isSubNotRun ? "pill-not-run"
                    : "SKIPPED".equals(subStatus) ? "pill-skip" : "pill-pending";
                final String subCardExtraClass = isSubNotRun ? " sub-step-card-not-run" : "";

                sb.append("            <div class=\"sub-step-card").append(subCardExtraClass).append("\" id=\"substep-item-").append(index).append("-").append(s).append("\">\n");
                sb.append("              <div class=\"sub-step-header\">\n");
                sb.append("                <div class=\"sub-step-header-left\">\n");
                sb.append("                  <span class=\"sub-step-number\">#").append(index + 1).append(".").append(s + 1).append("</span>\n");
                sb.append("                  <span class=\"step-status-pill ").append(subPillClass).append("\">").append(subStatus).append("</span>\n");
                appendStepBadges(sb, sub);
                sb.append("                  <span class=\"sub-step-instruction\" onclick=\"openAndSelectStep(").append(index).append(", ").append(s).append(")\">").append(escapeHtml(sub.getInstruction())).append("</span>\n");
                sb.append("                </div>\n");
                sb.append("                <div class=\"sub-step-header-right\">\n");
                if (sub.getDurationMs() > 0)
                {
                    sb.append("                  <span class=\"sub-step-duration\">").append(NUMBER_FORMAT.format(sub.getDurationMs())).append(" ms</span>\n");
                }
                sb.append("                  <button class=\"btn-inspect-substep\" onclick=\"openAndSelectStep(").append(index).append(", ").append(s).append(")\">🔍 Inspect</button>\n");
                sb.append("                </div>\n");
                sb.append("              </div>\n");

                if (sub.getFailureReason() != null && !sub.getFailureReason().isBlank())
                {
                    sb.append("              <div class=\"step-card-error-banner\">❌ <strong>Error:</strong> ")
                      .append(escapeHtml(sub.getFailureReason())).append("</div>\n");
                }
                if (sub.getNotRunReason() != null && !sub.getNotRunReason().isBlank())
                {
                    sb.append("              <div class=\"step-card-not-run-banner\">⏹️ <em>")
                      .append(escapeHtml(sub.getNotRunReason())).append("</em></div>\n");
                }

                if (!sub.getScreenshots().isEmpty())
                {
                    sb.append("              <div class=\"sub-step-body\" onclick=\"openAndSelectStep(").append(index).append(", ").append(s).append(")\">\n");
                    appendScreenshotPreviews(sb, sub.getScreenshots(), "Step #" + (index + 1) + "." + (s + 1));
                    sb.append("              </div>\n");
                }

                appendFooterTags(sb, sub, index, s, false);
                sb.append("            </div>\n");
            }
            sb.append("          </div>\n");
        }

        sb.append("        </div>\n");
    }

    private static void appendClientScript(final StringBuilder sb, final TestExecutionReport report)
    {
        Map<String, String> systemPrompts = Collections.emptyMap();
        sb.append("<script id=\"stepDataPayload\" type=\"application/json\">\n");
        try
        {
            final JsonNode stepsNode = OBJECT_MAPPER.valueToTree(report.getSteps());
            if (stepsNode instanceof ArrayNode stepsArray)
            {
                systemPrompts = SystemPromptDeduplicator.deduplicateStepsArray(stepsArray);
            }
            final String json = OBJECT_MAPPER.writeValueAsString(stepsNode);
            sb.append(escapeJsonScriptPayload(json));
        }
        catch (final Exception e)
        {
            sb.append("[]");
        }
        sb.append("\n</script>\n");

        if (!systemPrompts.isEmpty())
        {
            sb.append("<script id=\"systemPromptsPayload\" type=\"application/json\">\n");
            try
            {
                final String promptsJson = OBJECT_MAPPER.writeValueAsString(systemPrompts);
                sb.append(escapeJsonScriptPayload(promptsJson));
            }
            catch (final Exception e)
            {
                sb.append("{}");
            }
            sb.append("\n</script>\n");
        }

        sb.append("""
        <script>
        (function() {
            var rawJson = document.getElementById('stepDataPayload').textContent;
            var steps = [];
            try {
                steps = JSON.parse(rawJson) || [];
            } catch(e) {
                console.error("Failed to parse steps payload", e);
            }
            var sysPromptsEl = document.getElementById('systemPromptsPayload');
            var systemPrompts = {};
            if (sysPromptsEl) {
                try {
                    systemPrompts = JSON.parse(sysPromptsEl.textContent) || {};
                } catch(e) {
                    console.error("Failed to parse systemPrompts payload", e);
                }
            }

            function hydrateStepSystemPrompts(stepList) {
                if (!Array.isArray(stepList)) return;
                for (var i = 0; i < stepList.length; i++) {
                    var step = stepList[i];
                    if (!step) continue;
                    if (Array.isArray(step.llmCalls)) {
                        for (var j = 0; j < step.llmCalls.length; j++) {
                            var call = step.llmCalls[j];
                            if (call && !(typeof call.systemPrompt === 'string' && call.systemPrompt.trim().length > 0) && call.systemPromptId
                                    && Object.prototype.hasOwnProperty.call(systemPrompts, call.systemPromptId)
                                    && typeof systemPrompts[call.systemPromptId] === 'string') {
                                call.systemPrompt = systemPrompts[call.systemPromptId];
                            }
                        }
                    }
                    if (Array.isArray(step.subSteps)) {
                        hydrateStepSystemPrompts(step.subSteps);
                    }
                }
            }
            hydrateStepSystemPrompts(steps);

            var currentParentIdx = 0;
            var currentSubIdx = -1;
            var currentTab = 'llm';
            var isInspectorOpen = false;
            var currentInspectorWidth = 520;

            function formatNumber(n) {
                if (n == null) return "0";
                return n.toString().replace(/\\B(?=(\\d{3})+(?!\\d))/g, ",");
            }

            function formatCost(c) {
                if (c == null) return "$0.0000";
                return "$" + Number(c).toFixed(4);
            }

            function escapeHtml(str) {
                if (str == null) return '';
                return String(str)
                    .replace(/&/g, '&amp;')
                    .replace(/</g, '&lt;')
                    .replace(/>/g, '&gt;')
                    .replace(/"/g, '&quot;')
                    .replace(/'/g, '&#39;');
            }

            function escapeAttr(str) {
                return escapeHtml(str);
            }

            function parseJsonResponse(raw) {
                if (!raw) return null;
                var str = String(raw).trim();
                var fenceStart = str.indexOf('```json');
                if (fenceStart !== -1) {
                    var fenceEnd = str.indexOf('```', fenceStart + 7);
                    str = fenceEnd !== -1 ? str.substring(fenceStart + 7, fenceEnd).trim() : str.substring(fenceStart + 7).trim();
                } else {
                    var generalFence = str.indexOf('```');
                    if (generalFence !== -1) {
                        var fenceEnd = str.indexOf('```', generalFence + 3);
                        str = fenceEnd !== -1 ? str.substring(generalFence + 3, fenceEnd).trim() : str.substring(generalFence + 3).trim();
                    }
                }
                var firstBrace = str.indexOf('{');
                var lastBrace = str.lastIndexOf('}');
                if (firstBrace !== -1 && lastBrace > firstBrace) {
                    str = str.substring(firstBrace, lastBrace + 1);
                }
                try {
                    return JSON.parse(str);
                } catch(e) {
                    return null;
                }
            }

            window.setInspectorWidth = function(widthPx) {
                currentInspectorWidth = Math.max(380, Math.min(1200, widthPx));
                var layout = document.getElementById('stepsSplitLayout');
                if (layout && layout.classList.contains('inspector-open')) {
                    layout.style.gridTemplateColumns = '1fr 8px ' + currentInspectorWidth + 'px';
                }
            };

            window.toggleInspector = function() {
                if (isInspectorOpen) {
                    window.closeInspector();
                } else {
                    window.openInspector();
                }
            };

            window.openInspector = function() {
                isInspectorOpen = true;
                var layout = document.getElementById('stepsSplitLayout');
                if (layout) {
                    layout.classList.add('inspector-open');
                    layout.style.gridTemplateColumns = '1fr 8px ' + currentInspectorWidth + 'px';
                }
                var btn = document.getElementById('btnToggleInspector');
                if (btn) btn.classList.add('active');
            };

            window.closeInspector = function() {
                isInspectorOpen = false;
                var layout = document.getElementById('stepsSplitLayout');
                if (layout) {
                    layout.classList.remove('inspector-open');
                    layout.style.gridTemplateColumns = '1fr';
                }
                var btn = document.getElementById('btnToggleInspector');
                if (btn) btn.classList.remove('active');
                document.querySelectorAll('.step-select-item').forEach(function(item) {
                    item.classList.remove('active');
                });
                document.querySelectorAll('.sub-step-card').forEach(function(item) {
                    item.classList.remove('active');
                });
            };

            // Draggable splitter initialization
            var resizer = document.getElementById('splitResizer');
            if (resizer) {
                var isDragging = false;
                resizer.addEventListener('mousedown', function(e) {
                    isDragging = true;
                    document.body.style.cursor = 'col-resize';
                    document.body.style.userSelect = 'none';
                });

                document.addEventListener('mousemove', function(e) {
                    if (!isDragging) return;
                    var container = document.getElementById('stepsSplitLayout');
                    if (!container) return;
                    var containerRect = container.getBoundingClientRect();
                    var newWidth = containerRect.right - e.clientX;
                    window.setInspectorWidth(newWidth);
                });

                document.addEventListener('mouseup', function(e) {
                    if (isDragging) {
                        isDragging = false;
                        document.body.style.cursor = '';
                        document.body.style.userSelect = '';
                    }
                });
            }

            window.switchInspectorTab = function(tabId) {
                currentTab = tabId;
                var tabBtns = document.querySelectorAll('.inspector-tabs .tab-btn');
                tabBtns.forEach(function(btn) { btn.classList.remove('active'); });

                var targetBtn = document.getElementById('tabBtn-' + tabId);
                if (targetBtn) targetBtn.classList.add('active');

                var panels = document.querySelectorAll('.inspector-content .tab-panel');
                panels.forEach(function(p) { p.classList.remove('active'); });

                var targetPanel = document.getElementById('panel-' + tabId);
                if (targetPanel) targetPanel.classList.add('active');
            };

            window.copyLlmField = function(callIndex, fieldName, btn) {
                var step = getActiveStepObject();
                if (!step || !step.llmCalls || !step.llmCalls[callIndex]) return;
                var rawVal = step.llmCalls[callIndex][fieldName];
                var val = Array.isArray(rawVal) ? rawVal.join('\\n') : (rawVal || '');
                if (navigator.clipboard) {
                    navigator.clipboard.writeText(val).then(function() {
                        var original = btn.textContent;
                        btn.textContent = "✓ Copied";
                        setTimeout(function() { btn.textContent = original; }, 1500);
                    });
                }
            };

            window.copyActionTarget = function(actionIndex, btn) {
                var step = getActiveStepObject();
                if (!step || !step.actions || !step.actions[actionIndex]) return;
                var act = step.actions[actionIndex];
                var val = act.resolvedTarget || act.target || '';
                if (navigator.clipboard) {
                    navigator.clipboard.writeText(val).then(function() {
                        var original = btn.textContent;
                        btn.textContent = "✓ Copied";
                        setTimeout(function() { btn.textContent = original; }, 1500);
                    });
                }
            };

            function getActiveStepObject() {
                if (currentParentIdx < 0 || currentParentIdx >= steps.length) return null;
                var parent = steps[currentParentIdx];
                if (currentSubIdx >= 0 && parent.subSteps && currentSubIdx < parent.subSteps.length) {
                    return parent.subSteps[currentSubIdx];
                }
                return parent;
            }

            window.openAndSelectStep = function(parentIndex, subIndex, preferredTab) {
                window.openInspector();
                window.selectStep(parentIndex, subIndex, preferredTab);
            };

            window.selectStep = function(parentIndex, subIndex, preferredTab) {
                if (parentIndex < 0 || parentIndex >= steps.length) return;
                currentParentIdx = parentIndex;
                currentSubIdx = (subIndex != null ? subIndex : -1);

                // Highlight active step item
                document.querySelectorAll('.step-select-item').forEach(function(item, idx) {
                    if (idx === parentIndex && currentSubIdx < 0) {
                        item.classList.add('active');
                    } else {
                        item.classList.remove('active');
                    }
                });

                document.querySelectorAll('.sub-step-card').forEach(function(item) {
                    item.classList.remove('active');
                });
                if (currentSubIdx >= 0) {
                    var subEl = document.getElementById('substep-item-' + parentIndex + '-' + currentSubIdx);
                    if (subEl) subEl.classList.add('active');
                }

                var step = getActiveStepObject();
                if (!step) return;

                // Update Header
                var badgeLabel = currentSubIdx >= 0 ? ('Step #' + (parentIndex + 1) + '.' + (currentSubIdx + 1)) : ('Step #' + (parentIndex + 1));
                document.getElementById('inspStepBadge').textContent = badgeLabel;

                var statusPill = document.getElementById('inspStatusPill');
                var status = (step.status || 'PENDING').toUpperCase();
                statusPill.textContent = status;
                statusPill.className = 'step-status-pill ' + (
                    status === 'SUCCESS' || status === 'PASSED' ? 'pill-pass' :
                    status === 'HEALED' ? 'pill-heal' :
                    status === 'FAILED' ? 'pill-fail' :
                    status === 'SKIPPED' ? 'pill-skip' :
                    status === 'NOT RUN' || status === 'NOT_RUN' || status === 'UNREACHED' ? 'pill-not-run' : 'pill-pending'
                );

                var duration = step.durationMs || 0;
                if (currentSubIdx < 0 && step.subSteps && step.subSteps.length > 0 && duration <= 0) {
                    step.subSteps.forEach(function(sub) {
                        duration += (sub.durationMs || 0);
                    });
                }
                document.getElementById('inspDuration').textContent = formatNumber(duration) + ' ms';
                document.getElementById('inspInstruction').textContent = step.instruction || 'No instruction';

                var rawTpl = document.getElementById('inspRawTemplate');
                if (step.rawInstruction && step.rawInstruction !== step.instruction) {
                    rawTpl.textContent = 'Template: ' + step.rawInstruction;
                    rawTpl.style.display = 'block';
                } else {
                    rawTpl.style.display = 'none';
                }

                var scopeEl = document.getElementById('inspScopeContext');
                if (scopeEl) {
                    if (currentSubIdx >= 0 && steps[currentParentIdx] && steps[currentParentIdx].instruction) {
                        scopeEl.textContent = '📍 Scope: ' + steps[currentParentIdx].instruction;
                        scopeEl.style.display = 'block';
                    } else {
                        scopeEl.style.display = 'none';
                    }
                }

                var bugBadge = document.getElementById('inspBugBadge');
                if (step.bug) {
                    bugBadge.style.display = 'inline-block';
                    bugBadge.textContent = step.bugDetails ? ('🐛 BUG: ' + step.bugDetails) : '🐛 BUG EXPECTED';
                } else {
                    bugBadge.style.display = 'none';
                }

                var modeBadge = document.getElementById('inspModeBadge');
                if (modeBadge) {
                    var isLlm = (step.llmCalls && step.llmCalls.length > 0) || (step.standardCalls > 0) || (step.verificationCalls > 0) || (step.rcaCalls > 0);
                    var isReplay = !isLlm && ((step.actions && step.actions.length > 0) || step.replayed);
                    if (isLlm) {
                        modeBadge.style.display = 'inline-block';
                        modeBadge.className = 'badge-flag pill-mode-llm';
                        modeBadge.textContent = '🤖 LLM';
                    } else if (isReplay) {
                        modeBadge.style.display = 'inline-block';
                        modeBadge.className = 'badge-flag pill-mode-replay';
                        modeBadge.textContent = '⚡ REPLAY';
                    } else {
                        modeBadge.style.display = 'none';
                    }
                }

                var markerBadge = document.getElementById('inspMarkerBadge');
                if (markerBadge) {
                    if (step.marker) {
                        markerBadge.style.display = 'inline-block';
                    } else {
                        markerBadge.style.display = 'none';
                    }
                }

                var visBadge = document.getElementById('inspVisualBadge');
                if (step.visual) {
                    visBadge.style.display = 'inline-block';
                } else {
                    visBadge.style.display = 'none';
                }

                var verifBadge = document.getElementById('inspVerificationBadge');
                var tabVerifBadge = document.getElementById('tabVerifBadge');
                var vPass = step.verificationResult
                    ? (step.verificationResult.passed !== undefined ? step.verificationResult.passed : (step.verificationResult.overallVerdict ? step.verificationResult.overallVerdict.passed : false))
                    : false;
                if (step.verificationResult && (step.status !== 'FAILED' || !vPass)) {
                    verifBadge.style.display = 'inline-block';
                    verifBadge.textContent = vPass ? '🔍 VERIFIED' : '⚠️ VERIF FAILED';
                    verifBadge.className = 'badge-flag ' + (vPass ? 'verification-badge-pass' : 'verification-badge-fail');

                    tabVerifBadge.style.display = 'inline-block';
                    tabVerifBadge.textContent = vPass ? 'PASS' : 'FAIL';
                    tabVerifBadge.className = 'pill-verif-badge ' + (vPass ? 'pill-pass' : 'pill-fail');
                } else {
                    verifBadge.style.display = 'none';
                    tabVerifBadge.style.display = 'none';
                }

                var srcEl = document.getElementById('inspSourceFile');
                if (step.sourceFile) {
                    srcEl.textContent = '📄 ' + step.sourceFile + (step.lineNumber ? ':' + step.lineNumber : '');
                    srcEl.style.display = 'block';
                } else {
                    srcEl.style.display = 'none';
                }

                var ctxBadge = document.getElementById('inspContextBadge');
                if (step.contextLevels) {
                    ctxBadge.textContent = step.contextLevels + (step.escalations ? ' (⚡ ' + step.escalations + ' esc)' : '');
                    ctxBadge.style.display = 'inline-block';
                } else {
                    ctxBadge.style.display = 'none';
                }

                var errEl = document.getElementById('inspErrorBanner');
                if (step.failureReason) {
                    errEl.innerHTML = '❌ <strong>Error:</strong> <span>' + escapeHtml(step.failureReason) + '</span>';
                    errEl.className = 'inspector-error-banner';
                    errEl.style.display = 'block';
                } else if (step.notRunReason) {
                    errEl.innerHTML = '⏹️ <em>' + escapeHtml(step.notRunReason) + '</em>';
                    errEl.className = 'step-card-not-run-banner';
                    errEl.style.display = 'block';
                } else {
                    errEl.style.display = 'none';
                }

                var errBadge = document.getElementById('tabErrorBadge');
                if (errBadge) {
                    errBadge.style.display = (step.failureReason && !step.bug) ? 'inline-block' : 'none';
                }

                // Update Tab Counts
                var llmCalls = (step.llmCalls && step.llmCalls.length > 0) ? step.llmCalls : [];
                var actions = (step.actions && step.actions.length > 0) ? step.actions : [];
                var visuals = (step.screenshots && step.screenshots.length > 0) ? step.screenshots : [];

                if (currentSubIdx < 0 && step.subSteps && step.subSteps.length > 0) {
                    if (llmCalls.length === 0) {
                        step.subSteps.forEach(function(sub) {
                            if (sub.llmCalls) {
                                llmCalls = llmCalls.concat(sub.llmCalls);
                            }
                        });
                    }
                    if (actions.length === 0) {
                        step.subSteps.forEach(function(sub) {
                            if (sub.actions) {
                                actions = actions.concat(sub.actions);
                            }
                        });
                    }
                    if (visuals.length === 0) {
                        step.subSteps.forEach(function(sub) {
                            if (sub.screenshots) {
                                visuals = visuals.concat(sub.screenshots);
                            }
                        });
                    }
                }

                document.getElementById('tabLlmCount').textContent = llmCalls.length;
                document.getElementById('tabActionsCount').textContent = actions.length;
                document.getElementById('tabVisualsCount').textContent = visuals.length;
                var initialNotesEl = document.getElementById('tabNotesCount');
                if (initialNotesEl) initialNotesEl.textContent = '0';

                // Tab Auto-Selection
                if (preferredTab) {
                    window.switchInspectorTab(preferredTab);
                } else if (step.verificationResult && !step.verificationResult.passed) {
                    window.switchInspectorTab('verification');
                } else if (step.failureReason && llmCalls.length === 0) {
                    window.switchInspectorTab('reasoning');
                } else if (step.visual || (visuals.length > 0 && llmCalls.length === 0)) {
                    window.switchInspectorTab('visuals');
                } else {
                    window.switchInspectorTab('llm');
                }

                // 1. Render LLM Panel (Safe Text Rendering via DOM textContent)
                var llmPanel = document.getElementById('panel-llm');
                llmPanel.innerHTML = '';
                if (llmCalls.length === 0) {
                    var emptyDiv = document.createElement('div');
                    emptyDiv.className = 'empty-inspector-state';
                    emptyDiv.textContent = 'No direct LLM completion calls recorded for this step (replayed or deterministic).';
                    llmPanel.appendChild(emptyDiv);
                } else {
                    llmCalls.forEach(function(call, ci) {
                        var card = document.createElement('div');
                        card.className = 'llm-call-card';

                        var header = document.createElement('div');
                        header.className = 'llm-call-header';

                        var cap = (call.capability || 'TEXT').toUpperCase();
                        var callTitle;
                        if (cap === 'VERIFICATION') {
                            callTitle = '<span class="badge-phase continuation">Verification</span>';
                        } else if (cap === 'JUDGE') {
                            callTitle = '<span class="badge-phase judge">Quality Judge</span>';
                        } else if (cap === 'VISUAL_RCA') {
                            callTitle = '<span class="badge-phase prelude">Visual RCA</span>';
                        } else if (cap === 'LINTER') {
                            callTitle = '<span class="badge-phase prelude">Playbook Linter</span>';
                        } else if (cap === 'POST_FLIGHT_LINTER') {
                            callTitle = '<span class="badge-phase prelude">Post-Flight Linter</span>';
                        } else if (cap === 'VISION') {
                            callTitle = '<span class="badge-role">Call #' + (ci + 1) + '</span><span class="badge-modality vision">Vision 📸</span>';
                        } else {
                            callTitle = '<span class="badge-role">Call #' + (ci + 1) + '</span><span class="badge-modality text">Text</span>';
                        }

                        header.innerHTML = '<div class="llm-call-title">' + callTitle + ' &bull; <code>' + (call.modelName || 'default') + '</code></div>' +
                                           '<div class="llm-call-meta">' + formatNumber(call.durationMs || 0) + ' ms | ' + formatNumber(call.totalTokens || 0) + ' tokens (' + formatCost(call.estimatedCostUsd) + ')</div>';
                        card.appendChild(header);

                        var promptItems = [];
                        if (call.systemPrompt) {
                            promptItems.push({ label: 'System Prompt:', text: call.systemPrompt, field: 'systemPrompt', name: 'System' });
                        }
                        if (call.availableTools && call.availableTools.length > 0) {
                            var toolsText = call.availableTools.join('\\n');
                            promptItems.push({ label: 'Available Native Tools (' + call.availableTools.length + '):', text: toolsText, field: 'availableTools', name: 'Tools' });
                        }
                        if (call.userPrompt) {
                            promptItems.push({ label: 'User Prompt & DOM Context (Plain Text):', text: call.userPrompt, field: 'userPrompt', name: 'User Prompt & DOM' });
                        }

                        if (promptItems.length > 0) {
                            var promptsWrapper = document.createElement('div');
                            promptsWrapper.className = 'llm-prompts-wrapper collapsed';

                            var promptNames = promptItems.map(function(p) { return p.name; }).join(', ');

                            var toggleBar = document.createElement('div');
                            toggleBar.className = 'llm-prompts-toggle';
                            toggleBar.title = 'Click to expand/collapse prompt details (' + promptNames + ')';

                            var toggleTitle = document.createElement('div');
                            toggleTitle.className = 'llm-prompts-toggle-title';

                            var chevron = document.createElement('span');
                            chevron.className = 'prompts-chevron';
                            chevron.textContent = '▶';
                            toggleTitle.appendChild(chevron);

                            var toggleLabel = document.createElement('span');
                            toggleLabel.className = 'prompts-toggle-label';
                            toggleLabel.textContent = 'Prompts & Context (' + promptItems.length + ')';
                            toggleTitle.appendChild(toggleLabel);

                            var toggleSummary = document.createElement('span');
                            toggleSummary.className = 'prompts-toggle-summary';
                            toggleSummary.textContent = '• ' + promptNames;
                            toggleTitle.appendChild(toggleSummary);

                            toggleBar.appendChild(toggleTitle);

                            var toggleHint = document.createElement('span');
                            toggleHint.className = 'prompts-toggle-hint';
                            toggleHint.textContent = 'Click to expand';
                            toggleBar.appendChild(toggleHint);

                            var promptsBody = document.createElement('div');
                            promptsBody.className = 'llm-prompts-body';

                            promptItems.forEach(function(p) {
                                var sec = createPromptSection(p.label, p.text, ci, p.field, true);
                                promptsBody.appendChild(sec);
                            });

                            toggleBar.onclick = function() {
                                var isNowCollapsed = promptsWrapper.classList.toggle('collapsed');
                                chevron.textContent = isNowCollapsed ? '▶' : '▼';
                                toggleHint.textContent = isNowCollapsed ? 'Click to expand' : 'Click to collapse';
                            };

                            promptsWrapper.appendChild(toggleBar);
                            promptsWrapper.appendChild(promptsBody);
                            card.appendChild(promptsWrapper);
                        }

                        if (call.thinking) {
                            var tSec = createPromptSection('Model Thought / Reasoning:', call.thinking, ci, 'thinking', false);
                            tSec.classList.add('thought-section');
                            card.appendChild(tSec);
                        }

                        if (call.responseContent) {
                            var sec = createPromptSection('Raw Model Response:', call.responseContent, ci, 'responseContent', false);
                            sec.classList.add('response-section');
                            card.appendChild(sec);
                        }

                        llmPanel.appendChild(card);
                    });
                }

                // 2. Render Actions Panel
                var actionsPanel = document.getElementById('panel-actions');
                actionsPanel.innerHTML = '';
                if (actions.length === 0) {
                    var emptyDiv = document.createElement('div');
                    emptyDiv.className = 'empty-inspector-state';
                    emptyDiv.textContent = 'No target DOM actions executed in this step.';
                    actionsPanel.appendChild(emptyDiv);
                } else {
                    var tableWrapper = document.createElement('div');
                    tableWrapper.className = 'table-container';
                    var table = document.createElement('table');
                    table.className = 'data-table actions-table';
                    table.innerHTML = '<thead><tr><th>#</th><th>Action</th><th>Target Selector</th><th>Value</th><th>Reasoning</th><th>Result</th></tr></thead>';
                    var tbody = document.createElement('tbody');
                    actions.forEach(function(a, ai) {
                        var tr = document.createElement('tr');
                        var resClass = a.success ? (a.healed ? 'status-heal' : 'status-pass') : 'status-fail';
                        var resText = a.success ? (a.healed ? 'HEALED' : 'SUCCESS') : 'FAILED';

                        var displayTarget = a.resolvedTarget || a.target || '-';
                        var origTarget = a.expectedTarget || a.originalTarget || a.healedFrom || (a.healed ? a.target : null);
                        var hasTargetTpl = !a.healed && a.target && a.resolvedTarget && a.target !== a.resolvedTarget;
                        var targetHtml;
                        if (displayTarget === '-') {
                            targetHtml = '<span class="text-muted">-</span>';
                        } else {
                            targetHtml = '<code class="code-selector" onclick="copyActionTarget(' + ai + ', this)" title="Click to copy">' + escapeHtml(displayTarget) + '</code>';
                            if (origTarget && origTarget !== displayTarget) {
                                targetHtml += '<div class="action-healed-note" title="Original Recorded Selector">🧬 Healed from: <code>' + escapeHtml(origTarget) + '</code></div>';
                            } else if (hasTargetTpl) {
                                targetHtml += '<div class="action-tpl-note" title="Original Parameterized Template">Template: <code>' + escapeHtml(a.target) + '</code></div>';
                            }
                        }

                        var displayValue = a.resolvedValue || a.value || '-';
                        var hasValueTpl = a.value && a.resolvedValue && a.value !== a.resolvedValue;
                        var valueHtml;
                        if (displayValue === '-') {
                            valueHtml = '<span class="text-muted">-</span>';
                        } else {
                            valueHtml = '<code>' + escapeHtml(displayValue) + '</code>';
                            if (hasValueTpl) {
                                valueHtml += '<div class="action-tpl-note" title="Original Parameterized Template">Template: <code>' + escapeHtml(a.value) + '</code></div>';
                            }
                        }

                        var phaseHtml = '';
                        if (a.phase) {
                            var pCls = a.phase.toLowerCase();
                            var pTitle = a.phase === 'PRELUDE'
                                ? 'Executed as prelude action to reveal UI elements (status: CONTINUE)'
                                : 'Executed after DOM state refresh to complete step';
                            phaseHtml = ' <span class="badge-phase ' + pCls + '" title="' + escapeHtml(pTitle) + '">' + escapeHtml(a.phase) + '</span>';
                        }

                        tr.innerHTML = '<td>' + (ai + 1) + '</td>' +
                                       '<td><span class="badge-action">' + escapeHtml(a.type || '-') + '</span>' + phaseHtml + '</td>' +
                                       '<td>' + targetHtml + '</td>' +
                                       '<td>' + valueHtml + '</td>' +
                                       '<td class="text-muted">' + escapeHtml(a.reasoning || a.description || '-') + '</td>' +
                                       '<td><span class="' + resClass + '">' + resText + '</span></td>';
                        tbody.appendChild(tr);
                    });
                    table.appendChild(tbody);
                    tableWrapper.appendChild(table);
                    actionsPanel.appendChild(tableWrapper);
                }

                // 3. Render Visuals Panel
                var visualsPanel = document.getElementById('panel-visuals');
                visualsPanel.innerHTML = '';

                // Render SSIM Baseline vs Replay comparison card if visual hashing occurred
                if (step.ssimScore !== undefined && step.ssimScore !== null) {
                    var ssimBox = document.createElement('div');
                    ssimBox.className = 'ssim-comparison-box';
                    var ssimPass = step.ssimScore >= (step.ssimMinScore || 0.99);
                    var ssimDim = step.screenshotHashDim || 128;

                    ssimBox.innerHTML = '<div class="ssim-score-header">' +
                        '<span class="badge ' + (ssimPass ? 'pill-pass' : 'pill-fail') + '">' +
                        '🖼️ SSIM Score: ' + Number(step.ssimScore).toFixed(4) + ' (Min: ' + Number(step.ssimMinScore || 0.99).toFixed(2) + ')' +
                        '</span>' +
                        '</div>' +
                        '<div class="ssim-matrices-grid">' +
                        (step.baselineMatrixPng ? 
                            '<div class="ssim-matrix-card">' +
                            '<div class="ssim-matrix-label">Recorded Baseline (' + ssimDim + 'x' + ssimDim + ')</div>' +
                            '<img src="' + step.baselineMatrixPng + '" class="ssim-matrix-img" alt="Baseline Matrix" title="Baseline SSIM Luminance Matrix (' + ssimDim + 'x' + ssimDim + ')" />' +
                            '</div>' : '') +
                        (step.replayMatrixPng ? 
                            '<div class="ssim-matrix-card">' +
                            '<div class="ssim-matrix-label">Replay Capture (' + ssimDim + 'x' + ssimDim + ')</div>' +
                            '<img src="' + step.replayMatrixPng + '" class="ssim-matrix-img" alt="Replay Matrix" title="Replay SSIM Luminance Matrix (' + ssimDim + 'x' + ssimDim + ')" />' +
                            '</div>' : '') +
                        '</div>';
                    visualsPanel.appendChild(ssimBox);
                }

                if (visuals.length === 0 && (step.ssimScore === undefined || step.ssimScore === null)) {
                    var emptyDiv = document.createElement('div');
                    emptyDiv.className = 'empty-inspector-state';
                    emptyDiv.textContent = 'No state screenshots captured during this step.';
                    visualsPanel.appendChild(emptyDiv);
                } else if (visuals.length > 0) {
                    var grid = document.createElement('div');
                    grid.className = 'screenshots-grid';
                    visuals.forEach(function(sc, si) {
                        var card = document.createElement('div');
                        card.className = 'screenshot-card';

                        var header = document.createElement('div');
                        header.className = 'screenshot-header';
                        var nameSpan = document.createElement('span');
                        nameSpan.textContent = sc.name || ('Screenshot #' + (si + 1));
                        header.appendChild(nameSpan);
                        var dims = sc.dimensions || (sc.width && sc.height ? (sc.width + 'x' + sc.height + ' px') : '');
                        if (dims) {
                            var dimBadge = document.createElement('span');
                            dimBadge.className = 'screenshot-dim-badge';
                            dimBadge.textContent = dims;
                            header.appendChild(dimBadge);
                        }
                        card.appendChild(header);

                        var src = sc.base64Data || '';
                        if (src && !src.startsWith('data:')) {
                            src = 'data:' + (sc.mediaType || 'image/png') + ';base64,' + src;
                        }
                        var img = document.createElement('img');
                        img.src = src;
                        img.className = 'screenshot-img';
                        img.title = 'Click to expand';
                        var scLabel = (sc.name || ('Screenshot #' + (si + 1))) + (dims ? ' (' + dims + ')' : '');
                        img.onclick = function() { window.openLightbox(this.src, scLabel); };
                        card.appendChild(img);

                        if (sc.width && sc.height) {
                            var metaBar = document.createElement('div');
                            metaBar.className = 'screenshot-meta-bar';
                            metaBar.innerHTML = '<span class="dim-pill">Width: <strong>' + sc.width + 'px</strong></span>' +
                                                '<span class="dim-pill">Height: <strong>' + sc.height + 'px</strong></span>';
                            card.appendChild(metaBar);
                        }
                        grid.appendChild(card);
                    });
                    visualsPanel.appendChild(grid);
                }

                // 4. Render Verification Panel
                var verifPanel = document.getElementById('panel-verification');
                verifPanel.innerHTML = '';
                if (!step.verificationResult) {
                    var emptyDiv = document.createElement('div');
                    emptyDiv.className = 'empty-inspector-state';
                    emptyDiv.textContent = 'No semantic outcome verification recorded for this step.';
                    verifPanel.appendChild(emptyDiv);
                } else {
                    var vr = step.verificationResult;
                    var vPass = vr.passed !== undefined ? vr.passed : (vr.overallVerdict ? vr.overallVerdict.passed : false);
                    var vCard = document.createElement('div');
                    vCard.className = 'verification-card';

                    var vHeader = document.createElement('div');
                    vHeader.className = 'verification-header';
                    vHeader.innerHTML = '<div class=\"verification-title\"><span>🔍 Semantic Outcome Verification</span></div>' +
                                        '<span class=\"step-status-pill ' + (vPass ? 'pill-pass' : 'pill-fail') + '\">' + (vPass ? 'VERDICT: PASSED' : 'VERDICT: FAILED') + '</span>';
                    vCard.appendChild(vHeader);

                    var ovSummary = (vr.overallVerdict && vr.overallVerdict.summary) ? vr.overallVerdict.summary : '';
                    if (ovSummary) {
                        var sumBox = document.createElement('div');
                        sumBox.className = 'verification-summary';
                        sumBox.innerHTML = '<strong>Overall Assessment:</strong> ' + escapeHtml(ovSummary);
                        vCard.appendChild(sumBox);
                    }

                    if (vr.rubrics) {
                        var rGrid = document.createElement('div');
                        rGrid.className = 'rubrics-grid';

                        var rubricsList = [
                            { name: '🎯 Intent Match Check', data: vr.rubrics.intentMatch },
                            { name: '🖼️ Visual Delta Check', data: vr.rubrics.visualDelta },
                            { name: '🛡️ Absence of Errors Check', data: vr.rubrics.absenceOfErrors }
                        ];

                        rubricsList.forEach(function(item) {
                            if (item.data) {
                                var rItemCard = document.createElement('div');
                                rItemCard.className = 'rubric-item-card';
                                var score = (item.data.score || 'UNKNOWN').toUpperCase();
                                var scoreClass = (score === 'PASS' || score === 'PASSED') ? 'pill-pass' :
                                                 (score === 'FAIL' || score === 'FAILED') ? 'pill-fail' : 'pill-pending';

                                rItemCard.innerHTML = '<div class=\"rubric-item-header\">' +
                                                      '<span class=\"rubric-name\">' + item.name + '</span>' +
                                                      '<span class=\"rubric-score ' + scoreClass + '\">' + escapeHtml(score) + '</span>' +
                                                      '</div>' +
                                                      '<div class=\"rubric-analysis\">' + escapeHtml(item.data.analysis || 'No detailed analysis provided.') + '</div>';
                                rGrid.appendChild(rItemCard);
                            }
                        });

                        vCard.appendChild(rGrid);
                    }

                    verifPanel.appendChild(vCard);
                }

                // 5. Render Reasoning & AI Notes Panel
                var reasPanel = document.getElementById('panel-reasoning');
                reasPanel.innerHTML = '';
                var notesCount = 0;

                // Extract structured notes from llmCalls if present
                if (llmCalls.length > 0) {
                    var actionCallIdx = 0;
                    llmCalls.forEach(function(call, ci) {
                        var callNum = ci + 1;
                        if (call.capability === 'JUDGE') {
                            var jTitle = '⚖️ Call #' + callNum + ' &bull; Quality Judge Evaluation <span class="badge-phase judge">JUDGE</span>';
                            var jResp = parseJsonResponse(call.responseContent);
                            var jText = (jResp && jResp.reasoning) ? jResp.reasoning : (call.responseContent || '');
                            var jCard = document.createElement('div');
                            jCard.className = 'reasoning-card';
                            jCard.innerHTML = '<div class="reasoning-title">' + jTitle + '</div>';
                            var jBody = document.createElement('div');
                            jBody.className = 'reasoning-body';
                            jBody.textContent = jText;
                            jCard.appendChild(jBody);
                            reasPanel.appendChild(jCard);
                            notesCount++;
                        } else {
                            var rText = null;
                            var rTitle = '🧠 Call #' + callNum + ' &bull; Step Intent & AI Reasoning';
                            var rBadge = '';
                            var resp = parseJsonResponse(call.responseContent);
                            if (resp) {
                                if (resp.status === 'CONTINUE') {
                                    rTitle = '🔄 Call #' + callNum + ' &bull; Multi-Stage Prelude';
                                    rBadge = ' <span class="badge-phase prelude" title="Status: CONTINUE">PRELUDE</span>';
                                } else if (step.multiStage && ci > 0) {
                                    rTitle = '🎯 Call #' + callNum + ' &bull; Continuation Execution';
                                    rBadge = ' <span class="badge-phase continuation" title="Status: SUCCESS">CONTINUATION</span>';
                                }
                                if (resp.reasoning) {
                                    rText = resp.reasoning;
                                } else if (resp.r) {
                                    rText = resp.r;
                                }
                            } else if (step.multiStage && ci > 0) {
                                rTitle = (actionCallIdx === 0)
                                    ? ('🔄 Call #' + callNum + ' &bull; Multi-Stage Prelude')
                                    : ('🎯 Call #' + callNum + ' &bull; Continuation Execution');
                                rBadge = (actionCallIdx === 0)
                                    ? ' <span class="badge-phase prelude" title="Status: CONTINUE">PRELUDE</span>'
                                    : ' <span class="badge-phase continuation" title="Status: SUCCESS">CONTINUATION</span>';
                            }
                            if (!rText && call.thinking) {
                                rText = call.thinking;
                            }
                            if (!rText && step.reasonings && step.reasonings[actionCallIdx]) {
                                rText = step.reasonings[actionCallIdx];
                            }
                            if (rText) {
                                var rCard = document.createElement('div');
                                rCard.className = 'reasoning-card';
                                rCard.innerHTML = '<div class="reasoning-title">' + rTitle + rBadge + '</div>';
                                var rBody = document.createElement('div');
                                rBody.className = 'reasoning-body';
                                rBody.textContent = rText;
                                rCard.appendChild(rBody);
                                reasPanel.appendChild(rCard);
                                notesCount++;
                            }
                            actionCallIdx++;
                        }
                    });
                }

                // If no notes were derived from llmCalls, check step.reasonings or step.reasoning
                if (notesCount === 0) {
                    if (step.reasonings && step.reasonings.length > 0) {
                        step.reasonings.forEach(function(rText, ri) {
                            var rCard = document.createElement('div');
                            rCard.className = 'reasoning-card';
                            var rBadge = '';
                            var rLabel = '🧠 Step Intent & AI Reasoning';
                            if (step.reasonings.length > 1) {
                                if (ri === 0 && step.multiStage) {
                                    rLabel = '🔄 Stage 1 &bull; Multi-Stage Prelude';
                                    rBadge = ' <span class="badge-phase prelude">PRELUDE</span>';
                                } else if (ri === step.reasonings.length - 1 && step.multiStage) {
                                    rLabel = '🎯 Stage ' + (ri + 1) + ' &bull; Continuation Execution';
                                    rBadge = ' <span class="badge-phase continuation">CONTINUATION</span>';
                                } else {
                                    rLabel = '🧠 Stage ' + (ri + 1) + ' Reasoning';
                                }
                            }
                            rCard.innerHTML = '<div class="reasoning-title">' + rLabel + rBadge + '</div>';
                            var rBody = document.createElement('div');
                            rBody.className = 'reasoning-body';
                            rBody.textContent = rText;
                            rCard.appendChild(rBody);
                            reasPanel.appendChild(rCard);
                            notesCount++;
                        });
                    } else if (step.reasoning) {
                        var rCard = document.createElement('div');
                        rCard.className = 'reasoning-card';
                        rCard.innerHTML = '<div class="reasoning-title">🧠 Step Intent & AI Reasoning:</div>';
                        var rBody = document.createElement('div');
                        rBody.className = 'reasoning-body';
                        rBody.textContent = step.reasoning;
                        rCard.appendChild(rBody);
                        reasPanel.appendChild(rCard);
                        notesCount++;
                    }
                }

                if (step.failureReason) {
                    var fCard = document.createElement('div');
                    fCard.className = step.bug ? 'reasoning-card' : 'failure-card';
                    var fTitle = step.bug ? '🐛 Expected Bug / Defect Encountered:' : '❌ Failure Reason:';
                    fCard.innerHTML = '<div class="' + (step.bug ? 'reasoning-title' : 'failure-title') + '">' + fTitle + '</div>';
                    var fBody = document.createElement('div');
                    fBody.className = step.bug ? 'reasoning-body' : 'failure-body';
                    fBody.textContent = step.failureReason;
                    fCard.appendChild(fBody);
                    reasPanel.appendChild(fCard);
                    notesCount++;
                }

                if (notesCount === 0) {
                    var emptyDiv = document.createElement('div');
                    emptyDiv.className = 'empty-inspector-state';
                    emptyDiv.textContent = 'No specific AI reasoning or error trace recorded for this step.';
                    reasPanel.appendChild(emptyDiv);
                }

                var tabNotesCountEl = document.getElementById('tabNotesCount');
                if (tabNotesCountEl) {
                    tabNotesCountEl.textContent = notesCount;
                }
            };

            // Lightbox Modal Functions
            window.openLightbox = function(src, title) {
                var overlay = document.getElementById('reportLightbox');
                var img = document.getElementById('lightboxImg');
                var titleEl = document.getElementById('lightboxTitle');
                var downloadBtn = document.getElementById('lightboxDownloadBtn');
                if (!overlay || !img) return;

                img.src = src;
                if (titleEl) {
                    titleEl.textContent = title || 'Screenshot Preview';
                }
                if (downloadBtn) {
                    downloadBtn.href = src;
                    var cleanTitle = (title ? title.replace(/[^a-zA-Z0-9_-]/g, '_') : 'screenshot');
                    downloadBtn.download = cleanTitle + '.png';
                }
                overlay.classList.add('active');
                document.body.style.overflow = 'hidden';
            };

            window.closeLightbox = function() {
                var overlay = document.getElementById('reportLightbox');
                if (overlay) {
                    overlay.classList.remove('active');
                }
                document.body.style.overflow = '';
            };

            window.handleLightboxBackdropClick = function(event) {
                if (event && (event.target.id === 'reportLightbox' || event.target.classList.contains('lightbox-body') || event.target.classList.contains('lightbox-overlay'))) {
                    window.closeLightbox();
                }
            };

            document.addEventListener('keydown', function(e) {
                if (e.key === 'Escape') {
                    window.closeLightbox();
                }
            });

            function createPromptSection(label, text, callIdx, fieldName, isCollapsible) {
                var sec = document.createElement('div');
                sec.className = 'prompt-section';

                var row = document.createElement('div');
                row.className = 'prompt-label-row';

                var labelSpan = document.createElement('span');
                labelSpan.className = 'prompt-label-title';
                labelSpan.textContent = label;
                row.appendChild(labelSpan);

                var copyBtn = document.createElement('button');
                copyBtn.className = 'btn-copy';
                copyBtn.textContent = 'Copy';
                copyBtn.onclick = function(e) {
                    if (e && e.stopPropagation) e.stopPropagation();
                    window.copyLlmField(callIdx, fieldName, copyBtn);
                };
                row.appendChild(copyBtn);

                sec.appendChild(row);

                var pre = document.createElement('pre');
                pre.className = 'prompt-text';
                pre.textContent = text;
                sec.appendChild(pre);

                if (isCollapsible) {
                    row.classList.add('clickable');
                    row.title = 'Click to toggle section';
                    row.onclick = function() {
                        sec.classList.toggle('prompt-collapsed');
                    };
                }

                return sec;
            }

            // Auto-focus on failed step if test failed, but keep inspector closed by default unless user clicks inspect
            if (steps.length > 0) {
                var firstFail = steps.findIndex(function(s) { return (s.status || '').toUpperCase() === 'FAILED'; });
                currentParentIdx = firstFail >= 0 ? firstFail : 0;
            }

            window.filterProperties = function() {
                var input = document.getElementById('propSearchInput');
                if (!input) return;
                var filter = input.value.toLowerCase().trim();
                var table = document.getElementById('propertiesTable');
                if (!table) return;
                var trs = table.getElementsByTagName('tr');
                for (var i = 1; i < trs.length; i++) {
                    var text = trs[i].textContent || trs[i].innerText;
                    trs[i].style.display = text.toLowerCase().indexOf(filter) > -1 ? '' : 'none';
                }
            };
        })();
        </script>
        """);
    }

    private static void appendStyles(final StringBuilder sb)
    {
        sb.append("""
            :root {
                --bg: #f8fafc;
                --card-bg: #ffffff;
                --card-header-bg: #f1f5f9;
                --card-hover: #f8fafc;
                --border: #e2e8f0;
                --border-subtle: #cbd5e1;
                --text: #0f172a;
                --text-muted: #64748b;
                --text-sub: #475569;
                --accent-primary: #0284c7;
                --accent-primary-light: #e0f2fe;
                --accent-success: #16a34a;
                --accent-success-light: #dcfce7;
                --accent-danger: #dc2626;
                --accent-danger-light: #fee2e2;
                --accent-warning: #d97706;
                --accent-warning-light: #fef3c7;
                --accent-purple: #7c3aed;
                --accent-purple-light: #f3e8ff;
                --font-sans: system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                --font-mono: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
            }
            * { box-sizing: border-box; margin: 0; padding: 0; }
            body {
                background-color: var(--bg);
                color: var(--text);
                font-family: var(--font-sans);
                line-height: 1.5;
                padding: 2rem 1rem;
            }
            .report-container {
                max-width: 1440px;
                margin: 0 auto;
                display: flex;
                flex-direction: column;
                gap: 1.5rem;
            }
            .report-header {
                background: var(--card-bg);
                border: 1px solid var(--border);
                border-radius: 12px;
                padding: 1.5rem 2rem;
                display: flex;
                justify-content: space-between;
                align-items: center;
                box-shadow: 0 1px 3px rgba(0,0,0,0.08), 0 1px 2px rgba(0,0,0,0.04);
            }
            .brand-title {
                display: flex;
                align-items: center;
                gap: 1rem;
            }
            .brand-icon {
                font-size: 2.2rem;
            }
            h1 {
                font-size: 1.5rem;
                font-weight: 700;
                color: var(--text);
            }
            .test-meta-sub {
                display: flex;
                flex-wrap: wrap;
                gap: 0.5rem;
                margin-top: 0.4rem;
            }
            .meta-badge {
                font-size: 0.75rem;
                background: #f1f5f9;
                color: var(--text-sub);
                padding: 0.2rem 0.6rem;
                border-radius: 6px;
                border: 1px solid var(--border);
                font-family: var(--font-mono);
            }
            .meta-badge.highlight {
                color: var(--accent-primary);
                border-color: var(--accent-primary);
                background: var(--accent-primary-light);
                font-weight: 600;
            }
            .meta-badge.tag {
                color: var(--accent-purple);
                border-color: #d8b4fe;
                background: var(--accent-purple-light);
                font-weight: 600;
            }
            .meta-badge.marker-meta-badge {
                color: #b45309;
                border-color: #fde68a;
                background: #fef3c7;
                font-weight: 600;
            }
            .status-pill {
                font-size: 1rem;
                font-weight: 800;
                padding: 0.5rem 1.4rem;
                border-radius: 9999px;
                text-transform: uppercase;
                letter-spacing: 0.05em;
            }
            .status-pass { background: var(--accent-success-light); color: var(--accent-success); border: 1px solid var(--accent-success); }
            .status-fail { background: var(--accent-danger-light); color: var(--accent-danger); border: 1px solid var(--accent-danger); }
            .status-heal { background: var(--accent-purple-light); color: var(--accent-purple); border: 1px solid rgba(124, 58, 237, 0.4); }
            .metrics-grid {
                display: grid;
                grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
                gap: 1rem;
            }
            .metric-card {
                background: var(--card-bg);
                border: 1px solid var(--border);
                border-radius: 10px;
                padding: 1.25rem;
                display: flex;
                flex-direction: column;
                gap: 0.25rem;
                box-shadow: 0 1px 3px rgba(0,0,0,0.06);
            }
            .metric-label {
                font-size: 0.8rem;
                text-transform: uppercase;
                letter-spacing: 0.05em;
                color: var(--text-muted);
                font-weight: 600;
            }
            .metric-value {
                font-size: 1.8rem;
                font-weight: 700;
                color: var(--text);
            }
            .metric-value .unit {
                font-size: 0.9rem;
                color: var(--text-muted);
                margin-left: 0.25rem;
            }
            .metric-sub {
                font-size: 0.8rem;
                color: var(--text-muted);
                margin-top: 0.25rem;
            }
            .text-accent { color: var(--accent-primary) !important; }
            .card-section {
                background: var(--card-bg);
                border: 1px solid var(--border);
                border-radius: 10px;
                padding: 1.5rem;
                box-shadow: 0 1px 3px rgba(0,0,0,0.06);
            }
            .diagnostic-box {
                border-radius: 10px;
                padding: 1.25rem;
                display: flex;
                flex-direction: column;
                gap: 0.75rem;
            }
            .failure-box {
                background: var(--accent-danger-light);
                border: 1px solid rgba(220, 38, 38, 0.3);
            }
            .warning-box {
                background: var(--accent-warning-light);
                border: 1px solid rgba(217, 119, 6, 0.3);
            }
            .box-header {
                font-size: 1rem;
                font-weight: 700;
                color: var(--accent-danger);
            }
            .warning-box .box-header { color: var(--accent-warning); }
            .failure-reason {
                font-size: 0.95rem;
                color: #991b1b;
                font-family: var(--font-mono);
            }
            .visual-rca-box {
                background: #ffffff;
                border: 1px solid rgba(220, 38, 38, 0.3);
                border-radius: 8px;
                padding: 1rem;
            }
            .rca-title {
                font-weight: 600;
                color: var(--accent-primary);
                font-size: 0.9rem;
                margin-bottom: 0.4rem;
            }
            .rca-content {
                font-size: 0.88rem;
                color: var(--text-sub);
                white-space: pre-wrap;
            }
            .stacktrace-details summary {
                cursor: pointer;
                color: var(--text-muted);
                font-size: 0.85rem;
            }
            .linter-box summary::-webkit-details-marker {
                display: none;
            }
            .linter-box summary {
                list-style: none;
                outline: none;
            }
            .linter-box[open] .linter-toggle-icon {
                transform: rotate(0deg);
            }
            .linter-box:not([open]) .linter-toggle-icon {
                transform: rotate(-90deg);
            }
            .code-block {
                background: #f1f5f9;
                border: 1px solid var(--border);
                border-radius: 6px;
                padding: 0.75rem;
                margin-top: 0.5rem;
                font-family: var(--font-mono);
                font-size: 0.8rem;
                color: #1e293b;
                overflow-x: auto;
            }
            .warning-list {
                padding-left: 1.25rem;
                font-size: 0.85rem;
                color: #92400e;
            }
            .section-title {
                font-size: 1.25rem;
                font-weight: 600;
                color: var(--text);
            }
            .section-header-row {
                display: flex;
                justify-content: space-between;
                align-items: center;
                margin-bottom: 1rem;
            }
            .btn-toggle-inspector {
                background: var(--card-bg);
                border: 1px solid var(--border);
                border-radius: 6px;
                padding: 0.4rem 0.8rem;
                font-size: 0.85rem;
                font-weight: 600;
                color: var(--accent-primary);
                cursor: pointer;
                transition: all 0.15s ease;
            }
            .btn-toggle-inspector:hover, .btn-toggle-inspector.active {
                background: var(--accent-primary-light);
                border-color: var(--accent-primary);
            }
            .steps-split-layout {
                display: grid;
                grid-template-columns: 1fr;
                gap: 0;
                align-items: start;
                transition: grid-template-columns 0.15s ease;
            }
            .steps-split-layout.inspector-open {
                grid-template-columns: 1fr 8px 520px;
            }
            @media (max-width: 1100px) {
                .steps-split-layout.inspector-open {
                    grid-template-columns: 1fr;
                }
                .split-resizer {
                    display: none !important;
                }
            }
            .split-resizer {
                display: none;
                width: 8px;
                cursor: col-resize;
                align-self: stretch;
                background: transparent;
                position: relative;
                transition: background 0.15s ease;
            }
            .split-resizer::after {
                content: "";
                position: absolute;
                top: 0;
                bottom: 0;
                left: 3px;
                width: 2px;
                background: var(--border);
                border-radius: 2px;
            }
            .split-resizer:hover::after, .split-resizer:active::after {
                background: var(--accent-primary);
                width: 4px;
                left: 2px;
            }
            .steps-split-layout.inspector-open .split-resizer {
                display: block;
            }
            .steps-master-pane {
                display: flex;
                flex-direction: column;
                gap: 0.85rem;
            }
            .step-card {
                background: var(--card-bg);
                border: 1px solid var(--border);
                border-radius: 10px;
                overflow: hidden;
                box-shadow: 0 1px 2px rgba(0,0,0,0.04);
                transition: all 0.15s ease-in-out;
            }
            .step-card:hover {
                border-color: var(--border-subtle);
                box-shadow: 0 2px 4px rgba(0,0,0,0.06);
            }
            .step-card.step-card-not-run {
                opacity: 0.65;
                transition: opacity 0.2s ease;
            }
            .step-card.step-card-not-run:hover {
                opacity: 0.95;
            }
            .sub-step-card.sub-step-card-not-run {
                opacity: 0.65;
                transition: opacity 0.2s ease;
            }
            .sub-step-card.sub-step-card-not-run:hover {
                opacity: 0.95;
            }
            .step-select-item.active {
                border-color: var(--accent-primary);
                box-shadow: 0 0 0 2px var(--accent-primary-light), 0 2px 4px rgba(0,0,0,0.06);
            }
            .step-header {
                background: #f8fafc;
                padding: 0.75rem 1.25rem;
                display: flex;
                justify-content: space-between;
                align-items: center;
                border-bottom: 1px solid var(--border);
            }
            .step-select-item.active .step-header {
                background: var(--accent-primary-light);
            }
            .step-header-left {
                display: flex;
                align-items: center;
                gap: 0.5rem;
                flex-wrap: wrap;
            }
            .step-number {
                font-weight: 700;
                color: var(--accent-primary);
                font-family: var(--font-mono);
                font-size: 0.95rem;
            }
            .step-status-pill {
                font-size: 0.72rem;
                font-weight: 700;
                padding: 0.15rem 0.5rem;
                border-radius: 4px;
                text-transform: uppercase;
            }
            .pill-pass { background: var(--accent-success-light); color: var(--accent-success); border: 1px solid rgba(22, 163, 74, 0.3); }
            .pill-heal { background: var(--accent-purple-light); color: var(--accent-purple); border: 1px solid rgba(124, 58, 237, 0.3); }
            .pill-fail { background: var(--accent-danger-light); color: var(--accent-danger); border: 1px solid rgba(220, 38, 38, 0.3); }
            .pill-skip { background: #f1f5f9; color: var(--text-muted); border: 1px solid var(--border); }
            .pill-not-run { background: #f1f5f9; color: #64748b; border: 1px solid #cbd5e1; }
            .pill-pending { background: var(--accent-warning-light); color: var(--accent-warning); border: 1px solid rgba(217, 119, 6, 0.3); }
            .badge-flag {
                font-size: 0.72rem;
                font-weight: 700;
                padding: 0.15rem 0.5rem;
                border-radius: 4px;
                text-transform: uppercase;
                background: #f1f5f9;
                color: var(--text-sub);
                border: 1px solid var(--border);
            }
            .badge-flag.bug-badge {
                background: var(--accent-warning-light);
                color: var(--accent-warning);
                border-color: rgba(217, 119, 6, 0.4);
            }
            .badge-flag.optional-badge {
                background: var(--accent-purple-light);
                color: var(--accent-purple);
                border-color: rgba(124, 58, 237, 0.4);
            }
            .badge-flag.verification-badge-pass {
                background: var(--accent-success-light);
                color: var(--accent-success);
                border-color: rgba(22, 163, 74, 0.4);
            }
            .badge-flag.verification-badge-fail {
                background: var(--accent-danger-light);
                color: var(--accent-danger);
                border-color: rgba(220, 38, 38, 0.4);
            }
            .badge-flag.continuation-badge {
                background: #e0e7ff;
                color: #4338ca;
                border-color: rgba(67, 56, 202, 0.35);
            }
            .badge-flag.scope-badge {
                background: #fdf4ff;
                color: #a21caf;
                border-color: rgba(162, 28, 175, 0.35);
                max-width: 280px;
                text-overflow: ellipsis;
                overflow: hidden;
                white-space: nowrap;
                display: inline-block;
                vertical-align: middle;
            }
            .badge-flag.pill-mode-llm {
                background: #eff6ff;
                color: #1d4ed8;
                border-color: #bfdbfe;
            }
            .badge-flag.pill-mode-replay {
                background: #f1f5f9;
                color: #475569;
                border-color: #cbd5e1;
            }
            .inspector-scope-context {
                font-size: 0.82rem;
                font-weight: 600;
                color: #a21caf;
                margin-top: 0.25rem;
            }
            .step-header-right {
                display: flex;
                align-items: center;
                gap: 0.6rem;
                font-size: 0.8rem;
                color: var(--text-muted);
                font-family: var(--font-mono);
            }
            .btn-inspect-step, .btn-inspect-substep {
                background: #ffffff;
                border: 1px solid var(--border);
                border-radius: 6px;
                padding: 0.25rem 0.6rem;
                font-size: 0.78rem;
                font-weight: 600;
                color: var(--accent-primary);
                cursor: pointer;
                transition: all 0.15s ease;
            }
            .btn-inspect-step:hover, .btn-inspect-substep:hover {
                background: var(--accent-primary-light);
                border-color: var(--accent-primary);
            }
            .step-body {
                padding: 1rem 1.25rem;
                cursor: pointer;
            }
            .step-instruction-full {
                font-weight: 600;
                font-size: 0.95rem;
                color: var(--text);
                line-height: 1.4;
                word-break: break-word;
                white-space: normal;
            }
            .step-source-meta {
                font-size: 0.78rem;
                color: var(--text-muted);
                font-family: var(--font-mono);
                margin-top: 0.4rem;
            }
            .step-card-footer {
                padding: 0.5rem 1.25rem;
                display: flex;
                flex-wrap: wrap;
                gap: 0.4rem;
                background: #ffffff;
                border-top: 1px solid var(--border);
            }
            .footer-tag {
                font-size: 0.72rem;
                background: #f1f5f9;
                color: var(--text-sub);
                padding: 0.15rem 0.45rem;
                border-radius: 4px;
                font-weight: 500;
            }
            .footer-tag.highlight {
                background: var(--accent-primary-light);
                color: var(--accent-primary);
                font-weight: 600;
            }
            .footer-tag.verif-pass {
                background: var(--accent-success-light);
                color: var(--accent-success);
                font-weight: 600;
            }
            .footer-tag.verif-fail {
                background: var(--accent-danger-light);
                color: var(--accent-danger);
                font-weight: 600;
            }
            .pill-verif-badge {
                font-size: 0.7rem;
                font-weight: 700;
                padding: 0.1rem 0.4rem;
                border-radius: 9999px;
                margin-left: 0.3rem;
                text-transform: uppercase;
            }
            .sub-steps-container {
                background: #f8fafc;
                border-top: 1px solid var(--border);
                padding: 0.75rem 1.25rem;
                display: flex;
                flex-direction: column;
                gap: 0.5rem;
            }
            .sub-steps-header {
                font-size: 0.8rem;
                font-weight: 700;
                color: var(--text-muted);
                text-transform: uppercase;
                letter-spacing: 0.05em;
            }
            .sub-step-card {
                background: #ffffff;
                border: 1px solid var(--border);
                border-radius: 6px;
                padding: 0.6rem 0.75rem;
                transition: all 0.15s ease;
                display: flex;
                flex-direction: column;
                gap: 0.4rem;
            }
            .sub-step-card.active {
                border-color: var(--accent-primary);
                background: #ffffff;
                box-shadow: 0 0 0 2px var(--accent-primary-light);
            }
            .sub-step-header {
                display: flex;
                align-items: center;
                justify-content: space-between;
                gap: 0.6rem;
                flex-wrap: wrap;
            }
            .sub-step-header-left {
                display: flex;
                align-items: center;
                gap: 0.5rem;
                flex-wrap: wrap;
                flex: 1;
            }
            .sub-step-header-right {
                display: flex;
                align-items: center;
                gap: 0.5rem;
            }
            .sub-step-number {
                font-family: var(--font-mono);
                font-weight: 700;
                font-size: 0.85rem;
                color: var(--accent-primary);
            }
            .sub-step-instruction {
                font-size: 0.88rem;
                color: var(--text);
                font-weight: 500;
                flex: 1;
                cursor: pointer;
            }
            .sub-step-duration {
                font-size: 0.75rem;
                font-family: var(--font-mono);
                color: var(--text-muted);
            }
            .sub-step-body {
                padding: 0.2rem 0;
                cursor: pointer;
            }
            .sub-step-footer {
                display: flex;
                flex-wrap: wrap;
                gap: 0.4rem;
                padding-top: 0.35rem;
                border-top: 1px solid #f1f5f9;
            }
            .steps-inspector-pane {
                display: none;
                position: sticky;
                top: 1rem;
                max-height: calc(100vh - 2rem);
                overflow-y: auto;
            }
            .steps-split-layout.inspector-open .steps-inspector-pane {
                display: block;
            }
            .inspector-card {
                background: var(--card-bg);
                border: 1px solid var(--border);
                border-radius: 12px;
                box-shadow: 0 4px 12px rgba(0,0,0,0.08);
                display: flex;
                flex-direction: column;
                overflow: hidden;
            }
            .inspector-header {
                background: #f8fafc;
                padding: 1.25rem 1.5rem;
                border-bottom: 1px solid var(--border);
                display: flex;
                flex-direction: column;
                gap: 0.4rem;
            }
            .inspector-header-top {
                display: flex;
                justify-content: space-between;
                align-items: center;
                flex-wrap: wrap;
                gap: 0.5rem;
            }
            .inspector-header-left {
                display: flex;
                align-items: center;
                gap: 0.5rem;
                flex-wrap: wrap;
            }
            .inspector-header-controls {
                display: flex;
                align-items: center;
                gap: 0.4rem;
            }
            .width-presets {
                display: flex;
                gap: 0.2rem;
            }
            .btn-preset {
                background: #ffffff;
                border: 1px solid var(--border);
                border-radius: 4px;
                padding: 0.15rem 0.4rem;
                font-size: 0.7rem;
                font-weight: 600;
                color: var(--text-sub);
                cursor: pointer;
            }
            .btn-preset:hover {
                background: var(--accent-primary-light);
                color: var(--accent-primary);
            }
            .inspector-badge {
                font-size: 0.95rem;
                font-weight: 700;
                color: var(--accent-primary);
                font-family: var(--font-mono);
            }
            .btn-close-inspector {
                background: #ffffff;
                border: 1px solid var(--border);
                border-radius: 6px;
                width: 28px;
                height: 28px;
                display: flex;
                align-items: center;
                justify-content: center;
                font-weight: 700;
                font-size: 0.9rem;
                color: var(--text-muted);
                cursor: pointer;
            }
            .btn-close-inspector:hover {
                background: var(--accent-danger-light);
                color: var(--accent-danger);
                border-color: var(--accent-danger);
            }
            .inspector-instruction {
                font-size: 1.05rem;
                font-weight: 700;
                color: var(--text);
                line-height: 1.4;
            }
            .inspector-raw-template {
                font-size: 0.8rem;
                color: var(--text-muted);
                font-family: var(--font-mono);
                background: #f1f5f9;
                padding: 0.2rem 0.5rem;
                border-radius: 4px;
                display: inline-block;
            }
            .inspector-sub-meta {
                font-size: 0.8rem;
                color: var(--text-muted);
                font-family: var(--font-mono);
            }
            .step-card-error-banner {
                background: #fef2f2;
                border: 1px solid #fecaca;
                border-left: 4px solid var(--accent-danger);
                border-radius: 6px;
                color: #991b1b;
                padding: 0.5rem 0.75rem;
                font-size: 0.82rem;
                margin-top: 0.5rem;
                word-break: break-word;
            }
            .step-card-not-run-banner {
                background: #f8fafc;
                border: 1px solid #e2e8f0;
                border-left: 4px solid #94a3b8;
                border-radius: 6px;
                color: #64748b;
                padding: 0.5rem 0.75rem;
                font-size: 0.82rem;
                margin-top: 0.5rem;
                word-break: break-word;
            }
            .inspector-error-banner {
                background: #fef2f2;
                border: 1px solid #fecaca;
                border-left: 4px solid var(--accent-danger);
                border-radius: 6px;
                color: #991b1b;
                padding: 0.6rem 0.85rem;
                font-size: 0.85rem;
                margin-top: 0.4rem;
                word-break: break-word;
            }
            .pill-error-count {
                background: var(--accent-danger);
                color: #ffffff;
                padding: 0.1rem 0.4rem;
                border-radius: 9999px;
                font-size: 0.7rem;
                font-weight: 700;
                margin-left: 0.3rem;
            }
            .inspector-tabs {
                display: flex;
                background: #f1f5f9;
                border-bottom: 1px solid var(--border);
                padding: 0.25rem 0.5rem 0;
                gap: 0.25rem;
                overflow-x: auto;
            }
            .tab-btn {
                background: transparent;
                border: none;
                border-radius: 6px 6px 0 0;
                padding: 0.6rem 0.9rem;
                font-size: 0.82rem;
                font-weight: 600;
                color: var(--text-muted);
                cursor: pointer;
                white-space: nowrap;
                transition: all 0.15s ease;
            }
            .tab-btn:hover {
                color: var(--text);
                background: rgba(255,255,255,0.5);
            }
            .tab-btn.active {
                background: var(--card-bg);
                color: var(--accent-primary);
                border-bottom: 2px solid var(--accent-primary);
            }
            .inspector-content {
                padding: 1.25rem;
                min-height: 350px;
                display: flex;
                flex-direction: column;
                gap: 1rem;
            }
            .tab-panel {
                display: none;
                flex-direction: column;
                gap: 1rem;
            }
            .tab-panel.active {
                display: flex;
            }
            .empty-inspector-state {
                text-align: center;
                padding: 3rem 1rem;
                color: var(--text-muted);
                font-size: 0.9rem;
            }
            .llm-call-card {
                border: 1px solid var(--border);
                border-radius: 8px;
                background: #f8fafc;
                overflow: hidden;
            }
            .llm-call-header {
                background: #f1f5f9;
                padding: 0.6rem 1rem;
                display: flex;
                justify-content: space-between;
                align-items: center;
                border-bottom: 1px solid var(--border);
                flex-wrap: wrap;
                gap: 0.4rem;
            }
            .llm-call-title {
                font-weight: 600;
                font-size: 0.85rem;
            }
            .llm-call-meta {
                font-size: 0.78rem;
                font-family: var(--font-mono);
                color: var(--text-muted);
            }
            .prompt-section {
                padding: 0.75rem 1rem;
                border-bottom: 1px solid var(--border);
            }
            .prompt-section:last-child {
                border-bottom: none;
            }
            .prompt-label-row {
                display: flex;
                justify-content: space-between;
                align-items: center;
                margin-bottom: 0.4rem;
                font-size: 0.78rem;
                font-weight: 600;
                color: var(--text-muted);
                text-transform: uppercase;
                letter-spacing: 0.05em;
            }
            .prompt-text {
                background: #ffffff;
                border: 1px solid var(--border);
                border-radius: 6px;
                padding: 0.75rem;
                font-family: var(--font-mono);
                font-size: 0.78rem;
                color: #1e293b;
                max-height: 260px;
                overflow-y: auto;
                white-space: pre-wrap;
                word-break: break-word;
            }
            .prompt-section.prompt-collapsed .prompt-text {
                display: none;
            }
            .prompt-section.prompt-collapsed .prompt-label-row {
                margin-bottom: 0;
            }
            .prompt-label-row.clickable {
                cursor: pointer;
                user-select: none;
            }
            .prompt-label-row.clickable:hover {
                color: var(--text);
            }
            .llm-prompts-wrapper {
                border-bottom: 1px solid var(--border);
            }
            .llm-prompts-wrapper:last-child {
                border-bottom: none;
            }
            .llm-prompts-toggle {
                background: #ffffff;
                padding: 0.45rem 1rem;
                display: flex;
                justify-content: space-between;
                align-items: center;
                cursor: pointer;
                user-select: none;
                font-size: 0.78rem;
                transition: background 0.15s ease;
                border-bottom: 1px solid transparent;
            }
            .llm-prompts-toggle:hover {
                background: #f1f5f9;
            }
            .llm-prompts-wrapper:not(.collapsed) .llm-prompts-toggle {
                border-bottom: 1px solid var(--border);
                background: #f8fafc;
            }
            .llm-prompts-toggle-title {
                display: flex;
                align-items: center;
                gap: 0.45rem;
                font-weight: 600;
                color: var(--text-sub);
            }
            .prompts-chevron {
                font-size: 0.7rem;
                color: var(--text-muted);
                display: inline-block;
                width: 0.85rem;
            }
            .prompts-toggle-label {
                color: var(--text);
                font-weight: 600;
            }
            .prompts-toggle-summary {
                font-size: 0.72rem;
                color: var(--text-muted);
                font-weight: 400;
            }
            .prompts-toggle-hint {
                font-size: 0.72rem;
                color: var(--accent-primary);
                font-weight: 500;
            }
            .llm-prompts-body {
                display: block;
                background: #f8fafc;
            }
            .llm-prompts-wrapper.collapsed .llm-prompts-body {
                display: none;
            }
            .thought-section {
                background: #faf5ff;
                border-left: 3px solid #c084fc;
            }
            .response-section {
                background: #ffffff;
            }
            .btn-copy {
                background: #ffffff;
                border: 1px solid var(--border);
                border-radius: 4px;
                padding: 0.15rem 0.45rem;
                font-size: 0.7rem;
                font-weight: 600;
                color: var(--text-sub);
                cursor: pointer;
            }
            .btn-copy:hover {
                background: #f1f5f9;
                color: var(--text);
            }
            .code-selector {
                cursor: pointer;
                background: #f1f5f9;
                padding: 0.1rem 0.3rem;
                border-radius: 4px;
            }
            .code-selector:hover {
                background: var(--accent-primary-light);
                color: var(--accent-primary);
            }
            .action-tpl-note {
                font-size: 0.72rem;
                color: var(--text-sub, #64748b);
                margin-top: 3px;
                opacity: 0.85;
            }
            .action-tpl-note code {
                font-size: 0.7rem;
                background: #f1f5f9;
                padding: 1px 4px;
                border-radius: 3px;
            }
            .action-healed-note {
                font-size: 0.72rem;
                color: var(--accent-purple, #7c3aed);
                margin-top: 3px;
                font-weight: 500;
            }
            .action-healed-note code {
                font-size: 0.7rem;
                background: var(--accent-purple-light, #f5f3ff);
                color: var(--accent-purple, #7c3aed);
                border: 1px solid rgba(124, 58, 237, 0.25);
                padding: 1px 4px;
                border-radius: 3px;
                text-decoration: line-through;
            }
            .reasoning-card {
                background: var(--accent-primary-light);
                border-left: 4px solid var(--accent-primary);
                border-radius: 0 8px 8px 0;
                padding: 1rem;
            }
            .reasoning-title {
                font-weight: 700;
                color: var(--accent-primary);
                font-size: 0.9rem;
                margin-bottom: 0.3rem;
            }
            .reasoning-body {
                font-size: 0.9rem;
                color: #0369a1;
            }
            .failure-card {
                background: var(--accent-danger-light);
                border-left: 4px solid var(--accent-danger);
                border-radius: 0 8px 8px 0;
                padding: 1rem;
            }
            .failure-title {
                font-weight: 700;
                color: var(--accent-danger);
                font-size: 0.9rem;
                margin-bottom: 0.3rem;
            }
            .failure-body {
                font-size: 0.88rem;
                color: #991b1b;
                font-family: var(--font-mono);
            }
            .verification-card {
                background: #ffffff;
                border: 1px solid var(--border);
                border-radius: 8px;
                padding: 1rem;
                box-shadow: 0 1px 3px rgba(0,0,0,0.05);
            }
            .verification-header {
                display: flex;
                align-items: center;
                justify-content: space-between;
                margin-bottom: 0.75rem;
                padding-bottom: 0.5rem;
                border-bottom: 1px solid var(--border);
                flex-wrap: wrap;
                gap: 0.5rem;
            }
            .verification-title {
                font-weight: 700;
                font-size: 0.95rem;
                color: var(--text);
                display: flex;
                align-items: center;
                gap: 0.5rem;
            }
            .verification-summary {
                font-size: 0.88rem;
                color: var(--text);
                line-height: 1.5;
                margin-bottom: 1rem;
                background: #f8fafc;
                padding: 0.75rem;
                border-radius: 6px;
                border-left: 4px solid var(--accent-primary);
            }
            .rubrics-grid {
                display: grid;
                grid-template-columns: 1fr;
                gap: 0.75rem;
            }
            .rubric-item-card {
                background: #f8fafc;
                border: 1px solid var(--border);
                border-radius: 6px;
                padding: 0.75rem;
            }
            .rubric-item-header {
                display: flex;
                align-items: center;
                justify-content: space-between;
                margin-bottom: 0.35rem;
                flex-wrap: wrap;
                gap: 0.4rem;
            }
            .rubric-name {
                font-weight: 600;
                font-size: 0.85rem;
                color: var(--text);
            }
            .rubric-score {
                font-size: 0.72rem;
                font-weight: 700;
                padding: 0.15rem 0.45rem;
                border-radius: 4px;
                text-transform: uppercase;
            }
            .rubric-analysis {
                font-size: 0.82rem;
                color: var(--text-sub);
                line-height: 1.4;
            }
            .context-badge {
                background: #f1f5f9;
                color: var(--text-sub);
                padding: 0.15rem 0.5rem;
                border-radius: 4px;
                font-size: 0.75rem;
                font-weight: 600;
                border: 1px solid var(--border);
            }
            .escalation-badge {
                background: var(--accent-warning-light);
                color: var(--accent-warning);
                padding: 0.15rem 0.5rem;
                border-radius: 4px;
                font-size: 0.75rem;
                font-weight: 700;
                border: 1px solid rgba(217, 119, 6, 0.3);
            }
            .data-table {
                width: 100%;
                border-collapse: collapse;
                font-size: 0.85rem;
                text-align: left;
            }
            .data-table th {
                background: #f8fafc;
                color: var(--text-sub);
                padding: 0.6rem 0.8rem;
                font-weight: 600;
                border-bottom: 2px solid var(--border);
            }
            .data-table td {
                padding: 0.6rem 0.8rem;
                border-bottom: 1px solid var(--border);
                color: var(--text);
            }
            .data-table tr.row-total {
                background: #f1f5f9;
                font-weight: 700;
            }
            .data-table tr:hover { background: #f8fafc; }
            .badge-action {
                background: var(--accent-primary-light);
                color: var(--accent-primary);
                padding: 0.15rem 0.45rem;
                border-radius: 4px;
                font-size: 0.75rem;
                font-weight: 600;
                font-family: var(--font-mono);
            }
            .badge-phase {
                display: inline-block;
                font-size: 0.68rem;
                font-weight: 700;
                padding: 0.1rem 0.4rem;
                border-radius: 4px;
                text-transform: uppercase;
                font-family: var(--font-mono);
                margin-left: 0.4rem;
                vertical-align: middle;
            }
            .badge-phase.prelude {
                background: #fef3c7;
                color: #92400e;
                border: 1px solid rgba(146, 64, 14, 0.3);
            }
            .badge-phase.continuation {
                background: #ecfdf5;
                color: #065f46;
                border: 1px solid rgba(6, 95, 70, 0.3);
            }
            .badge-phase.judge {
                background: #fdf2f8;
                color: #9d174d;
                border: 1px solid rgba(157, 23, 77, 0.3);
            }
            .badge-role {
                background: var(--accent-purple-light);
                color: var(--accent-purple);
                padding: 0.15rem 0.45rem;
                border-radius: 4px;
                font-size: 0.75rem;
                font-weight: 600;
                font-family: var(--font-mono);
            }
            .step-ref {
                cursor: pointer;
                color: var(--accent-primary);
                font-weight: 600;
                font-family: var(--font-mono);
            }
            .step-ref:hover { text-decoration: underline; }
            .step-ref.subcall {
                color: var(--text-sub);
                font-weight: 500;
            }
            .step-ref.subcall:hover {
                color: var(--accent-primary);
            }
            .step-tree-indicator {
                color: var(--text-muted);
                font-family: var(--font-mono);
                margin-right: 0.25rem;
                font-weight: 700;
            }
            .step-group-row td {
                padding: 0 !important;
                background: #f8fafc;
                border-top: 2px solid #cbd5e1 !important;
                border-bottom: 1px solid var(--border) !important;
            }
            .step-group-banner {
                display: flex;
                align-items: center;
                justify-content: space-between;
                padding: 0.45rem 0.85rem;
                font-size: 0.82rem;
            }
            .step-group-title {
                display: flex;
                align-items: center;
                gap: 0.6rem;
                cursor: pointer;
            }
            .step-group-title:hover .step-group-badge {
                text-decoration: underline;
                color: var(--accent-primary);
            }
            .step-group-badge {
                font-weight: 700;
                color: var(--text-primary);
                font-family: var(--font-mono);
            }
            .step-group-instruction {
                font-weight: 500;
                color: var(--text-sub);
                max-width: 620px;
                overflow: hidden;
                text-overflow: ellipsis;
                white-space: nowrap;
            }
            .step-group-meta {
                font-size: 0.75rem;
                font-family: var(--font-mono);
                color: var(--text-sub);
                font-weight: 600;
                background: rgba(255, 255, 255, 0.8);
                padding: 0.15rem 0.5rem;
                border-radius: 4px;
                border: 1px solid var(--border);
            }
            .step-cluster-even {
                background: #ffffff;
            }
            .step-cluster-odd {
                background: #fafbfc;
            }
            .badge-modality {
                display: inline-block;
                font-size: 0.68rem;
                font-weight: 700;
                padding: 0.1rem 0.35rem;
                border-radius: 4px;
                text-transform: uppercase;
                font-family: var(--font-mono);
                margin-left: 0.35rem;
                vertical-align: middle;
            }
            .badge-modality.text {
                background: #f1f5f9;
                color: #475569;
                border: 1px solid #cbd5e1;
            }
            .badge-modality.vision {
                background: #fef3c7;
                color: #92400e;
                border: 1px solid rgba(146, 64, 14, 0.3);
            }
            .stats-sub-row {
                display: flex;
                flex-wrap: wrap;
                gap: 0.75rem;
                margin-top: 1rem;
                padding-top: 1rem;
                border-top: 1px solid var(--border);
            }
            .stats-tag {
                font-size: 0.8rem;
                background: #f1f5f9;
                padding: 0.3rem 0.7rem;
                border-radius: 6px;
                border: 1px solid var(--border);
                color: var(--text-sub);
            }
            .stats-tag.level-tag {
                font-family: var(--font-mono);
                background: #f8fafc;
            }
            .table-container {
                background: var(--card-bg);
                border: 1px solid var(--border);
                border-radius: 8px;
                overflow-x: auto;
            }
            .screenshots-grid {
                display: grid;
                grid-template-columns: repeat(auto-fit, minmax(280px, 1fr));
                gap: 1rem;
            }
            .screenshot-card {
                background: var(--card-bg);
                border: 1px solid var(--border);
                border-radius: 8px;
                overflow: hidden;
                box-shadow: 0 1px 3px rgba(0,0,0,0.06);
            }
            .screenshot-header {
                background: #f8fafc;
                padding: 0.5rem 0.8rem;
                font-size: 0.8rem;
                font-weight: 600;
                color: var(--text-muted);
                border-bottom: 1px solid var(--border);
                display: flex;
                align-items: center;
                justify-content: space-between;
                gap: 0.5rem;
            }
            .screenshot-dim-badge {
                display: inline-block;
                background: #e2e8f0;
                color: #475569;
                font-size: 0.7rem;
                font-weight: 600;
                padding: 0.15rem 0.4rem;
                border-radius: 4px;
                font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
            }
            .screenshot-meta-bar {
                background: #f8fafc;
                padding: 0.4rem 0.8rem;
                font-size: 0.75rem;
                color: var(--text-muted);
                border-top: 1px solid var(--border);
                display: flex;
                align-items: center;
                gap: 0.6rem;
            }
            .dim-pill {
                display: inline-flex;
                align-items: center;
                gap: 0.25rem;
                font-size: 0.72rem;
                color: #475569;
                font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
            }
            .dim-pill strong {
                color: #0f172a;
            }
            .screenshot-img {
                width: 100%;
                height: auto;
                display: block;
                cursor: pointer;
            }
            .marker-badge {
                background: #fef3c7;
                color: #b45309;
                border-color: #fde68a;
            }
            .visual-badge {
                background: #fdf2f8;
                color: #db2777;
                border-color: #fbcfe8;
            }
            .step-card-screenshots-preview {
                display: flex;
                flex-wrap: wrap;
                gap: 0.5rem;
                margin-top: 0.6rem;
                align-items: center;
            }
            .ssim-comparison-box {
                background: #f8fafc;
                border: 1px solid var(--border);
                border-radius: 8px;
                padding: 1rem;
                margin-bottom: 1.2rem;
            }
            .ssim-score-header {
                display: flex;
                align-items: center;
                gap: 0.5rem;
                margin-bottom: 0.8rem;
            }
            .ssim-matrices-grid {
                display: flex;
                flex-wrap: wrap;
                gap: 1.5rem;
                align-items: flex-start;
            }
            .ssim-matrix-card {
                display: flex;
                flex-direction: column;
                align-items: center;
                gap: 0.4rem;
                background: #ffffff;
                padding: 0.6rem;
                border: 1px solid var(--border);
                border-radius: 6px;
            }
            .ssim-matrix-label {
                font-size: 0.75rem;
                font-weight: 600;
                color: var(--text-muted);
            }
            .ssim-matrix-img {
                width: 128px;
                height: 128px;
                image-rendering: pixelated;
                border: 1px solid var(--border);
                border-radius: 4px;
                background: #000000;
            }
            .ssim-pass {
                background: #f0fdf4 !important;
                color: #166534 !important;
                border: 1px solid #bbf7d0 !important;
            }
            .ssim-fail {
                background: #fef2f2 !important;
                color: #991b1b !important;
                border: 1px solid #fecaca !important;
            }
            .preview-thumb {
                width: 90px;
                height: 60px;
                object-fit: cover;
                border-radius: 4px;
                border: 1px solid var(--border);
                box-shadow: 0 1px 2px rgba(0,0,0,0.05);
                cursor: pointer;
                transition: transform 0.15s ease, box-shadow 0.15s ease;
            }
            .preview-thumb:hover {
                transform: scale(1.08);
                box-shadow: 0 4px 8px rgba(0,0,0,0.15);
                border-color: var(--primary);
            }
            .preview-more-badge {
                font-size: 0.75rem;
                font-weight: 600;
                color: var(--text-muted);
                background: #f1f5f9;
                padding: 0.2rem 0.5rem;
                border-radius: 4px;
                border: 1px solid var(--border);
            }
            .report-footer {
                text-align: center;
                font-size: 0.8rem;
                color: var(--text-muted);
                padding: 1.5rem 0;
                border-top: 1px solid var(--border);
                margin-top: 1rem;
            }
            .empty-state {
                background: var(--card-bg);
                border: 1px solid var(--border);
                border-radius: 8px;
                padding: 2rem;
                text-align: center;
                color: var(--text-muted);
            }
            .lightbox-overlay {
                display: none;
                position: fixed;
                top: 0;
                left: 0;
                width: 100vw;
                height: 100vh;
                background: rgba(15, 23, 42, 0.85);
                backdrop-filter: blur(8px);
                -webkit-backdrop-filter: blur(8px);
                z-index: 10000;
                align-items: center;
                justify-content: center;
                opacity: 0;
                transition: opacity 0.2s ease-in-out;
            }
            .lightbox-overlay.active {
                display: flex;
                opacity: 1;
            }
            .lightbox-dialog {
                max-width: 95vw;
                max-height: 95vh;
                display: flex;
                flex-direction: column;
                background: #0f172a;
                border: 1px solid rgba(255, 255, 255, 0.15);
                border-radius: 12px;
                overflow: hidden;
                box-shadow: 0 25px 50px -12px rgba(0, 0, 0, 0.7);
                animation: lightboxZoomIn 0.2s cubic-bezier(0.16, 1, 0.3, 1);
            }
            @keyframes lightboxZoomIn {
                from { transform: scale(0.95); opacity: 0; }
                to { transform: scale(1); opacity: 1; }
            }
            .lightbox-header {
                display: flex;
                justify-content: space-between;
                align-items: center;
                padding: 0.75rem 1.25rem;
                background: #1e293b;
                border-bottom: 1px solid rgba(255, 255, 255, 0.1);
                color: #f8fafc;
            }
            .lightbox-title {
                font-size: 0.95rem;
                font-weight: 600;
                letter-spacing: -0.01em;
                color: #f8fafc;
                overflow: hidden;
                text-overflow: ellipsis;
                white-space: nowrap;
                max-width: 70vw;
            }
            .lightbox-controls {
                display: flex;
                align-items: center;
                gap: 0.5rem;
            }
            .lightbox-btn {
                background: rgba(255, 255, 255, 0.1);
                border: 1px solid rgba(255, 255, 255, 0.2);
                color: #f8fafc;
                padding: 0.35rem 0.75rem;
                border-radius: 6px;
                font-size: 0.8rem;
                font-weight: 600;
                cursor: pointer;
                text-decoration: none;
                transition: all 0.15s;
                display: inline-flex;
                align-items: center;
                gap: 0.3rem;
            }
            .lightbox-btn:hover {
                background: rgba(255, 255, 255, 0.2);
                color: #ffffff;
            }
            .lightbox-close {
                font-size: 1.1rem;
                line-height: 1;
                padding: 0.35rem 0.65rem;
            }
            .lightbox-close:hover {
                background: #ef4444;
                border-color: #ef4444;
            }
            .lightbox-body {
                padding: 1rem;
                display: flex;
                align-items: center;
                justify-content: center;
                overflow: auto;
                max-height: calc(95vh - 55px);
                background: #020617;
            }
            .lightbox-img {
                max-width: 90vw;
                max-height: 82vh;
                object-fit: contain;
                border-radius: 6px;
                box-shadow: 0 4px 6px -1px rgba(0, 0, 0, 0.5);
            }
            .properties-section {
                margin-top: 0.5rem;
            }
            .properties-table-container {
                max-height: 480px;
                overflow-y: auto;
            }
            .prop-filter-input {
                background: var(--card-bg);
                border: 1px solid var(--border);
                border-radius: 6px;
                padding: 0.4rem 0.8rem;
                font-size: 0.85rem;
                color: var(--text);
                width: 250px;
                transition: all 0.15s ease;
            }
            .prop-filter-input:focus {
                outline: none;
                border-color: var(--accent-primary);
                box-shadow: 0 0 0 2px var(--accent-primary-light);
            }
            .prop-key {
                font-family: var(--font-mono);
                font-size: 0.85rem;
                color: var(--text);
                font-weight: 600;
                word-break: break-all;
            }
            .prop-val {
                font-family: var(--font-mono);
                font-size: 0.85rem;
                color: var(--text-sub);
                word-break: break-all;
            }
            .properties-empty {
                font-size: 0.9rem;
                color: var(--text-muted);
                font-style: italic;
                padding: 0.5rem 0;
            }
        """);
    }

    private static void renderHtmlRubricCard(final StringBuilder sb, final String title, final VisualRcaResult.RubricItem item)
    {
        if (item == null)
        {
            return;
        }
        final String score = item.score() != null ? item.score().trim().toUpperCase() : "UNKNOWN";
        final String scoreClass = switch (score)
        {
            case "ERROR_PRESENT", "MISSING", "STUCK", "OBSTRUCTED", "FAIL", "FAILED" -> "pill-fail";
            case "CLEAN", "FOUND", "PROGRESSING", "CLEAR", "PASS", "PASSED" -> "pill-pass";
            default -> "pill-pending";
        };
        sb.append("        <div class=\"rubric-item-card\">\n");
        sb.append("          <div class=\"rubric-item-header\">\n");
        sb.append("            <span class=\"rubric-name\">").append(escapeHtml(title)).append("</span>\n");
        sb.append("            <span class=\"rubric-score ").append(scoreClass).append("\">").append(escapeHtml(score)).append("</span>\n");
        sb.append("          </div>\n");
        sb.append("          <div class=\"rubric-analysis\">").append(escapeHtml(item.analysis() != null ? item.analysis() : "No detailed analysis provided.")).append("</div>\n");
        sb.append("        </div>\n");
    }

    private static String escapeHtml(final String text)
    {
        if (text == null)
        {
            return "";
        }
        return text.replace("&", "&amp;")
                   .replace("<", "&lt;")
                   .replace(">", "&gt;")
                   .replace("\"", "&quot;")
                   .replace("'", "&#39;");
    }

    /**
     * Sanitizes a JSON string payload intended to be embedded inside an HTML
     * {@code <script id="stepDataPayload" type="application/json">} element.
     * <p>
     * Under the HTML 5 specification (HTML Standard § 13.2.5.4.10 "Script data state"),
     * an HTML parser terminates a {@code <script>} element immediately upon encountering
     * the sequence {@code </script>}, even if nested within a JSON string literal.
     * Replacing {@code <} with the standard RFC 8259 JSON Unicode escape sequence
     * {@code \u003c} prevents the HTML parser from breaking out or treating embedded
     * scripts/comments as executable HTML/JS, while {@code JSON.parse()} in the browser
     * seamlessly decodes {@code \u003c} back into {@code <}.
     * </p>
     *
     * @param json the raw serialized JSON string
     * @return the safely escaped JSON string suitable for inline script embedding
     */
    static String escapeJsonScriptPayload(final String json)
    {
        if (json == null)
        {
            return "[]";
        }
        return json.replace("<", "\\u003c");
    }

    private static String escapeAttr(final String text)
    {
        if (text == null)
        {
            return "";
        }
        return text.replace("&", "&amp;")
                   .replace("\"", "&quot;")
                   .replace("'", "\\'")
                   .replace("<", "&lt;")
                   .replace(">", "&gt;")
                   .replace("\r", " ")
                   .replace("\n", " ");
    }
}
