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
package com.xceptance.aura.report.dto;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Immutable server-computed timeline view model for the Run Report Execution Timeline tab.
 * Groups executions into real thread lanes (or concurrency-packed fallback lanes), computes
 * real wall-clock offsets and durations, generates dynamic nice scale ticks, and resolves
 * collision-aware concise labels and tooltips.
 *
 * @author AI-generated: Antigravity
 * @author Xceptance GmbH 2026
 */
public final class ExecutionTimelineDto
{
    private static final long MIN_AXIS_MS = 1000L;
    private static final long NOMINAL_STEP_MS = 1000L;
    private static final int DEFAULT_TARGET_TICKS = 8;
    private static final int MIN_TRACK_WIDTH_PX = 320;
    private static final int MAX_TRACK_WIDTH_PX = 16000;
    private static final int PX_PER_LANE_BLOCK = 140;
    private static final double MIN_SSR_WIDTH_PCT = 0.5;
    private static final DateTimeFormatter START_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final long[] NICE_INTERVALS_MS = {
        100L, 200L, 500L,
        1000L, 2000L, 5000L, 10000L, 15000L, 30000L,
        60000L, 120000L, 300000L, 600000L, 900000L, 1800000L,
        3600000L, 7200000L, 14400000L, 21600000L, 43200000L, 86400000L
    };

    private static final Map<String, StatusStyle> STATUS_STYLES = Map.of(
        "PASSED", new StatusStyle("tb-pass", "Passed"),
        "SUCCEEDED_FIXED", new StatusStyle("tb-fixed", "Succeeded-Fixed"),
        "FAILED_KNOWN", new StatusStyle("tb-known-fail", "Known Fail"),
        "FAILED_UNKNOWN", new StatusStyle("tb-unknown-fail", "Fail"),
        "SKIPPED", new StatusStyle("tb-ignored", "Skipped"),
        "RUNNING", new StatusStyle("tb-running", "Running")
    );

    private static final StatusStyle DEFAULT_STATUS_STYLE = new StatusStyle("tb-ignored", "Skipped");

    private final long originMs;
    private final long totalSpanMs;
    private final long axisMaxMs;
    private final boolean syntheticTiming;
    private final boolean hasExplicitThreads;
    private final int totalExecutions;
    private final int recommendedTrackWidthPx;
    private final String totalSpanFormatted;
    private final List<TimelineTickDto> ticks;
    private final List<TimelineLaneDto> lanes;

    private ExecutionTimelineDto(
        final long originMs,
        final long totalSpanMs,
        final long axisMaxMs,
        final boolean syntheticTiming,
        final boolean hasExplicitThreads,
        final int totalExecutions,
        final int recommendedTrackWidthPx,
        final String totalSpanFormatted,
        final List<TimelineTickDto> ticks,
        final List<TimelineLaneDto> lanes)
    {
        this.originMs = originMs;
        this.totalSpanMs = totalSpanMs;
        this.axisMaxMs = axisMaxMs;
        this.syntheticTiming = syntheticTiming;
        this.hasExplicitThreads = hasExplicitThreads;
        this.totalExecutions = totalExecutions;
        this.recommendedTrackWidthPx = recommendedTrackWidthPx;
        this.totalSpanFormatted = totalSpanFormatted;
        this.ticks = List.copyOf(ticks);
        this.lanes = List.copyOf(lanes);
    }

