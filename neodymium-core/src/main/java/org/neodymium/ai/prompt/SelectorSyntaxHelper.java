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
package org.neodymium.ai.prompt;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Classifies syntactic regions within CSS, Playwright, and XPath selector strings so both
 * {@link DefaultActionSanitizer} and {@code ToolCallPlaceholderGuard}
 * apply consistent, syntax-aware rules without corrupting tags, classes, IDs, or fixed attributes.
 *
 * @author AI-generated: Claude Opus 4.6
 * @author Xceptance GmbH 2026
 */
public final class SelectorSyntaxHelper
{
    /**
     * Syntactic category of a character range inside a selector string.
     */
    public enum RegionKind
    {
        /** Explicit text-matching argument (e.g., {@code :has-text(...)}, {@code :text-is(...)}, {@code text=...}, XPath {@code text()}). */
        TEXT_MATCHER,
        /** {@code name} attribute value on an {@code iframe} element (e.g., {@code iframe[name='...']}). */
        IFRAME_NAME_ATTR,
        /** Fixed HTML or ARIA enum attribute value (e.g., {@code [type=...]}, {@code [role=...]}, {@code [aria-live=...]}). */
        ENUM_ATTR_VALUE,
        /** Other quoted or attribute value (e.g., {@code [data-sku=...]}, {@code [@id=...]}). */
        GENERAL_ATTR_VALUE,
        /** Bare tag, class, ID, combinator, or structural token. */
        BARE_STRUCTURAL
    }

    /**
     * A classified half-open span {@code [start, end)} within a selector string.
     *
     * @param start inclusive start index
     * @param end exclusive end index
     * @param kind syntactic classification of the span
     */
    public record Region(int start, int end, RegionKind kind)
    {
        boolean contains(final int spanStart, final int spanEnd)
        {
            return spanStart >= this.start && spanEnd <= this.end;
        }
    }

    private static final Set<String> ENUM_ATTR_NAMES = Set.of(
        "type", "role", "autocomplete", "method",
        "aria-live", "aria-hidden", "aria-expanded", "aria-selected",
        "aria-checked", "aria-disabled",
        "dir", "rel", "target", "enctype", "inputmode", "scope"
    );

    private static final Set<String> TEXT_PSEUDO_FUNCTIONS = Set.of(
        "text-is", "has-text", "text", "contains"
    );

    private static final Set<String> RECURSIVE_PSEUDO_FUNCTIONS = Set.of(
        "has", "is", "not", "where", "nth-match"
    );

    private static final Pattern XPATH_TEXT_EQUALS_SUFFIX = Pattern.compile(
        "(?:text\\s*\\(\\s*\\)|\\.|normalize-space\\s*\\(\\s*(?:text\\s*\\(\\s*\\)|\\.)?\\s*\\))\\s*(?:=|!=)\\s*$"
    );

    private static final Pattern XPATH_TEXT_FUNC_ARG_SUFFIX = Pattern.compile(
        "(?:contains|starts-with|ends-with)\\s*\\(\\s*(?:text\\s*\\(\\s*\\)|\\.|normalize-space\\s*\\(\\s*(?:text\\s*\\(\\s*\\)|\\.)?\\s*\\))\\s*,\\s*$"
    );

    private static final Pattern XPATH_ATTR_EQUALS_SUFFIX = Pattern.compile(
        "@([A-Za-z_][A-Za-z0-9_:-]*)\\s*(?:=|!=)\\s*$"
    );

    private static final Pattern XPATH_ATTR_FUNC_ARG_SUFFIX = Pattern.compile(
        "(?:contains|starts-with|ends-with)\\s*\\(\\s*@([A-Za-z_][A-Za-z0-9_:-]*)\\s*,\\s*$"
    );

    private SelectorSyntaxHelper()
    {
    }

    /**
     * Parses non-structural regions within {@code selector}. Any index not covered by a returned
     * {@link Region} is implicitly {@link RegionKind#BARE_STRUCTURAL}.
     *
     * @param selector raw selector or frame-chain string
     * @return list of classified non-structural regions
     */
    public static List<Region> classifyRegions(final String selector)
    {
        if (selector == null || selector.isEmpty())
        {
            return List.of();
        }
        final List<Region> regions = new ArrayList<>();
        classifySegments(selector, 0, selector.length(), regions);
        return regions;
    }

