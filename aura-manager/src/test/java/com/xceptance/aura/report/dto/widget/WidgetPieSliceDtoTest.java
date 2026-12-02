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
package com.xceptance.aura.report.dto.widget;

import com.xceptance.aura.report.util.CategoricalColorPalette;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link WidgetPieSliceDto} fallback and semantic healed color resolution.
 *
 * @author AI-generated: Gemini
 * @author Xceptance GmbH 2026
 */
public final class WidgetPieSliceDtoTest
{
    @Test
    public void testNonStatusSliceWithNullOrBlankColorUsesNeutralFallback()
    {
        final WidgetPieSliceDto nullSlice = new WidgetPieSliceDto("Chrome_1500x1000", 9, 100.0, null, 25.0, 0, 0);
        final WidgetPieSliceDto blankSlice = new WidgetPieSliceDto("en_US", 4, 50.0, "   ", 25.0, 0, 0);

        Assertions.assertEquals(CategoricalColorPalette.DEFAULT_FALLBACK_COLOR, nullSlice.getColor());
        Assertions.assertEquals(CategoricalColorPalette.DEFAULT_FALLBACK_COLOR, nullSlice.getHealedColor());
        Assertions.assertEquals(CategoricalColorPalette.DEFAULT_FALLBACK_COLOR, blankSlice.getColor());
        Assertions.assertEquals(CategoricalColorPalette.DEFAULT_FALLBACK_COLOR, blankSlice.getHealedColor());
        Assertions.assertNotEquals("#34d399", nullSlice.getHealedColor());
    }

    @Test
    public void testNonStatusSlicePreservesExplicitNeutralColor()
    {
        final String explicitColor = CategoricalColorPalette.colorAt(0);
        final WidgetPieSliceDto slice = new WidgetPieSliceDto("Firefox", 3, 60.0, explicitColor, 25.0, 0, 0);

        Assertions.assertEquals(explicitColor, slice.getColor());
        Assertions.assertEquals(explicitColor, slice.getHealedColor());
    }

    @Test
    public void testSemanticStatusSlicesPreserveStatusHealedColors()
    {
        final WidgetPieSliceDto passed = new WidgetPieSliceDto("Passed", 5, 25.0, "var(--status-pass, #10b981)", 25.0, 1, 0);
        final WidgetPieSliceDto fixed = new WidgetPieSliceDto("Succeeded Fixed", 5, 25.0, "var(--status-fixed, #3b82f6)", 0.0, 1, 0);
        final WidgetPieSliceDto known = new WidgetPieSliceDto("Known Fail", 5, 25.0, "var(--status-known-fail, #f97316)", -25.0, 1, 0);
        final WidgetPieSliceDto fail = new WidgetPieSliceDto("Fail", 5, 25.0, "var(--status-unknown-fail, #ef4444)", -50.0, 1, 0);

        Assertions.assertEquals("var(--status-pass-healed, #34d399)", passed.getHealedColor());
        Assertions.assertEquals("var(--status-fixed-healed, #60a5fa)", fixed.getHealedColor());
        Assertions.assertEquals("var(--status-known-healed, #fb923c)", known.getHealedColor());
        Assertions.assertEquals("var(--status-unknown-healed, #f87171)", fail.getHealedColor());
    }
}
