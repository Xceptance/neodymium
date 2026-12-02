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

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Unit tests verifying neutrality, contrast, hue constraints, and cyclic indexing of {@link CategoricalColorPalette}.
 *
 * @author AI-generated: Gemini
 * @author Xceptance GmbH 2026
 */
public final class CategoricalColorPaletteTest
{
    private static final Pattern HEX_COLOR_PATTERN = Pattern.compile("^#[0-9a-fA-F]{6}$");

    private static final Set<String> FORBIDDEN_STATUS_COLORS = Set.of(
        "#10b981", "#059669", "#22c55e", "#34d399",
        "#ef4444", "#dc2626", "#f59e0b", "#d97706",
        "#eab308", "#f97316", "#ea580c", "#14b8a6"
    );

    @Test
    public void testPaletteStructureAndCyclicIndexing()
    {
        Assertions.assertFalse(CategoricalColorPalette.COLORS.isEmpty(), "Palette must not be empty");
        Assertions.assertEquals(CategoricalColorPalette.COLORS.size(), CategoricalColorPalette.size());

        Assertions.assertThrows(UnsupportedOperationException.class, () -> CategoricalColorPalette.COLORS.add("#000000"));

        final Set<String> uniqueColors = new HashSet<>();
        for (final String hex : CategoricalColorPalette.COLORS)
        {
            Assertions.assertTrue(HEX_COLOR_PATTERN.matcher(hex).matches(), "Invalid hex color: " + hex);
            Assertions.assertTrue(uniqueColors.add(hex.toLowerCase(Locale.ROOT)), "Duplicate palette color: " + hex);
        }

        final int size = CategoricalColorPalette.size();
        Assertions.assertEquals(CategoricalColorPalette.COLORS.get(0), CategoricalColorPalette.colorAt(0));
        Assertions.assertEquals(CategoricalColorPalette.COLORS.get(0), CategoricalColorPalette.colorAt(size));
        Assertions.assertEquals(CategoricalColorPalette.COLORS.get(1), CategoricalColorPalette.colorAt(size + 1));
        Assertions.assertEquals(CategoricalColorPalette.COLORS.get(size - 1), CategoricalColorPalette.colorAt(-1));
    }

    @Test
    public void testPaletteExcludesSemanticStatusColorsAndHues()
    {
        for (final String hex : CategoricalColorPalette.COLORS)
        {
            final String lower = hex.toLowerCase(Locale.ROOT);
            Assertions.assertFalse(
                FORBIDDEN_STATUS_COLORS.contains(lower),
                "Categorical palette must not contain semantic status color: " + hex
            );

            final double hue = computeHueDegrees(hex);
            Assertions.assertTrue(
                hue >= 185.0 && hue <= 340.0,
                "Color " + hex + " has hue " + hue + "° outside cool/categorical band [185°, 340°]"
            );
        }

        Assertions.assertEquals("#64748b", CategoricalColorPalette.DEFAULT_FALLBACK_COLOR);
        Assertions.assertFalse(FORBIDDEN_STATUS_COLORS.contains(CategoricalColorPalette.DEFAULT_FALLBACK_COLOR));
        Assertions.assertEquals("#6366f1", CategoricalColorPalette.DEFAULT_TREND_COLOR);
        Assertions.assertFalse(FORBIDDEN_STATUS_COLORS.contains(CategoricalColorPalette.DEFAULT_TREND_COLOR));
    }

    @Test
    public void testPaletteMeetsLightDarkAndWhiteTextContrastThresholds()
    {
        final double whiteLuminance = computeRelativeLuminance("#ffffff");
        final double darkCardLuminance = computeRelativeLuminance("#11141d");

        for (final String hex : CategoricalColorPalette.COLORS)
        {
            final double lum = computeRelativeLuminance(hex);
            final double contrastVsWhite = computeContrastRatio(lum, whiteLuminance);
            final double contrastVsDarkCard = computeContrastRatio(lum, darkCardLuminance);

            Assertions.assertTrue(
                contrastVsWhite >= 4.0,
                "Color " + hex + " must have contrast >= 4.0 against #ffffff (was " + contrastVsWhite + ")"
            );
            Assertions.assertTrue(
                contrastVsDarkCard >= 3.0,
                "Color " + hex + " must have contrast >= 3.0 against #11141d (was " + contrastVsDarkCard + ")"
            );
        }
    }

    private static double computeHueDegrees(final String hex)
    {
        final double r = Integer.parseInt(hex.substring(1, 3), 16) / 255.0;
        final double g = Integer.parseInt(hex.substring(3, 5), 16) / 255.0;
        final double b = Integer.parseInt(hex.substring(5, 7), 16) / 255.0;
        final double max = Math.max(r, Math.max(g, b));
        final double min = Math.min(r, Math.min(g, b));
        final double delta = max - min;
        if (delta == 0.0)
        {
            return 0.0;
        }
        final double rawHue;
        if (max == r)
        {
            rawHue = ((g - b) / delta) % 6.0;
        }
        else if (max == g)
        {
            rawHue = ((b - r) / delta) + 2.0;
        }
        else
        {
            rawHue = ((r - g) / delta) + 4.0;
        }
        final double degrees = rawHue * 60.0;
        return degrees < 0.0 ? degrees + 360.0 : degrees;
    }

    private static double computeRelativeLuminance(final String hex)
    {
        final double r = linearizeChannel(Integer.parseInt(hex.substring(1, 3), 16));
        final double g = linearizeChannel(Integer.parseInt(hex.substring(3, 5), 16));
        final double b = linearizeChannel(Integer.parseInt(hex.substring(5, 7), 16));
        return (0.2126 * r) + (0.7152 * g) + (0.0722 * b);
    }

    private static double linearizeChannel(final int channel)
    {
        final double srgb = channel / 255.0;
        return srgb <= 0.03928 ? (srgb / 12.92) : Math.pow((srgb + 0.055) / 1.055, 2.4);
    }

    private static double computeContrastRatio(final double lum1, final double lum2)
    {
        final double lighter = Math.max(lum1, lum2);
        final double darker = Math.min(lum1, lum2);
        return (lighter + 0.05) / (darker + 0.05);
    }
}