    /**
     * Checks whether a matched literal span {@code [start, end)} lies strictly inside a safe
     * auto-parameterizable region ({@link RegionKind#TEXT_MATCHER} or {@link RegionKind#IFRAME_NAME_ATTR}).
     *
     * @param selector selector string
     * @param start inclusive start index of the candidate match
     * @param end exclusive end index of the candidate match
     * @return {@code true} if auto-parameterization is allowed at this span
     */
    public static boolean isAutoParameterizableRegion(final String selector, final int start, final int end)
    {
        if (selector == null || start < 0 || end <= start || end > selector.length())
        {
            return false;
        }
        final List<Region> regions = classifyRegions(selector);
        final RegionKind kind = findInnermostRegionKind(regions, start, end);
        return kind == RegionKind.TEXT_MATCHER || kind == RegionKind.IFRAME_NAME_ATTR;
    }

    /**
     * Checks whether a placeholder span {@code [placeholderStart, placeholderEnd)} sits in a
     * syntactically illegal selector position (bare CSS/XPath tag, class, ID, or fixed HTML/ARIA
     * enum attribute). Arbitrary non-enum attribute values, explicit text matchers, and
     * {@code iframe[name=...]} / {@code frame[name=...]} are permitted unless blocked by other guards.
     *
     * @param selector selector string
     * @param placeholderStart inclusive start index of {@code ${...}}
     * @param placeholderEnd exclusive end index of {@code ${...}}
     * @return {@code true} if the placeholder is in an illegal syntactic position
     */
    public static boolean isIllegalPlaceholderPosition(final String selector, final int placeholderStart, final int placeholderEnd)
    {
        final RegionKind kind = classifySpan(selector, placeholderStart, placeholderEnd);
        return kind == RegionKind.BARE_STRUCTURAL || kind == RegionKind.ENUM_ATTR_VALUE;
    }

    /**
     * Returns the innermost syntactic {@link RegionKind} containing {@code [start, end)} in {@code selector}.
     *
     * @param selector selector string
     * @param start inclusive start index
     * @param end exclusive end index
     * @return innermost {@link RegionKind}, defaulting to {@link RegionKind#BARE_STRUCTURAL}
     */
    public static RegionKind classifySpan(final String selector, final int start, final int end)
    {
        if (selector == null || start < 0 || end <= start || end > selector.length())
        {
            return RegionKind.BARE_STRUCTURAL;
        }
        final List<Region> regions = classifyRegions(selector);
        return findInnermostRegionKind(regions, start, end);
    }

    /**
     * Returns the innermost classified {@link Region} containing {@code [start, end)} in {@code selector},
     * or {@code null} when the span sits directly in bare structural syntax.
     *
     * @param selector selector string
     * @param start inclusive start index
     * @param end exclusive end index
     * @return innermost enclosing {@link Region}, or {@code null}
     */
    public static Region findInnermostRegion(final String selector, final int start, final int end)
    {
        if (selector == null || start < 0 || end <= start || end > selector.length())
        {
            return null;
        }
        final List<Region> regions = classifyRegions(selector);
        return findInnermostRegionNode(regions, start, end);
    }

    private static RegionKind findInnermostRegionKind(final List<Region> regions, final int start, final int end)
    {
        final Region best = findInnermostRegionNode(regions, start, end);
        return best != null ? best.kind() : RegionKind.BARE_STRUCTURAL;
    }

    private static Region findInnermostRegionNode(final List<Region> regions, final int start, final int end)
    {
        Region best = null;
        for (final Region region : regions)
        {
            if (region.contains(start, end))
            {
                if (best == null || (region.end() - region.start()) < (best.end() - best.start()))
                {
                    best = region;
                }
            }
        }
        return best;
    }

    private static void classifySegments(
            final String selector,
            final int rangeStart,
            final int rangeEnd,
            final List<Region> regions)
    {
        int segStart = rangeStart;
        int i = rangeStart;
        int parenDepth = 0;
        int bracketDepth = 0;
        char quote = 0;

        while (i < rangeEnd)
        {
            final char c = selector.charAt(i);
            if (quote != 0)
            {
                if (c == '\\' && i + 1 < rangeEnd)
                {
                    i += 2;
                    continue;
                }
                if (c == quote)
                {
                    quote = 0;
                }
                i++;
                continue;
            }

            if (c == '"' || c == '\'')
            {
                quote = c;
                i++;
                continue;
            }
            if (c == '(')
            {
                parenDepth++;
                i++;
                continue;
            }
            if (c == ')' && parenDepth > 0)
            {
                parenDepth--;
                i++;
                continue;
            }
            if (c == '[')
            {
                bracketDepth++;
                i++;
                continue;
            }
            if (c == ']' && bracketDepth > 0)
            {
                bracketDepth--;
                i++;
                continue;
            }

            if (parenDepth == 0 && bracketDepth == 0)
            {
                int sepLen = 0;
                if (selector.startsWith(">>>", i))
                {
                    sepLen = 3;
                }
                else if (selector.startsWith(">>", i))
                {
                    sepLen = 2;
                }
                else if (selector.startsWith("::shadow", i))
                {
                    sepLen = "::shadow".length();
                }

                if (sepLen > 0)
                {
                    classifySingleSegment(selector, segStart, i, regions);
                    i += sepLen;
                    segStart = i;
                    continue;
                }
            }
            i++;
        }

        if (segStart < rangeEnd)
        {
            classifySingleSegment(selector, segStart, rangeEnd, regions);
        }
    }

