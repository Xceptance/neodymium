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
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Linear-time helper locating value spans inside selector strings:
 * single/double-quoted literals (handling CSS backslash escapes and XPath doubled-quote escapes while
 * keeping literal trailing backslashes in XPath), Playwright/Selenide {@code text=} / {@code text:}
 * engines (excluding CSS pseudo-classes after an SVG {@code text} tag selector), and unquoted
 * {@code :has-text(...)} / {@code :text(...)} / {@code :text-is(...)} pseudo-classes across {@code >>} and
 * Neodymium {@code >>>} frame-crossing delimiters, while separating
 * W3C HTML structural enum attribute spans (e.g. {@code [type='password']}, {@code [role='table']}).
 * Unquoted structural CSS/XPath tokens outside these spans are never treated as value spans.
 *
 * @author AI-generated: GPT-5.4
 * @author Xceptance GmbH 2026
 */
public final class SelectorQuoteHelper
{
    private static final Set<String> STRUCTURAL_ENUM_ATTRIBUTES = Set.of(
        "type", "role", "method", "autocomplete", "dir", "rel", "target", "inputmode", "scope",
        "aria-live", "aria-orientation", "aria-sort", "aria-haspopup", "aria-autocomplete", "aria-current");

    private static final String[] TEXT_ENGINE_PREFIXES =
    {
        "has-text*=", "has-text*:", "has-text=", "has-text:",
        "text*=", "text*:", "text=", "text:"
    };

    private static final String[] PSEUDO_TEXT_PREFIXES =
    {
        ":has-text(", ":text-is(", ":text("
    };

    private static final String[] CSS_PSEUDO_AFTER_TEXT_TAG =
    {
        "has-text", "text-is", "has", "text", "visible", "hidden", "enabled", "disabled",
        "checked", "hover", "focus", "active", "first-", "last-", "nth-", "not", "is", "where", "empty"
    };

    /**
     * Represents a value payload span {@code [start, end)} within a selector string.
     *
     * @param start inclusive start index of the payload text
     * @param end   exclusive end index of the payload text
     */
    public record Span(int start, int end)
    {
    }

    private SelectorQuoteHelper()
    {
    }

    /**
     * Scans a selector left-to-right in linear time and returns all quoted literal and text-engine value spans,
     * excluding W3C HTML structural enum attributes (e.g. {@code [type='...']}, {@code [role='...']}).
     *
     * @param selector selector string to inspect
     * @return immutable list of detected value spans in source order
     */
    public static List<Span> findValueSpans(final String selector)
    {
        if (selector == null || selector.isEmpty())
        {
            return Collections.emptyList();
        }
        final List<Span> spans = new ArrayList<>();
        scanSpans(selector, spans, null);
        return Collections.unmodifiableList(spans);
    }

    /**
     * Scans a selector left-to-right in linear time and returns quoted value spans belonging to W3C HTML
     * structural enum attributes (such as {@code [type='password']} or {@code [@role='table']}).
     *
     * @param selector selector string to inspect
     * @return immutable list of structural enum attribute value spans in source order
     */
    public static List<Span> findStructuralEnumAttributeSpans(final String selector)
    {
        if (selector == null || selector.isEmpty())
        {
            return Collections.emptyList();
        }
        final List<Span> spans = new ArrayList<>();
        scanSpans(selector, null, spans);
        return Collections.unmodifiableList(spans);
    }