    /**
     * Builds an {@link ExecutionTimelineDto} from a list of test executions.
     *
     * @param executions execution entries belonging to a run report
     * @return immutable timeline view model
     */
    public static ExecutionTimelineDto fromExecutions(final List<TestExecutionDto> executions)
    {
        if (executions == null || executions.isEmpty())
        {
            return empty();
        }

        final List<TestExecutionDto> valid = new ArrayList<>(executions.size());
        for (final TestExecutionDto exec : executions)
        {
            if (exec != null)
            {
                valid.add(exec);
            }
        }
        if (valid.isEmpty())
        {
            return empty();
        }

        final Map<String, Set<String>> methodClasses = collectMethodClassMap(valid);
        final List<TestExecutionDto> timed = new ArrayList<>();
        final List<TestExecutionDto> untimed = new ArrayList<>();
        for (final TestExecutionDto exec : valid)
        {
            if (exec.getTimestampMs() > 0L)
            {
                timed.add(exec);
            }
            else
            {
                untimed.add(exec);
            }
        }

        final boolean syntheticTiming = timed.isEmpty();
        final long originMs;
        long totalSpanMs;
        long untimedSpanMs = 0L;
        final List<TimedEntry> mainEntries = new ArrayList<>();
        final List<TimedEntry> untimedEntries = new ArrayList<>();

        if (!syntheticTiming)
        {
            long minTs = Long.MAX_VALUE;
            for (final TestExecutionDto exec : timed)
            {
                if (exec.getTimestampMs() < minTs)
                {
                    minTs = exec.getTimestampMs();
                }
            }
            originMs = minTs;

            long maxKnownEndOffsetMs = 0L;
            for (final TestExecutionDto exec : timed)
            {
                final long offset = exec.getTimestampMs() - originMs;
                final long end = offset + Math.max(0L, exec.getDurationMs());
                if (end > maxKnownEndOffsetMs)
                {
                    maxKnownEndOffsetMs = end;
                }
            }

            long span = 0L;
            int idx = 0;
            for (final TestExecutionDto exec : timed)
            {
                final long startOffsetMs = exec.getTimestampMs() - originMs;
                final long rawDurMs = Math.max(0L, exec.getDurationMs());
                final String statusKey = exec.getDisplayStatusKey();
                final long effDurMs = resolveEffectiveDurationMs(rawDurMs, statusKey, startOffsetMs, maxKnownEndOffsetMs);
                final long endOffsetMs = startOffsetMs + effDurMs;
                if (endOffsetMs > span)
                {
                    span = endOffsetMs;
                }
                mainEntries.add(new TimedEntry(idx++, exec, startOffsetMs, rawDurMs, effDurMs));
            }
            totalSpanMs = span;

            if (!untimed.isEmpty())
            {
                untimedSpanMs = appendSequentialEntries(untimed, untimedEntries, idx);
                if (totalSpanMs == 0L)
                {
                    totalSpanMs = untimedSpanMs;
                }
            }
        }
        else
        {
            originMs = 0L;
            totalSpanMs = appendSequentialEntries(untimed, mainEntries, 0);
        }

        final long axisMaxMs = Math.max(MIN_AXIS_MS, Math.max(totalSpanMs, untimedSpanMs));
        final boolean hasExplicitThreads = mainEntries.stream()
            .anyMatch(entry -> !safeTrim(entry.exec.getThreadName()).isEmpty());

        final List<LaneBucket> laneBuckets = packLanes(mainEntries, hasExplicitThreads);
        if (!untimedEntries.isEmpty())
        {
            final LaneBucket untimedLane = new LaneBucket("Untimed", false, true);
            for (final TimedEntry entry : untimedEntries)
            {
                untimedLane.add(entry);
            }
            laneBuckets.add(untimedLane);
        }

        final List<TimelineLaneDto> lanes = buildLaneDtos(laneBuckets, methodClasses, axisMaxMs);
        final int maxBlocksInLane = lanes.stream().mapToInt(l -> l.getBlocks().size()).max().orElse(1);
        final int recommendedWidth = Math.max(
            MIN_TRACK_WIDTH_PX,
            Math.min(MAX_TRACK_WIDTH_PX, maxBlocksInLane * PX_PER_LANE_BLOCK)
        );
        final List<TimelineTickDto> ticks = computeNiceTicks(axisMaxMs, DEFAULT_TARGET_TICKS);

        return new ExecutionTimelineDto(
            originMs,
            totalSpanMs,
            axisMaxMs,
            syntheticTiming,
            hasExplicitThreads,
            valid.size(),
            recommendedWidth,
            formatTotalSpan(totalSpanMs),
            ticks,
            lanes
        );
    }

    private static ExecutionTimelineDto empty()
    {
        return new ExecutionTimelineDto(0L, 0L, 0L, false, false, 0, MIN_TRACK_WIDTH_PX, "0s", List.of(), List.of());
    }