    private static void classifySingleSegment(
            final String selector,
            final int segStart,
            final int segEnd,
            final List<Region> regions)
    {
        int start = segStart;
        while (start < segEnd && Character.isWhitespace(selector.charAt(start)))
        {
            start++;
        }
        int end = segEnd;
        while (end > start && Character.isWhitespace(selector.charAt(end - 1)))
        {
            end--;
        }
        if (start >= end)
        {
            return;
        }

        final String segment = selector.substring(start, end);
        final String segmentLower = segment.toLowerCase(Locale.ROOT);

        // 1. Explicit XPath segment (absolute '/', relative './', './/', '../', grouped '(', or 'xpath=')
        if (segment.startsWith("/") || segment.startsWith("./") || segment.startsWith("../") || segment.startsWith("(") || segmentLower.startsWith("xpath="))
        {
            final int xpathStart = segmentLower.startsWith("xpath=") ? start + "xpath=".length() : start;
            classifyXpath(selector, xpathStart, end, regions);
            return;
        }

        // 2. Playwright text engine prefixes: text=..., text:..., has-text=...
        final int textPrefixLen = matchPlaywrightTextPrefix(segmentLower);
        if (textPrefixLen > 0)
        {
            int valStart = start + textPrefixLen;
            while (valStart < end && Character.isWhitespace(selector.charAt(valStart)))
            {
                valStart++;
            }
            if (valStart < end)
            {
                regions.add(new Region(valStart, end, RegionKind.TEXT_MATCHER));
            }
            return;
        }

        // 3. Playwright ARIA role engine: role=button[name="Save"]
        if (segmentLower.startsWith("role="))
        {
            final int roleStart = start + "role=".length();
            final int bracketIdx = selector.indexOf('[', roleStart);
            if (bracketIdx >= 0 && bracketIdx < end)
            {
                if (roleStart < bracketIdx)
                {
                    regions.add(new Region(roleStart, bracketIdx, RegionKind.ENUM_ATTR_VALUE));
                }
                classifyCss(selector, bracketIdx, end, regions, true);
            }
            else if (roleStart < end)
            {
                regions.add(new Region(roleStart, end, RegionKind.ENUM_ATTR_VALUE));
            }
            return;
        }

        // 4. CSS / Playwright CSS selector segment
        classifyCss(selector, start, end, regions);
    }

    private static int matchPlaywrightTextPrefix(final String segmentLower)
    {
        if (segmentLower.startsWith("has-text="))
        {
            return "has-text=".length();
        }
        if (segmentLower.startsWith("text=") || segmentLower.startsWith("text:"))
        {
            return "text=".length();
        }
        return -1;
    }

    private static void classifyCss(
            final String selector,
            final int rangeStart,
            final int rangeEnd,
            final List<Region> regions)
    {
        classifyCss(selector, rangeStart, rangeEnd, regions, false);
    }

