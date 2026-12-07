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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xceptance.aura.report.dto.ExecutionTimelineDto.TimelineBlockDto;
import com.xceptance.aura.report.dto.ExecutionTimelineDto.TimelineLaneDto;
import com.xceptance.aura.report.dto.ExecutionTimelineDto.TimelineTickDto;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link ExecutionTimelineDto} timeline packing, labeling, status mapping,
 * dynamic ticks, edge-case fallbacks, and {@link RunReportDto#getExecutionTimeline()}.
 *
 * @author AI-generated: Antigravity
 * @author Xceptance GmbH 2026
 */
public final class ExecutionTimelineDtoTest
{
    private static TestExecutionDto exec(
        final String id,
        final String testClass,
        final String testMethod,
        final String title,
        final String status,
        final long timestampMs,
        final long durationMs,
        final String threadName,
        final List<String> bugs)
    {
        final TestExecutionDto dto = new TestExecutionDto(
            id,
            "run-1",
            testClass,
            testMethod,
            title,
            testClass,
            "",
            "",
            status,
            "Java",
            "US",
            "en_US",
            "Chrome",
            "NONE",
            bugs != null ? bugs : new ArrayList<>(),
            null,
            "Default",
            new ArrayList<>(),
            Map.of(),
            Map.of(),
            null,
            null,
            id,
            title,
            "RECORDING",
            "RECORDING",
            null,
            null,
            null,
            timestampMs,
            5,
            "failed-unknown".equals(status) || "failed-known".equals(status) ? 1 : 0,
            durationMs,
            durationMs + " ms",
            0,
            0L,
            0.0,
            "failed-unknown".equals(status) ? "Element missing" : "",
            "",
            "",
            "",
            null,
            null,
            "",
            false,
            null,
            null,
            Collections.emptyMap(),
            null
        );
        if (threadName != null)
        {
            dto.setThreadName(threadName);
        }
        return dto;
    }

    @Test
    public void testEmptyAndNullExecutions()
    {
        final ExecutionTimelineDto fromNull = ExecutionTimelineDto.fromExecutions(null);
        Assertions.assertTrue(fromNull.isEmpty());
        Assertions.assertEquals(0, fromNull.getTotalExecutions());
        Assertions.assertTrue(fromNull.getLanes().isEmpty());
        Assertions.assertTrue(fromNull.getTicks().isEmpty());

        final ExecutionTimelineDto fromEmpty = ExecutionTimelineDto.fromExecutions(List.of());
        Assertions.assertTrue(fromEmpty.isEmpty());
        Assertions.assertEquals(0L, fromEmpty.getTotalSpanMs());
    }

    @Test
    public void testSequentialMultiExecutionTimelineOverTwelveItems()
    {
        final long baseTs = 1_790_000_000_000L;
        final List<TestExecutionDto> execs = new ArrayList<>();
        for (int i = 0; i < 12; i++)
        {
            execs.add(exec(
                "exec-" + i,
                "com.xceptance.neodymium.tests.CheckoutFlowTest",
                "testStep" + i,
                "Dataset-" + i,
                "passed-clean",
                baseTs + (i * 2000L),
                1500L,
                null,
                List.of()
            ));
        }

        final ExecutionTimelineDto timeline = ExecutionTimelineDto.fromExecutions(execs);

        Assertions.assertFalse(timeline.isEmpty());
        Assertions.assertFalse(timeline.isSyntheticTiming());
        Assertions.assertFalse(timeline.isHasExplicitThreads());
        Assertions.assertEquals(12, timeline.getTotalExecutions());
        Assertions.assertEquals(baseTs, timeline.getOriginMs());
        Assertions.assertEquals(23500L, timeline.getTotalSpanMs());
        Assertions.assertEquals(1, timeline.getLanes().size(), "Non-overlapping sequential tests belong in 1 lane");
        Assertions.assertEquals("Lane 1", timeline.getLanes().get(0).getLabel());
        Assertions.assertEquals(12, timeline.getLanes().get(0).getBlocks().size());
        Assertions.assertTrue(timeline.getRecommendedTrackWidthPx() >= 12 * 140,
            "Many blocks in one lane must recommend scrollable track width");

        final TimelineBlockDto last = timeline.getLanes().get(0).getBlocks().get(11);
        Assertions.assertEquals(22000L, last.getStartOffsetMs());
        Assertions.assertEquals(23500L, last.getEndOffsetMs());
        Assertions.assertTrue(last.getLeftPct() > 90.0 && last.getLeftPct() < 100.0);
    }

    @Test
    public void testTotalSpanUsesMaxEndOffsetEvenWhenEarlierTestOutlastsLaterTest()
    {
        final long baseTs = 1_790_000_000_000L;
        final TestExecutionDto longEarly = exec(
            "exec-long",
            "com.example.LongTest",
            "testLong",
            "default",
            "passed-clean",
            baseTs,
            30_000L,
            null,
            List.of()
        );
        final TestExecutionDto shortLate = exec(
            "exec-short",
            "com.example.ShortTest",
            "testShort",
            "default",
            "passed-clean",
            baseTs + 5_000L,
            2_000L,
            null,
            List.of()
        );

        final ExecutionTimelineDto timeline = ExecutionTimelineDto.fromExecutions(List.of(longEarly, shortLate));

        Assertions.assertEquals(30_000L, timeline.getTotalSpanMs(),
            "Timeline span must reflect max(startOffset + duration), not latestStart + latestDuration");
        Assertions.assertEquals(2, timeline.getLanes().size(),
            "Overlapping executions without explicit threads must split into separate concurrency lanes");
    }

    @Test
    public void testParallelGreedyLanePackingAndReuse()
    {
        final long baseTs = 1_790_000_000_000L;
        // A: [0..5s], B: [1s..4s], C: [4.5s..7s] -> C should reuse Lane 2 (B finished at 4s)
        final TestExecutionDto a = exec("e1", "com.example.A", "testA", "default", "passed-clean", baseTs, 5000L, null, List.of());
        final TestExecutionDto b = exec("e2", "com.example.B", "testB", "default", "passed-clean", baseTs + 1000L, 3000L, null, List.of());
        final TestExecutionDto c = exec("e3", "com.example.C", "testC", "default", "passed-clean", baseTs + 4500L, 2500L, null, List.of());

        final ExecutionTimelineDto timeline = ExecutionTimelineDto.fromExecutions(List.of(c, b, a));

        Assertions.assertEquals(2, timeline.getLanes().size());
        Assertions.assertEquals(1, timeline.getLanes().get(0).getBlocks().size());
        Assertions.assertEquals("testA", timeline.getLanes().get(0).getBlocks().get(0).getDisplayLabel());
        Assertions.assertEquals(2, timeline.getLanes().get(1).getBlocks().size());
        Assertions.assertEquals("testB", timeline.getLanes().get(1).getBlocks().get(0).getDisplayLabel());
        Assertions.assertEquals("testC", timeline.getLanes().get(1).getBlocks().get(1).getDisplayLabel());
    }

    @Test
    public void testExplicitThreadGroupingAndOverlapSubPacking()
    {
        final long baseTs = 1_790_000_000_000L;
        final TestExecutionDto t1First = exec("e1", "com.example.T1", "m1", "default", "passed-clean", baseTs, 5000L, "worker-1", List.of());
        final TestExecutionDto t1Overlap = exec("e2", "com.example.T2", "m2", "default", "passed-clean", baseTs + 1000L, 2000L, "worker-1", List.of());
        final TestExecutionDto t2First = exec("e3", "com.example.T3", "m3", "default", "passed-clean", baseTs + 500L, 3000L, "worker-2", List.of());

        final ExecutionTimelineDto timeline = ExecutionTimelineDto.fromExecutions(List.of(t1First, t1Overlap, t2First));

        Assertions.assertTrue(timeline.isHasExplicitThreads());
        Assertions.assertEquals(3, timeline.getLanes().size());
        Assertions.assertEquals("worker-1", timeline.getLanes().get(0).getLabel());
        Assertions.assertTrue(timeline.getLanes().get(0).isExplicitThread());
        Assertions.assertEquals("worker-1 (2)", timeline.getLanes().get(1).getLabel(),
            "Overlapping execution on the same thread name must unpack into a sub-lane instead of hiding");
        Assertions.assertEquals("worker-2", timeline.getLanes().get(2).getLabel());
    }

    @Test
    public void testAllMissingTimestampsAndAllZeroDurationsFallbackSafely()
    {
        final TestExecutionDto e1 = exec("e1", "com.example.ZeroA", "testZeroA", "default", "passed-clean", 0L, 0L, null, List.of());
        final TestExecutionDto e2 = exec("e2", "com.example.ZeroB", "testZeroB", "default", "passed-clean", 0L, 0L, null, List.of());

        final ExecutionTimelineDto timeline = ExecutionTimelineDto.fromExecutions(List.of(e1, e2));

        Assertions.assertTrue(timeline.isSyntheticTiming());
        Assertions.assertEquals(0L, timeline.getOriginMs());
        Assertions.assertEquals(2000L, timeline.getTotalSpanMs());
        Assertions.assertTrue(timeline.getAxisMaxMs() >= 1000L);
        Assertions.assertEquals(1, timeline.getLanes().size());
        final List<TimelineBlockDto> blocks = timeline.getLanes().get(0).getBlocks();
        Assertions.assertEquals(0L, blocks.get(0).getStartOffsetMs());
        Assertions.assertEquals(1000L, blocks.get(1).getStartOffsetMs());
        Assertions.assertFalse(Double.isNaN(blocks.get(0).getWidthPct()));
        Assertions.assertTrue(blocks.get(0).getWidthPct() > 0.0);
    }

    @Test
    public void testMixedTimedAndUntimedExecutionsDoNotAnchorToEpochZero()
    {
        final long baseTs = 1_790_000_000_000L;
        final TestExecutionDto untimed = exec("u1", "com.example.Untimed", "testUntimed", "default", "ignored", 0L, 4000L, null, List.of());
        final TestExecutionDto timed = exec("t1", "com.example.Timed", "testTimed", "default", "passed-clean", baseTs, 6000L, null, List.of());

        final ExecutionTimelineDto timeline = ExecutionTimelineDto.fromExecutions(List.of(untimed, timed));

        Assertions.assertFalse(timeline.isSyntheticTiming());
        Assertions.assertEquals(baseTs, timeline.getOriginMs(), "originMs must be anchored strictly to earliest positive timestamp");
        Assertions.assertEquals(6000L, timeline.getTotalSpanMs());
        Assertions.assertEquals(2, timeline.getLanes().size());
        final TimelineLaneDto untimedLane = timeline.getLanes().get(1);
        Assertions.assertTrue(untimedLane.isUntimedLane());
        Assertions.assertEquals("Untimed", untimedLane.getLabel());
        Assertions.assertEquals("tb-ignored", untimedLane.getBlocks().get(0).getStatusCssClass());
    }

    @Test
    public void testAllStatusesMapToExpectedCssClassesAndRunningBarGetsVisibleWidth()
    {
        final long baseTs = 1_790_000_000_000L;
        final List<TestExecutionDto> execs = List.of(
            exec("s1", "com.example.T", "mPass", "default", "passed", baseTs, 2000L, null, List.of()),
            exec("s2", "com.example.T", "mFixed", "default", "succeeded-fixed", baseTs + 2000L, 2000L, null, List.of("BUG-1")),
            exec("s3", "com.example.T", "mKnown", "default", "failed-known", baseTs + 4000L, 2000L, null, List.of("BUG-2")),
            exec("s4", "com.example.T", "mUnknown", "default", "failed-unknown", baseTs + 6000L, 2000L, null, List.of()),
            exec("s5", "com.example.T", "mIgnored", "default", "ignored", baseTs + 8000L, 1000L, null, List.of()),
            exec("s6", "com.example.T", "mRunning", "default", "running", baseTs + 9000L, 0L, null, List.of())
        );

        final ExecutionTimelineDto timeline = ExecutionTimelineDto.fromExecutions(execs);
        final List<TimelineBlockDto> blocks = timeline.getLanes().get(0).getBlocks();

        Assertions.assertEquals("tb-pass", blocks.get(0).getStatusCssClass());
        Assertions.assertEquals("tb-fixed", blocks.get(1).getStatusCssClass());
        Assertions.assertEquals("tb-known-fail", blocks.get(2).getStatusCssClass());
        Assertions.assertEquals("tb-unknown-fail", blocks.get(3).getStatusCssClass());
        Assertions.assertEquals("tb-ignored", blocks.get(4).getStatusCssClass());
        Assertions.assertEquals("tb-running", blocks.get(5).getStatusCssClass());
        Assertions.assertTrue(blocks.get(5).getEffectiveDurationMs() >= 1000L,
            "RUNNING execution with 0ms duration should render with non-zero effective bar duration");
        Assertions.assertEquals("Running", blocks.get(5).getDurationFormatted());
    }

    @Test
    public void testCollisionAwareConciseLabels()
    {
        final long baseTs = 1_790_000_000_000L;
        final List<TestExecutionDto> execs = List.of(
            exec("c1", "com.xceptance.shop.CartTest", "addItem", "US Chrome", "passed-clean", baseTs, 1000L, null, List.of()),
            exec("c2", "com.xceptance.shop.WishlistTest", "addItem", "default", "passed-clean", baseTs + 1000L, 1000L, null, List.of()),
            exec("c3", "com.xceptance.shop.SearchTest", "searchProducts", "Winter Coat", "passed-clean", baseTs + 2000L, 1000L, null, List.of()),
            exec("c4", "com.xceptance.shop.SmokeTest", "", "Mobile", "passed-clean", baseTs + 3000L, 1000L, null, List.of()),
            exec("c5", "com.xceptance.shop.HealthTest", "", "default", "passed-clean", baseTs + 4000L, 1000L, null, List.of()),
            exec("c6", "com.xceptance.aura.Aura_my_test_yaml_Test", "executeYamlTest", "en", "passed-clean", baseTs + 5000L, 1000L, null, List.of()),
            exec("c7", "com.xceptance.aura.GenericRunnerTest", "executeTest", "default", "passed-clean", baseTs + 6000L, 1000L, null, List.of())
        );

        final ExecutionTimelineDto timeline = ExecutionTimelineDto.fromExecutions(execs);
        final List<TimelineBlockDto> blocks = timeline.getLanes().get(0).getBlocks();

        Assertions.assertEquals("CartTest.addItem [US Chrome]", blocks.get(0).getDisplayLabel());
        Assertions.assertEquals("WishlistTest.addItem", blocks.get(1).getDisplayLabel());
        Assertions.assertEquals("searchProducts [Winter Coat]", blocks.get(2).getDisplayLabel());
        Assertions.assertEquals("SmokeTest [Mobile]", blocks.get(3).getDisplayLabel());
        Assertions.assertEquals("HealthTest", blocks.get(4).getDisplayLabel());
        Assertions.assertEquals("Aura_my_test_yaml_Test [en]", blocks.get(5).getDisplayLabel());
        Assertions.assertEquals("GenericRunnerTest", blocks.get(6).getDisplayLabel());
    }

    @Test
    public void testDynamicNiceTicksAcrossTimeScales()
    {
        final List<TimelineTickDto> subSecondTicks = ExecutionTimelineDto.computeNiceTicks(1000L, 6);
        Assertions.assertEquals("0s", subSecondTicks.get(0).getLabel());
        Assertions.assertTrue(subSecondTicks.stream().anyMatch(t -> t.getLabel().endsWith("ms")),
            "Sub-second scale should include millisecond ticks");

        final List<TimelineTickDto> minuteTicks = ExecutionTimelineDto.computeNiceTicks(60_000L, 6);
        Assertions.assertEquals("0s", minuteTicks.get(0).getLabel());
        Assertions.assertEquals("10s", minuteTicks.get(1).getLabel());

        final List<TimelineTickDto> fiveMinTicks = ExecutionTimelineDto.computeNiceTicks(300_000L, 6);
        Assertions.assertEquals("1m", fiveMinTicks.get(1).getLabel());

        final List<TimelineTickDto> twoHourTicks = ExecutionTimelineDto.computeNiceTicks(7_200_000L, 6);
        Assertions.assertTrue(twoHourTicks.stream().anyMatch(t -> t.getLabel().contains("h")),
            "Multi-hour scale should include hour ticks");
    }

    @Test
    public void testRunReportDtoExposesTimelineWithoutPollutingJsonSerialization() throws Exception
    {
        final long baseTs = 1_790_000_000_000L;
        final TestExecutionDto e1 = exec("e1", "com.example.AlphaTest", "runAlpha", "default", "passed-clean", baseTs, 4000L, null, List.of());
        final RunReportDto report = new RunReportDto("run-json", "batch1", "2026-12-02", "4s", 1, 1, 0, 0, 0, 0, List.of(e1));

        Assertions.assertNotNull(report.getExecutionTimeline());
        Assertions.assertEquals(1, report.getExecutionTimeline().getTotalExecutions());

        final ObjectMapper mapper = new ObjectMapper();
        final JsonNode serialized = mapper.readTree(mapper.writeValueAsString(report));
        Assertions.assertFalse(serialized.has("executionTimeline"),
            "RunReportDto REST JSON must remain backward-compatible and omit executionTimeline");
    }
}