    private static long resolveEffectiveDurationMs(
        final long rawDurationMs,
        final String statusKey,
        final long startOffsetMs,
        final long maxKnownEndOffsetMs)
    {
        if (rawDurationMs > 0L)
        {
            return rawDurationMs;
        }
        if ("RUNNING".equals(statusKey))
        {
            return Math.max(NOMINAL_STEP_MS, Math.max(0L, maxKnownEndOffsetMs - startOffsetMs));
        }
        return 0L;
    }

    private static long appendSequentialEntries(
        final List<TestExecutionDto> source,
        final List<TimedEntry> target,
        final int startIndex)
    {
        final boolean allZeroDuration = source.stream().allMatch(e -> e.getDurationMs() <= 0L);
        long cursorMs = 0L;
        int idx = startIndex;
        for (final TestExecutionDto exec : source)
        {
            final long rawDurMs = Math.max(0L, exec.getDurationMs());
            final long effDurMs = allZeroDuration ? NOMINAL_STEP_MS : rawDurMs;
            target.add(new TimedEntry(idx++, exec, cursorMs, rawDurMs, effDurMs));
            cursorMs += effDurMs;
        }
        return cursorMs;
    }

    private static List<LaneBucket> packLanes(final List<TimedEntry> entries, final boolean hasExplicitThreads)
    {
        final List<TimedEntry> sorted = new ArrayList<>(entries);
        sorted.sort(
            Comparator.comparingLong((TimedEntry e) -> e.startOffsetMs)
                .thenComparing(Comparator.comparingLong((TimedEntry e) -> e.effectiveDurationMs).reversed())
                .thenComparing(Comparator.comparingLong((TimedEntry e) -> e.rawDurationMs).reversed())
                .thenComparing(e -> safeTrim(e.exec.getId()))
                .thenComparingInt(e -> e.inputOrder)
        );

        if (!hasExplicitThreads)
        {
            return packEntriesGreedily(sorted, "Lane", false);
        }

        final Map<String, List<TimedEntry>> byThread = new LinkedHashMap<>();
        final List<TimedEntry> unassigned = new ArrayList<>();
        for (final TimedEntry entry : sorted)
        {
            final String threadName = safeTrim(entry.exec.getThreadName());
            if (!threadName.isEmpty())
            {
                byThread.computeIfAbsent(threadName, k -> new ArrayList<>()).add(entry);
            }
            else
            {
                unassigned.add(entry);
            }
        }

        final List<LaneBucket> result = new ArrayList<>();
        for (final Map.Entry<String, List<TimedEntry>> threadGroup : byThread.entrySet())
        {
            result.addAll(packThreadGroup(threadGroup.getKey(), threadGroup.getValue()));
        }
        if (!unassigned.isEmpty())
        {
            result.addAll(packEntriesGreedily(unassigned, "Lane", false));
        }
        return result;
    }

    private static List<LaneBucket> packThreadGroup(final String threadName, final List<TimedEntry> entries)
    {
        final List<LaneBucket> subLanes = new ArrayList<>();
        for (final TimedEntry entry : entries)
        {
            LaneBucket target = findAvailableLane(subLanes, entry.startOffsetMs);
            if (target == null)
            {
                final String label = subLanes.isEmpty() ? threadName : threadName + " (" + (subLanes.size() + 1) + ")";
                target = new LaneBucket(label, true, false);
                subLanes.add(target);
            }
            target.add(entry);
        }
        return subLanes;
    }

    private static List<LaneBucket> packEntriesGreedily(
        final List<TimedEntry> entries,
        final String labelPrefix,
        final boolean explicitThread)
    {
        final List<LaneBucket> lanes = new ArrayList<>();
        for (final TimedEntry entry : entries)
        {
            LaneBucket target = findAvailableLane(lanes, entry.startOffsetMs);
            if (target == null)
            {
                target = new LaneBucket(labelPrefix + " " + (lanes.size() + 1), explicitThread, false);
                lanes.add(target);
            }
            target.add(entry);
        }
        return lanes;
    }

    private static LaneBucket findAvailableLane(final List<LaneBucket> lanes, final long startOffsetMs)
    {
        for (final LaneBucket lane : lanes)
        {
            if (lane.endOffsetMs <= startOffsetMs)
            {
                return lane;
            }
        }
        return null;
    }