    private static void classifyCss(
            final String selector,
            final int rangeStart,
            final int rangeEnd,
            final List<Region> regions,
            final boolean insideRoleEngine)
    {
        int i = rangeStart;
        String currentTag = "";
        boolean seenNonTagQualifier = false;

        while (i < rangeEnd)
        {
            final char c = selector.charAt(i);
            if (c == '"' || c == '\'')
            {
                i = skipQuoted(selector, i, rangeEnd);
                continue;
            }

            // Combinators / comma reset compound element tag tracking
            if (Character.isWhitespace(c) || c == '>' || c == '+' || c == '~' || c == ',')
            {
                currentTag = "";
                seenNonTagQualifier = false;
                i++;
                continue;
            }

            if (c == '.' || c == '#')
            {
                seenNonTagQualifier = true;
                i++;
                continue;
            }

            if (c == '[')
            {
                seenNonTagQualifier = true;
                final int closeBracket = findClosingBracket(selector, i, rangeEnd);
                classifyCssAttribute(selector, i, closeBracket, currentTag, regions, insideRoleEngine);
                i = closeBracket < rangeEnd ? closeBracket + 1 : rangeEnd;
                continue;
            }

            if (c == ':')
            {
                seenNonTagQualifier = true;
                int nameStart = i + 1;
                if (nameStart < rangeEnd && selector.charAt(nameStart) == ':')
                {
                    nameStart++;
                }
                int nameEnd = nameStart;
                while (nameEnd < rangeEnd && isCssIdentifierChar(selector.charAt(nameEnd)))
                {
                    nameEnd++;
                }
                final String pseudoName = selector.substring(nameStart, nameEnd).toLowerCase(Locale.ROOT);
                if (nameEnd < rangeEnd && selector.charAt(nameEnd) == '(')
                {
                    final int closeParen = findClosingParen(selector, nameEnd, rangeEnd);
                    final int innerStart = nameEnd + 1;
                    final int innerEnd = closeParen < rangeEnd ? closeParen : rangeEnd;
                    if (TEXT_PSEUDO_FUNCTIONS.contains(pseudoName))
                    {
                        if (innerStart < innerEnd)
                        {
                            regions.add(new Region(innerStart, innerEnd, RegionKind.TEXT_MATCHER));
                        }
                    }
                    else if (RECURSIVE_PSEUDO_FUNCTIONS.contains(pseudoName))
                    {
                        classifyCss(selector, innerStart, innerEnd, regions);
                    }
                    i = closeParen < rangeEnd ? closeParen + 1 : rangeEnd;
                    continue;
                }
                i = Math.max(i + 1, nameEnd);
                continue;
            }

            if (!seenNonTagQualifier && isCssIdentifierChar(c))
            {
                final int tagStart = i;
                int tagEnd = i;
                while (tagEnd < rangeEnd && isCssIdentifierChar(selector.charAt(tagEnd)))
                {
                    tagEnd++;
                }
                currentTag = selector.substring(tagStart, tagEnd);
                i = tagEnd;
                continue;
            }

            i++;
        }
    }

    private static void classifyCssAttribute(
            final String selector,
            final int openBracket,
            final int closeBracket,
            final String currentTag,
            final List<Region> regions,
            final boolean insideRoleEngine)
    {
        final int innerStart = openBracket + 1;
        final int innerEnd = Math.min(closeBracket, selector.length());
        if (innerStart >= innerEnd)
        {
            return;
        }

        int pos = innerStart;
        while (pos < innerEnd && Character.isWhitespace(selector.charAt(pos)))
        {
            pos++;
        }
        final int attrStart = pos;
        while (pos < innerEnd && isCssAttrNameChar(selector.charAt(pos)))
        {
            pos++;
        }
        final String attrName = selector.substring(attrStart, pos).toLowerCase(Locale.ROOT);
        while (pos < innerEnd && Character.isWhitespace(selector.charAt(pos)))
        {
            pos++;
        }

        // Check attribute match operator: =, *=, ~=, |=, ^=, $=
        int opEnd = -1;
        if (pos < innerEnd && selector.charAt(pos) == '=')
        {
            opEnd = pos + 1;
        }
        else if (pos + 1 < innerEnd
                && (selector.charAt(pos) == '*' || selector.charAt(pos) == '~'
                        || selector.charAt(pos) == '|' || selector.charAt(pos) == '^'
                        || selector.charAt(pos) == '$')
                && selector.charAt(pos + 1) == '=')
        {
            opEnd = pos + 2;
        }

        if (opEnd < 0)
        {
            return;
        }

        int valStart = opEnd;
        while (valStart < innerEnd && Character.isWhitespace(selector.charAt(valStart)))
        {
            valStart++;
        }
        int valEnd = innerEnd;
        while (valEnd > valStart && Character.isWhitespace(selector.charAt(valEnd - 1)))
        {
            valEnd--;
        }
        if (valStart >= valEnd)
        {
            return;
        }

        // If quoted, bound to the quoted literal so trailing CSS case flags (e.g. 'val' i) do not widen the span
        final char firstChar = selector.charAt(valStart);
        if (firstChar == '"' || firstChar == '\'')
        {
            final int afterQuote = skipQuoted(selector, valStart, valEnd);
            valEnd = Math.min(afterQuote, valEnd);
        }

        final RegionKind kind;
        if (ENUM_ATTR_NAMES.contains(attrName))
        {
            kind = RegionKind.ENUM_ATTR_VALUE;
        }
        else if (insideRoleEngine && "name".equals(attrName))
        {
            kind = RegionKind.TEXT_MATCHER;
        }
        else if ("name".equals(attrName) && ("iframe".equalsIgnoreCase(currentTag) || "frame".equalsIgnoreCase(currentTag)))
        {
            kind = RegionKind.IFRAME_NAME_ATTR;
        }
        else
        {
            kind = RegionKind.GENERAL_ATTR_VALUE;
        }
        regions.add(new Region(valStart, valEnd, kind));
    }

