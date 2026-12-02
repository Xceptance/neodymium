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
package com.xceptance.aura.report.util;

import java.util.List;

/**
 * Shared result-neutral categorical color palette for non-status distribution widgets
 * (such as browser, locale, environment, area, and tag ratio bars, pie charts, lists, and trends).
 * <p>
 * Colors are chosen strictly from cool/categorical hues (indigos, cyans, purples, magentas,
 * blues, and cool slate) to avoid any visual confusion with semantic test-status colors
 * (pass green, fail red, warning/flaky amber/yellow, or known-fail orange), while maintaining
 * readable contrast for white ratio-bar labels as well as light and dark report themes.
 * </p>
 *
 * @author AI-generated: Gemini
 * @author Xceptance GmbH 2026
 */
public final class CategoricalColorPalette
{
    /**
     * Ordered immutable list of result-neutral categorical hex colors.
     */
    public static final List<String> COLORS = List.of(
        "#6366f1", // Indigo (primary neutral)
        "#0e7490", // Deep Cyan
        "#9333ea", // Purple
        "#db2777", // Magenta / Pink
        "#0284c7", // Sky Blue
        "#64748b", // Cool Slate
        "#c026d3", // Fuchsia
        "#2563eb", // Cobalt Blue
        "#7c3aed"  // Deep Violet
    );

    /**
     * Neutral fallback hex color used when a distribution ratio or slice omits a color.
     */
    public static final String DEFAULT_FALLBACK_COLOR = "#64748b";

    /**
     * Neutral primary trend/sparkline accent hex color for categorical tag metrics.
     */
    public static final String DEFAULT_TREND_COLOR = COLORS.get(0);

    private CategoricalColorPalette()
    {
        throw new AssertionError("Utility class");
    }

    /**
     * Returns the categorical hex color for the given zero-based index, wrapping cyclically
     * across {@link #COLORS} including negative indices.
     *
     * @param index zero-based category index
     * @return neutral hex color string
     */
    public static String colorAt(final int index)
    {
        return COLORS.get(Math.floorMod(index, COLORS.size()));
    }

    /**
     * Returns the number of distinct colors in the categorical palette.
     *
     * @return palette size
     */
    public static int size()
    {
        return COLORS.size();
    }
}