    private static List<TimelineLaneDto> buildLaneDtos(
        final List<LaneBucket> buckets,
        final Map<String, Set<String>> methodClasses,
        final long axisMaxMs)
    {
        final List<TimelineLaneDto> lanes = new ArrayList<>(buckets.size());
        for (int i = 0; i < buckets.size(); i++)
        {
            final LaneBucket bucket = buckets.get(i);
            final List<TimelineBlockDto> blocks = new ArrayList<>(bucket.entries.size());
            for (final TimedEntry entry : bucket.entries)
            {
                blocks.add(toBlockDto(entry, bucket.label, methodClasses, axisMaxMs));
            }
            lanes.add(new TimelineLaneDto(i + 1, bucket.label, bucket.explicitThread, bucket.untimedLane, blocks));
        }
        return lanes;
    }

    private static TimelineBlockDto toBlockDto(
        final TimedEntry entry,
        final String laneLabel,
        final Map<String, Set<String>> methodClasses,
        final long axisMaxMs)
    {
        final TestExecutionDto exec = entry.exec;
        final String simpleClass = safeTrim(exec.getSimpleClassName());
        final String method = safeTrim(exec.getTestMethod());
        final String title = safeTrim(exec.getTitle());
        final String displayLabel = buildConciseLabel(simpleClass, method, title, methodClasses);

        final String statusKey = exec.getDisplayStatusKey();
        final StatusStyle style = STATUS_STYLES.getOrDefault(statusKey, DEFAULT_STATUS_STYLE);
        final String compactDur = "RUNNING".equals(statusKey) && entry.rawDurationMs <= 0L
            ? "running"
            : formatCompactDuration(entry.rawDurationMs);

        final double leftPct = clamp((entry.startOffsetMs * 100.0) / axisMaxMs, 0.0, 100.0);
        final double rawWidthPct = (entry.effectiveDurationMs * 100.0) / axisMaxMs;
        final double widthPct = Math.max(MIN_SSR_WIDTH_PCT, Math.min(100.0 - leftPct, rawWidthPct));

        final String startTimeFormatted = resolveStartTimeFormatted(exec);
        final String durationFormatted = "RUNNING".equals(statusKey) && entry.rawDurationMs <= 0L
            ? "Running"
            : safeTrim(exec.getDurationFormatted());
        final String failureSnippet = safeTrim(exec.getFailureSnippet());
        final String bugsCsv = (exec.getBugs() != null && !exec.getBugs().isEmpty())
            ? String.join(",", exec.getBugs())
            : "NONE";

        final String tooltipText = buildPlainTooltip(
            exec,
            displayLabel,
            style.label,
            startTimeFormatted,
            entry.startOffsetMs,
            durationFormatted,
            laneLabel,
            failureSnippet
        );

        return new TimelineBlockDto(
            safeTrim(exec.getId()),
            safeTrim(exec.getTestClass()),
            simpleClass,
            method,
            title,
            displayLabel,
            compactDur,
            safeTrim(exec.getStatus()),
            statusKey,
            style.label,
            style.cssClass,
            exec.isHealed(),
            exec.isFlaky(),
            bugsCsv,
            safeTrim(exec.getBrowser()),
            safeTrim(exec.getLocation()),
            safeTrim(exec.getDisplayMode()),
            laneLabel,
            failureSnippet,
            exec.getTimestampMs(),
            entry.startOffsetMs,
            entry.rawDurationMs,
            entry.effectiveDurationMs,
            entry.startOffsetMs + entry.effectiveDurationMs,
            startTimeFormatted,
            durationFormatted,
            leftPct,
            widthPct,
            String.format(Locale.US, "%.4f", leftPct),
            String.format(Locale.US, "%.4f", widthPct),
            tooltipText
        );
    }

    private static Map<String, Set<String>> collectMethodClassMap(final List<TestExecutionDto> executions)
    {
        final Map<String, Set<String>> map = new HashMap<>();
        for (final TestExecutionDto exec : executions)
        {
            final String method = safeTrim(exec.getTestMethod());
            if (!method.isEmpty())
            {
                map.computeIfAbsent(method, k -> new HashSet<>()).add(safeTrim(exec.getSimpleClassName()));
            }
        }
        return map;
    }