    private static void classifyXpath(
            final String selector,
            final int rangeStart,
            final int rangeEnd,
            final List<Region> regions)
    {
        int i = rangeStart;
        while (i < rangeEnd)
        {
            final char c = selector.charAt(i);
            if (c == '"' || c == '\'')
            {
                final int afterQuote = skipQuoted(selector, i, rangeEnd);
                final int litEnd = Math.min(afterQuote, rangeEnd);
                final String preceding = selector.substring(rangeStart, i).toLowerCase(Locale.ROOT);
                final RegionKind kind = classifyXpathLiteralContext(preceding);
                regions.add(new Region(i, litEnd, kind));
                i = litEnd;
                continue;
            }
            i++;
        }
    }

    private static RegionKind classifyXpathLiteralContext(final String precedingLower)
    {
        if (XPATH_TEXT_EQUALS_SUFFIX.matcher(precedingLower).find()
                || XPATH_TEXT_FUNC_ARG_SUFFIX.matcher(precedingLower).find())
        {
            return RegionKind.TEXT_MATCHER;
        }
        final Matcher eqAttr = XPATH_ATTR_EQUALS_SUFFIX.matcher(precedingLower);
        if (eqAttr.find())
        {
            final String attrName = eqAttr.group(1).toLowerCase(Locale.ROOT);
            if (ENUM_ATTR_NAMES.contains(attrName))
            {
                return RegionKind.ENUM_ATTR_VALUE;
            }
            return RegionKind.GENERAL_ATTR_VALUE;
        }
        final Matcher funcAttr = XPATH_ATTR_FUNC_ARG_SUFFIX.matcher(precedingLower);
        if (funcAttr.find())
        {
            final String attrName = funcAttr.group(1).toLowerCase(Locale.ROOT);
            if (ENUM_ATTR_NAMES.contains(attrName))
            {
                return RegionKind.ENUM_ATTR_VALUE;
            }
            return RegionKind.GENERAL_ATTR_VALUE;
        }
        return RegionKind.GENERAL_ATTR_VALUE;
    }

    private static int skipQuoted(final String text, final int quoteStart, final int rangeEnd)
    {
        final char quote = text.charAt(quoteStart);
        int i = quoteStart + 1;
        while (i < rangeEnd)
        {
            final char c = text.charAt(i);
            if (c == '\\' && i + 1 < rangeEnd)
            {
                i += 2;
                continue;
            }
            if (c == quote)
            {
                return i + 1;
            }
            i++;
        }
        return rangeEnd;
    }

    private static int findClosingBracket(final String text, final int openBracket, final int rangeEnd)
    {
        int i = openBracket + 1;
        while (i < rangeEnd)
        {
            final char c = text.charAt(i);
            if (c == '"' || c == '\'')
            {
                i = skipQuoted(text, i, rangeEnd);
                continue;
            }
            if (c == ']')
            {
                return i;
            }
            i++;
        }
        return rangeEnd;
    }

    private static int findClosingParen(final String text, final int openParen, final int rangeEnd)
    {
        int depth = 1;
        int i = openParen + 1;
        while (i < rangeEnd)
        {
            final char c = text.charAt(i);
            if (c == '"' || c == '\'')
            {
                i = skipQuoted(text, i, rangeEnd);
                continue;
            }
            if (c == '(')
            {
                depth++;
            }
            else if (c == ')')
            {
                depth--;
                if (depth == 0)
                {
                    return i;
                }
            }
            i++;
        }
        return rangeEnd;
    }

    private static boolean isCssIdentifierChar(final char c)
    {
        return Character.isLetterOrDigit(c) || c == '-' || c == '_';
    }

    private static boolean isCssAttrNameChar(final char c)
    {
        return Character.isLetterOrDigit(c) || c == '-' || c == '_' || c == '|';
    }
}
