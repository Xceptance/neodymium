# [DEF-20261202-1023] Non-Status Distribution and Tag Widgets Display Semantic Pass/Warning Colors

- **Status:** `Resolved`
- **Opened:** 2026-11-24 14:40
- **Closed:** 2026-12-02 10:23
- **Component:** `aura-manager` (`CategoricalColorPalette`, `WidgetAggregationService`, `AuraReportDataService`, `AuraReportViewController`, `RunReportDto`, `DistributionRatioDto`, `WidgetPieSliceDto`)
- **Scope:** `UI/UX` & `Report/Analytics`
- **Issue:** GitLab #168
- **Symptom:**
  Non-status categorical distribution widgets (Browser ratio bar, Locale/Environment/Area/Tag ratio bars, Tag pie charts, Tag lists, stacked Tag trend graphs, and Tag sparklines) render their primary category in emerald green (`#10b981`) and subsequent categories in amber (`#f59e0b`) and orange (`#f97316`). When viewing a 100%-failed run or batch, seeing a prominent 100% green browser bar (e.g., `Chrome_1500x1000 9 (100%)`) visually misleads reviewers into associating categorical breakdown widgets with passing test outcomes. Additionally, `DistributionRatioDto` defaulted missing colors to `var(--status-pass)` and `WidgetPieSliceDto.resolveHealedColor()` defaulted non-status fallbacks to `#34d399`.
- **Root Cause:**
  1. Five independent duplicated palette arrays across `WidgetAggregationService.PALETTE`, `RunReportDto.getBrowserRatios()`, `RunReportDto.getLocaleRatios()`, `AuraReportDataService`, and `AuraReportViewController` all started with `#10b981` and included `#f59e0b` and `#f97316`.
  2. `WidgetAggregationService.buildTrendGraphWidget()` grouped `WidgetMetric.TAG` with `WidgetMetric.STATUS`, assigning `trendColor = "#10b981"` to tag trend top strokes, point dots, fallback layers, and sparklines.
  3. Missing-color fallbacks in `DistributionRatioDto` (`var(--status-pass)`) and `WidgetPieSliceDto.resolveHealedColor()` (`#34d399`) defaulted to pass-green values.
- **Detection Gap ("What did we miss?"):**
  Existing unit tests (`RunReportDtoTest.testBrowserAndLocaleRatios()`, `TestBaseVariationHistoryTest`) did not assert color neutrality, and `WidgetAggregationServiceTest.testPieChart_TagMetric_Browser_LastRunScope_DoesNotReturnBatchWideRatios()` hardcoded `#10b981` for index 0 without verifying semantic separation from pass/fail/warning colors. No centralized palette invariant test existed.
- **Resolution:**
  1. Introduced `CategoricalColorPalette` (`com.xceptance.aura.report.util`) centralizing a 9-color result-neutral palette (`#6366f1`, `#0e7490`, `#9333ea`, `#db2777`, `#0284c7`, `#64748b`, `#c026d3`, `#2563eb`, `#7c3aed`) within cool/categorical hues (`193°–333°`) meeting contrast requirements for white ratio-bar text and light/dark themes, plus neutral `DEFAULT_FALLBACK_COLOR` (`#64748b`) and `DEFAULT_TREND_COLOR` (`#6366f1`).
  2. Replaced all five duplicated palette arrays in `WidgetAggregationService`, `RunReportDto`, `AuraReportDataService`, and `AuraReportViewController` with `CategoricalColorPalette.colorAt(...)`.
  3. Separated `WidgetMetric.TAG` from `WidgetMetric.STATUS` in `WidgetAggregationService.buildTrendGraphWidget()` so `TAG` uses `CategoricalColorPalette.DEFAULT_TREND_COLOR` while `STATUS` retains `#10b981`.
  4. Updated missing-color fallbacks in `DistributionRatioDto` and `WidgetPieSliceDto.resolveHealedColor()` to `CategoricalColorPalette.DEFAULT_FALLBACK_COLOR`, leaving all semantic status widgets (`STATUS`, `BUGS`, `FLAKINESS`, `NUMBER_OF_RUNS`, `TEST_TRANSITIONS`, `AI_USAGE`, and Perlenkette health gauges) untouched.
- **Safety Net Added:**
  - Added `CategoricalColorPaletteTest` enforcing immutable structure, cyclic wrapping, exclusion of semantic status colors, cool/categorical hue-band bounds `[185°, 340°]`, and WCAG contrast thresholds against `#ffffff` (`>= 4.0`) and `#11141d` (`>= 3.0`).
  - Added `DistributionRatioDtoTest` and `WidgetPieSliceDtoTest` covering neutral fallback behavior and preserved semantic healed colors.
  - Extended `RunReportDtoTest`, `TestBaseVariationHistoryTest`, `AuraReportViewControllerTest`, and `WidgetAggregationServiceTest` (including 100%-failed batch coverage across `TAG` presentations and non-regression checks for semantic status widgets).