    private static String buildConciseLabel(
        final String simpleClass,
        final String method,
        final String title,
        final Map<String, Set<String>> methodClasses)
    {
        final boolean meaningfulTitle = !title.isEmpty() && !"default".equalsIgnoreCase(title);
        final boolean descriptiveMethod = !method.isEmpty()
            && !"executeYamlTest".equalsIgnoreCase(method)
            && !"executeTest".equalsIgnoreCase(method);
        if (descriptiveMethod)
        {
            final boolean collides = methodClasses.getOrDefault(method, Set.of()).size() > 1;
            final String base = (collides && !simpleClass.isEmpty()) ? (simpleClass + "." + method) : method;
            if (meaningfulTitle && !title.equalsIgnoreCase(method))
            {
                return base + " [" + title + "]";
            }
            return base;
        }
        if (meaningfulTitle)
        {
            if (!simpleClass.isEmpty() && !title.contains(simpleClass))
            {
                return simpleClass + " [" + title + "]";
            }
            return title;
        }
        return !simpleClass.isEmpty() ? simpleClass : "Execution";
    }

    private static String resolveStartTimeFormatted(final TestExecutionDto exec)
    {
        final long ts = exec.getTimestampMs();
        if (ts > 0L)
        {
            final LocalDateTime ldt = LocalDateTime.ofInstant(Instant.ofEpochMilli(ts), ZoneId.systemDefault());
            return ldt.format(START_TIME_FORMATTER);
        }
        return safeTrim(exec.getFormattedTime());
    }

    private static String buildPlainTooltip(
        final TestExecutionDto exec,
        final String displayLabel,
        final String statusLabel,
        final String startTimeFormatted,
        final long startOffsetMs,
        final String durationFormatted,
        final String laneLabel,
        final String failureSnippet)
    {
        final StringBuilder sb = new StringBuilder();
        final String fqcn = safeTrim(exec.getTestClass());
        final String method = safeTrim(exec.getTestMethod());
        final String title = safeTrim(exec.getTitle());

        sb.append(displayLabel).append(" (").append(statusLabel).append(")\n");
        if (!fqcn.isEmpty())
        {
            sb.append("Test: ").append(fqcn);
            if (!method.isEmpty())
            {
                sb.append(" :: ").append(method);
            }
            sb.append('\n');
        }
        if (!title.isEmpty())
        {
            sb.append("Dataset: ").append(title).append('\n');
        }
        if (!startTimeFormatted.isEmpty())
        {
            sb.append("Start: ").append(startTimeFormatted)
                .append(" (+").append(formatTickLabel(startOffsetMs)).append(")\n");
        }
        else
        {
            sb.append("Offset: +").append(formatTickLabel(startOffsetMs)).append('\n');
        }
        sb.append("Duration: ").append(durationFormatted.isEmpty() ? "0 ms" : durationFormatted).append('\n');
        sb.append("Lane: ").append(laneLabel)
            .append(" | ").append(safeTrim(exec.getBrowser()))
            .append(" | ").append(safeTrim(exec.getLocation()));
        if (!failureSnippet.isEmpty())
        {
            sb.append("\nFailure: ").append(failureSnippet);
        }
        return sb.toString();
    }

    /**
     * Computes clean, human-readable tick marks across {@code 0..axisMaxMs}.
     *
     * @param axisMaxMs total axis span in milliseconds
     * @param targetTickCount approximate maximum number of intervals
     * @return ordered list of scale ticks
     */
    public static List<TimelineTickDto> computeNiceTicks(final long axisMaxMs, final int targetTickCount)
    {
        final long effectiveMax = Math.max(MIN_AXIS_MS, axisMaxMs);
        final int effectiveTarget = Math.max(2, targetTickCount);
        final long stepMs = selectNiceIntervalMs(effectiveMax, effectiveTarget);

        final List<TimelineTickDto> ticks = new ArrayList<>();
        for (long offset = 0L; offset <= effectiveMax; offset += stepMs)
        {
            final double pct = Math.min(100.0, (offset * 100.0) / effectiveMax);
            ticks.add(new TimelineTickDto(offset, pct, formatTickLabel(offset)));
        }
        return ticks;
    }