    private static void scanSpans(
            final String selector,
            final List<Span> valueSpansOut,
            final List<Span> structuralEnumSpansOut)
    {
        final int len = selector.length();
        int i = 0;
        int unclosedSingleFrom = Integer.MAX_VALUE;
        int unclosedDoubleFrom = Integer.MAX_VALUE;
        int unclosedParenFrom = Integer.MAX_VALUE;
        boolean segmentEvaluated = false;
        boolean segmentXPath = false;
        boolean atSegmentStart = true;

        while (i < len)
        {
            if (!segmentEvaluated)
            {
                segmentXPath = isXPathPrefix(selector, i);
                segmentEvaluated = true;
            }

            if (selector.startsWith(">>", i))
            {
                i += selector.startsWith(">>>", i) ? 3 : 2;
                segmentEvaluated = false;
                atSegmentStart = true;
                unclosedParenFrom = Integer.MAX_VALUE;
                continue;
            }

            final char c = selector.charAt(i);
            if (Character.isWhitespace(c))
            {
                i++;
                continue;
            }

            final int textPrefixLen = atSegmentStart ? matchTextEnginePrefix(selector, i) : 0;
            atSegmentStart = false;

            if (!segmentXPath && c == '\\')
            {
                i += (i + 1 < len ? 2 : 1);
                continue;
            }

            if (c == '\'' || c == '"')
            {
                final int unclosedBound = c == '\'' ? unclosedSingleFrom : unclosedDoubleFrom;
                if (i >= unclosedBound)
                {
                    i++;
                    continue;
                }
                final int closeIdx = findClosingQuote(selector, i, c, segmentXPath);
                if (closeIdx > i)
                {
                    if (closeIdx > i + 1)
                    {
                        if (isStructuralEnumAttributeValue(selector, i, segmentXPath))
                        {
                            if (structuralEnumSpansOut != null)
                            {
                                structuralEnumSpansOut.add(new Span(i + 1, closeIdx));
                            }
                        }
                        else if (valueSpansOut != null)
                        {
                            valueSpansOut.add(new Span(i + 1, closeIdx));
                        }
                    }
                    i = closeIdx + 1;
                    continue;
                }
                if (c == '\'')
                {
                    unclosedSingleFrom = i;
                }
                else
                {
                    unclosedDoubleFrom = i;
                }
                i++;
                continue;
            }

            if (textPrefixLen > 0)
            {
                int payloadStart = i + textPrefixLen;
                while (payloadStart < len && Character.isWhitespace(selector.charAt(payloadStart)))
                {
                    payloadStart++;
                }
                if (payloadStart < len && (selector.charAt(payloadStart) == '\'' || selector.charAt(payloadStart) == '"'))
                {
                    i = payloadStart;
                    continue;
                }
                final int chainIdx = selector.indexOf(">>", payloadStart);
                final int rawEnd = chainIdx >= 0 ? chainIdx : len;
                int end = rawEnd;
                while (end > payloadStart && Character.isWhitespace(selector.charAt(end - 1)))
                {
                    end--;
                }
                if (end > payloadStart && valueSpansOut != null)
                {
                    valueSpansOut.add(new Span(payloadStart, end));
                }
                i = rawEnd;
                continue;
            }

            final int pseudoLen = matchPseudoTextPrefix(selector, i);
            if (pseudoLen > 0)
            {
                int argStart = i + pseudoLen;
                while (argStart < len && Character.isWhitespace(selector.charAt(argStart)))
                {
                    argStart++;
                }
                if (argStart < len && (selector.charAt(argStart) == '\'' || selector.charAt(argStart) == '"'))
                {
                    i = argStart;
                    continue;
                }
                if (i < unclosedParenFrom)
                {
                    final int closeParen = findClosingParen(selector, argStart, segmentXPath);
                    if (closeParen >= argStart)
                    {
                        int end = closeParen;
                        while (end > argStart && Character.isWhitespace(selector.charAt(end - 1)))
                        {
                            end--;
                        }
                        if (end > argStart && valueSpansOut != null)
                        {
                            valueSpansOut.add(new Span(argStart, end));
                        }
                        i = closeParen + 1;
                        continue;
                    }
                    unclosedParenFrom = i;
                }
                i += pseudoLen;
                continue;
            }

            i++;
        }
    }

