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

import com.xceptance.aura.report.util.CategoricalColorPalette;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link DistributionRatioDto} color fallback and assignment behavior.
 *
 * @author AI-generated: Gemini
 * @author Xceptance GmbH 2026
 */
public final class DistributionRatioDtoTest
{
    @Test
    public void testNullAndBlankColorFallBackToNeutralDefault()
    {
        final DistributionRatioDto nullColor = new DistributionRatioDto("Chrome", 3, 75.0, null);
        final DistributionRatioDto blankColor = new DistributionRatioDto("Firefox", 1, 25.0, "   ");

        Assertions.assertEquals(CategoricalColorPalette.DEFAULT_FALLBACK_COLOR, nullColor.getColor());
        Assertions.assertEquals(CategoricalColorPalette.DEFAULT_FALLBACK_COLOR, blankColor.getColor());
        Assertions.assertNotEquals("var(--status-pass)", nullColor.getColor());
        Assertions.assertNotEquals("#10b981", nullColor.getColor());
    }

    @Test
    public void testExplicitColorIsPreserved()
    {
        final String neutralColor = CategoricalColorPalette.colorAt(0);
        final DistributionRatioDto dto = new DistributionRatioDto("en_US", 5, 100.0, neutralColor);

        Assertions.assertEquals(neutralColor, dto.getColor());
    }
}