    private static long selectNiceIntervalMs(final long axisMaxMs, final int targetTickCount)
    {
        for (final long candidate : NICE_INTERVALS_MS)
        {
            if ((axisMaxMs / candidate) <= targetTickCount)
            {
                return candidate;
            }
        }
        long step = NICE_INTERVALS_MS[NICE_INTERVALS_MS.length - 1];
        while ((axisMaxMs / step) > targetTickCount)
        {
            step *= 2L;
        }
        return step;
    }

    /**
     * Formats a timeline offset or tick interval concisely (e.g. {@code 0s}, {@code 200ms}, {@code 10s}, {@code 1m 30s}, {@code 2h}).
     *
     * @param ms offset in milliseconds
     * @return formatted label
     */
    public static String formatTickLabel(final long ms)
    {
        if (ms <= 0L)
        {
            return "0s";
        }
        if (ms < 1000L)
        {
            return ms + "ms";
        }
        if (ms < 60000L)
        {
            if (ms % 1000L == 0L)
            {
                return (ms / 1000L) + "s";
            }
            if (ms % 100L == 0L)
            {
                return String.format(Locale.US, "%.1fs", ms / 1000.0);
            }
            return String.format(Locale.US, "%.2fs", ms / 1000.0);
        }
        final long totalSec = Math.round(ms / 1000.0);
        if (totalSec < 3600L)
        {
            final long mins = totalSec / 60L;
            final long secs = totalSec % 60L;
            return secs == 0L ? mins + "m" : mins + "m " + secs + "s";
        }
        final long hrs = totalSec / 3600L;
        final long mins = (totalSec % 3600L) / 60L;
        final long secs = totalSec % 60L;
        if (mins == 0L && secs == 0L)
        {
            return hrs + "h";
        }
        if (secs == 0L)
        {
            return hrs + "h " + mins + "m";
        }
        return hrs + "h " + mins + "m " + secs + "s";
    }

    private static String formatTotalSpan(final long ms)
    {
        if (ms <= 0L)
        {
            return "0s";
        }
        if (ms < 1000L)
        {
            return ms + " ms";
        }
        if (ms < 60000L)
        {
            return String.format(Locale.US, "%.1f s", ms / 1000.0);
        }
        final long totalSec = Math.round(ms / 1000.0);
        if (totalSec < 3600L)
        {
            return (totalSec / 60L) + "m " + String.format(Locale.US, "%02ds", totalSec % 60L);
        }
        final long hrs = totalSec / 3600L;
        final long mins = (totalSec % 3600L) / 60L;
        final long secs = totalSec % 60L;
        if (secs == 0L)
        {
            return hrs + "h " + String.format(Locale.US, "%02dm", mins);
        }
        return hrs + "h " + String.format(Locale.US, "%02dm %02ds", mins, secs);
    }

    private static String formatCompactDuration(final long ms)
    {
        if (ms <= 0L)
        {
            return "0ms";
        }
        if (ms < 1000L)
        {
            return ms + "ms";
        }
        if (ms < 60000L)
        {
            return String.format(Locale.US, "%.1fs", ms / 1000.0);
        }
        final long totalSec = Math.round(ms / 1000.0);
        if (totalSec < 3600L)
        {
            return (totalSec / 60L) + "m " + (totalSec % 60L) + "s";
        }
        return (totalSec / 3600L) + "h " + ((totalSec % 3600L) / 60L) + "m";
    }

    private static double clamp(final double value, final double min, final double max)
    {
        return Math.max(min, Math.min(max, value));
    }

    private static String safeTrim(final String value)
    {
        return value != null ? value.trim() : "";
    }

    public long getOriginMs()
    {
        return originMs;
    }

    public long getTotalSpanMs()
    {
        return totalSpanMs;
    }

    public long getAxisMaxMs()
    {
        return axisMaxMs;
    }

    public boolean isSyntheticTiming()
    {
        return syntheticTiming;
    }

    public boolean isHasExplicitThreads()
    {
        return hasExplicitThreads;
    }

    public int getTotalExecutions()
    {
        return totalExecutions;
    }

    public int getRecommendedTrackWidthPx()
    {
        return recommendedTrackWidthPx;
    }