    /**
     * Checks whether {@code [start, end)} matches an entire value span verbatim (not a partial substring).
     *
     * @param spans detected spans from {@link #findValueSpans(String)}
     * @param start inclusive start index
     * @param end   exclusive end index
     * @return true if {@code [start, end)} equals a span's exact bounds
     */
    public static boolean matchesExactValueSpan(final List<Span> spans, final int start, final int end)
    {
        if (spans == null || spans.isEmpty() || start < 0 || end <= start)
        {
            return false;
        }
        for (final Span span : spans)
        {
            if (start == span.start() && end == span.end())
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks whether {@code [start, end)} falls completely within any detected span in {@code spans}.
     *
     * @param spans detected spans (e.g. from {@link #findStructuralEnumAttributeSpans(String)})
     * @param start inclusive start index
     * @param end   exclusive end index
     * @return true if {@code [start, end)} is contained inside a span
     */
    public static boolean isWithinSpan(final List<Span> spans, final int start, final int end)
    {
        if (spans == null || spans.isEmpty() || start < 0 || end <= start)
        {
            return false;
        }
        for (final Span span : spans)
        {
            if (start >= span.start() && end <= span.end())
            {
                return true;
            }
        }
        return false;
    }

    private static boolean isStructuralEnumAttributeValue(
            final String selector,
            final int openQuoteIdx,
            final boolean isXPath)
    {
        int pos = openQuoteIdx - 1;
        while (pos >= 0 && Character.isWhitespace(selector.charAt(pos)))
        {
            pos--;
        }
        if (pos < 0 || selector.charAt(pos) != '=')
        {
            return false;
        }
        pos--;
        if (!isXPath && pos >= 0)
        {
            final char opPrefix = selector.charAt(pos);
            if (opPrefix == '~' || opPrefix == '|' || opPrefix == '^' || opPrefix == '$' || opPrefix == '*')
            {
                pos--;
            }
        }
        while (pos >= 0 && Character.isWhitespace(selector.charAt(pos)))
        {
            pos--;
        }
        final int nameEnd = pos + 1;
        while (pos >= 0 && isAttrNameChar(selector.charAt(pos)))
        {
            pos--;
        }
        final int nameStart = pos + 1;
        if (nameStart >= nameEnd)
        {
            return false;
        }
        while (pos >= 0 && Character.isWhitespace(selector.charAt(pos)))
        {
            pos--;
        }
        if (pos < 0)
        {
            return false;
        }
        if (isXPath ? selector.charAt(pos) != '@' : selector.charAt(pos) != '[')
        {
            return false;
        }
        return STRUCTURAL_ENUM_ATTRIBUTES.contains(selector.substring(nameStart, nameEnd).toLowerCase(Locale.ROOT));
    }

    private static boolean isAttrNameChar(final char c)
    {
        return (c >= 'a' && c <= 'z')
            || (c >= 'A' && c <= 'Z')
            || (c >= '0' && c <= '9')
            || c == '-'
            || c == '_';
    }

    static boolean isXPathPrefix(final String selector, final int segmentStart)
    {
        if (selector == null || segmentStart < 0 || segmentStart >= selector.length())
        {
            return false;
        }
        final int len = selector.length();
        int idx = segmentStart;
        while (idx < len && Character.isWhitespace(selector.charAt(idx)))
        {
            idx++;
        }
        if (idx >= len)
        {
            return false;
        }
        if (selector.charAt(idx) == '*')
        {
            idx++;
            while (idx < len && Character.isWhitespace(selector.charAt(idx)))
            {
                idx++;
            }
        }
        while (idx < len && selector.charAt(idx) == '(')
        {
            idx++;
            while (idx < len && Character.isWhitespace(selector.charAt(idx)))
            {
                idx++;
            }
        }
        return idx < len
            && (selector.charAt(idx) == '/'
                || selector.startsWith("./", idx)
                || selector.startsWith("..", idx)
                || selector.regionMatches(true, idx, "xpath=", 0, "xpath=".length())
                || selector.regionMatches(true, idx, "xpath:", 0, "xpath:".length()));
    }

    private static int findClosingQuote(final String selector, final int openIdx, final char quote, final boolean isXPath)
    {
        final int len = selector.length();
        int i = openIdx + 1;
        while (i < len)
        {
            final char c = selector.charAt(i);
            if (!isXPath && c == '\\')
            {
                i += (i + 1 < len ? 2 : 1);
                continue;
            }
            if (c == quote)
            {
                if (isXPath && i + 1 < len && selector.charAt(i + 1) == quote)
                {
                    i += 2;
                    continue;
                }
                return i;
            }
            i++;
        }
        return -1;
    }

    private static int findClosingParen(final String selector, final int argStart, final boolean isXPath)
    {
        final int len = selector.length();
        int depth = 1;
        int unclosedDoubleFrom = len;
        int i = argStart;
        while (i < len)
        {
            if (selector.startsWith(">>", i))
            {
                return -1;
            }
            final char c = selector.charAt(i);
            if (!isXPath && c == '\\')
            {
                i += (i + 1 < len ? 2 : 1);
                continue;
            }
            if (c == '"' && (i == argStart || !Character.isLetterOrDigit(selector.charAt(i - 1))) && i < unclosedDoubleFrom)
            {
                final int closeQuote = findClosingQuoteBeforeChain(selector, i, '"', isXPath);
                if (closeQuote > i)
                {
                    i = closeQuote + 1;
                    continue;
                }
                unclosedDoubleFrom = i;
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
        return -1;
    }

    private static int findClosingQuoteBeforeChain(
            final String selector,
            final int openIdx,
            final char quote,
            final boolean isXPath)
    {
        final int len = selector.length();
        int i = openIdx + 1;
        while (i < len)
        {
            if (selector.startsWith(">>", i))
            {
                return -1;
            }
            final char c = selector.charAt(i);
            if (!isXPath && c == '\\')
            {
                i += (i + 1 < len ? 2 : 1);
                continue;
            }
            if (c == quote)
            {
                if (isXPath && i + 1 < len && selector.charAt(i + 1) == quote)
                {
                    i += 2;
                    continue;
                }
                return i;
            }
            i++;
        }
        return -1;
    }

    private static int matchTextEnginePrefix(final String selector, final int idx)
    {
        final int len = selector.length();
        int pos = idx;
        if (pos < len && selector.charAt(pos) == '*')
        {
            pos++;
            while (pos < len && Character.isWhitespace(selector.charAt(pos)))
            {
                pos++;
            }
        }
        for (final String prefix : TEXT_ENGINE_PREFIXES)
        {
            if (selector.regionMatches(true, pos, prefix, 0, prefix.length()))
            {
                if ("text:".equals(prefix) && isCssPseudoAfterTextTag(selector, pos + prefix.length()))
                {
                    return 0;
                }
                return (pos + prefix.length()) - idx;
            }
        }
        return 0;
    }

    private static boolean isCssPseudoAfterTextTag(final String selector, final int afterColonIdx)
    {
        final int len = selector.length();
        for (final String pseudo : CSS_PSEUDO_AFTER_TEXT_TAG)
        {
            if (selector.regionMatches(true, afterColonIdx, pseudo, 0, pseudo.length()))
            {
                if (pseudo.endsWith("-"))
                {
                    return true;
                }
                final int nextIdx = afterColonIdx + pseudo.length();
                if (nextIdx >= len)
                {
                    return true;
                }
                final char nextCh = selector.charAt(nextIdx);
                if (nextCh == '(' || nextCh == '[' || nextCh == '.' || nextCh == '#'
                    || nextCh == '>' || nextCh == ':' || Character.isWhitespace(nextCh))
                {
                    return true;
                }
            }
        }
        return false;
    }

    private static int matchPseudoTextPrefix(final String selector, final int idx)
    {
        for (final String prefix : PSEUDO_TEXT_PREFIXES)
        {
            if (selector.regionMatches(true, idx, prefix, 0, prefix.length()))
            {
                return prefix.length();
            }
        }
        return 0;
    }
}