    public String getTotalSpanFormatted()
    {
        return totalSpanFormatted;
    }

    public List<TimelineTickDto> getTicks()
    {
        return ticks;
    }

    public List<TimelineLaneDto> getLanes()
    {
        return lanes;
    }

    public boolean isEmpty()
    {
        return totalExecutions == 0;
    }

    private record StatusStyle(String cssClass, String label)
    {
    }

    private record TimedEntry(
        int inputOrder,
        TestExecutionDto exec,
        long startOffsetMs,
        long rawDurationMs,
        long effectiveDurationMs)
    {
    }

    private static final class LaneBucket
    {
        private final String label;
        private final boolean explicitThread;
        private final boolean untimedLane;
        private final List<TimedEntry> entries = new ArrayList<>();
        private long endOffsetMs = 0L;

        private LaneBucket(final String label, final boolean explicitThread, final boolean untimedLane)
        {
            this.label = label;
            this.explicitThread = explicitThread;
            this.untimedLane = untimedLane;
        }

        private void add(final TimedEntry entry)
        {
            this.entries.add(entry);
            final long end = entry.startOffsetMs + entry.effectiveDurationMs;
            if (end > this.endOffsetMs)
            {
                this.endOffsetMs = end;
            }
        }
    }

    /**
     * Immutable representation of a time-scale tick along the timeline header.
     */
    public static final class TimelineTickDto
    {
        private final long offsetMs;
        private final double positionPct;
        private final String positionPctFormatted;
        private final String label;

        private TimelineTickDto(final long offsetMs, final double positionPct, final String label)
        {
            this.offsetMs = offsetMs;
            this.positionPct = positionPct;
            this.positionPctFormatted = String.format(Locale.US, "%.4f", positionPct);
            this.label = label;
        }

        public long getOffsetMs()
        {
            return offsetMs;
        }

        public double getPositionPct()
        {
            return positionPct;
        }

        public String getPositionPctFormatted()
        {
            return positionPctFormatted;
        }

        public String getLabel()
        {
            return label;
        }
    }

    /**
     * Immutable representation of a single horizontal lane/thread row in the timeline.
     */
    public static final class TimelineLaneDto
    {
        private final int laneIndex;
        private final String label;
        private final boolean explicitThread;
        private final boolean untimedLane;
        private final List<TimelineBlockDto> blocks;

        private TimelineLaneDto(
            final int laneIndex,
            final String label,
            final boolean explicitThread,
            final boolean untimedLane,
            final List<TimelineBlockDto> blocks)
        {
            this.laneIndex = laneIndex;
            this.label = label;
            this.explicitThread = explicitThread;
            this.untimedLane = untimedLane;
            this.blocks = List.copyOf(blocks);
        }

        public int getLaneIndex()
        {
            return laneIndex;
        }

        public String getLabel()
        {
            return label;
        }

        public boolean isExplicitThread()
        {
            return explicitThread;
        }

        public boolean isUntimedLane()
        {
            return untimedLane;
        }

        public List<TimelineBlockDto> getBlocks()
        {
            return blocks;
        }
    }

    /**
     * Immutable representation of a single test execution block rendered on a timeline lane.
     */
    public static final class TimelineBlockDto
    {
        private final String executionId;
        private final String testClass;
        private final String simpleClassName;
        private final String testMethod;
        private final String datasetTitle;
        private final String displayLabel;
        private final String compactDuration;
        private final String rawStatus;
        private final String displayStatusKey;
        private final String statusLabel;
        private final String statusCssClass;
        private final boolean healed;
        private final boolean flaky;
        private final String bugsCsv;
        private final String browser;
        private final String location;
        private final String displayMode;
        private final String laneLabel;
        private final String failureSnippet;
        private final long timestampMs;
        private final long startOffsetMs;
        private final long durationMs;
        private final long effectiveDurationMs;
        private final long endOffsetMs;
        private final String startTimeFormatted;
        private final String durationFormatted;
        private final double leftPct;
        private final double widthPct;
        private final String leftPctFormatted;
        private final String widthPctFormatted;
        private final String tooltipText;

        private TimelineBlockDto(
            final String executionId,
            final String testClass,
            final String simpleClassName,
            final String testMethod,
            final String datasetTitle,
            final String displayLabel,
            final String compactDuration,
            final String rawStatus,
            final String displayStatusKey,
            final String statusLabel,
            final String statusCssClass,
            final boolean healed,
            final boolean flaky,
            final String bugsCsv,
            final String browser,
            final String location,
            final String displayMode,
            final String laneLabel,
            final String failureSnippet,
            final long timestampMs,
            final long startOffsetMs,
            final long durationMs,
            final long effectiveDurationMs,
            final long endOffsetMs,
            final String startTimeFormatted,
            final String durationFormatted,
            final double leftPct,
            final double widthPct,
            final String leftPctFormatted,
            final String widthPctFormatted,
            final String tooltipText)
        {
            this.executionId = executionId;
            this.testClass = testClass;
            this.simpleClassName = simpleClassName;
            this.testMethod = testMethod;
            this.datasetTitle = datasetTitle;
            this.displayLabel = displayLabel;
            this.compactDuration = compactDuration;
            this.rawStatus = rawStatus;
            this.displayStatusKey = displayStatusKey;
            this.statusLabel = statusLabel;
            this.statusCssClass = statusCssClass;
            this.healed = healed;
            this.flaky = flaky;
            this.bugsCsv = bugsCsv;
            this.browser = browser;
            this.location = location;
            this.displayMode = displayMode;
            this.laneLabel = laneLabel;
            this.failureSnippet = failureSnippet;
            this.timestampMs = timestampMs;
            this.startOffsetMs = startOffsetMs;
            this.durationMs = durationMs;
            this.effectiveDurationMs = effectiveDurationMs;
            this.endOffsetMs = endOffsetMs;
            this.startTimeFormatted = startTimeFormatted;
            this.durationFormatted = durationFormatted;
            this.leftPct = leftPct;
            this.widthPct = widthPct;
            this.leftPctFormatted = leftPctFormatted;
            this.widthPctFormatted = widthPctFormatted;
            this.tooltipText = tooltipText;
        }

        public String getExecutionId()
        {
            return executionId;
        }

        public String getTestClass()
        {
            return testClass;
        }

        public String getSimpleClassName()
        {
            return simpleClassName;
        }

        public String getTestMethod()
        {
            return testMethod;
        }

        public String getDatasetTitle()
        {
            return datasetTitle;
        }

        public String getDisplayLabel()
        {
            return displayLabel;
        }

        public String getCompactDuration()
        {
            return compactDuration;
        }

        public String getRawStatus()
        {
            return rawStatus;
        }

        public String getDisplayStatusKey()
        {
            return displayStatusKey;
        }

        public String getStatusLabel()
        {
            return statusLabel;
        }

        public String getStatusCssClass()
        {
            return statusCssClass;
        }

        public boolean isHealed()
        {
            return healed;
        }

        public boolean isFlaky()
        {
            return flaky;
        }

        public String getBugsCsv()
        {
            return bugsCsv;
        }

        public String getBrowser()
        {
            return browser;
        }

        public String getLocation()
        {
            return location;
        }

        public String getDisplayMode()
        {
            return displayMode;
        }

        public String getLaneLabel()
        {
            return laneLabel;
        }

        public String getFailureSnippet()
        {
            return failureSnippet;
        }

        public long getTimestampMs()
        {
            return timestampMs;
        }

        public long getStartOffsetMs()
        {
            return startOffsetMs;
        }

        public long getDurationMs()
        {
            return durationMs;
        }

        public long getEffectiveDurationMs()
        {
            return effectiveDurationMs;
        }

        public long getEndOffsetMs()
        {
            return endOffsetMs;
        }

        public String getStartTimeFormatted()
        {
            return startTimeFormatted;
        }

        public String getDurationFormatted()
        {
            return durationFormatted;
        }

        public double getLeftPct()
        {
            return leftPct;
        }

        public double getWidthPct()
        {
            return widthPct;
        }

        public String getLeftPctFormatted()
        {
            return leftPctFormatted;
        }

        public String getWidthPctFormatted()
        {
            return widthPctFormatted;
        }

        public String getTooltipText()
        {
            return tooltipText;
        }
    }
}
