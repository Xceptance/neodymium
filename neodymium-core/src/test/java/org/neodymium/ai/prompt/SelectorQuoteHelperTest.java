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

import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.prompt.SelectorQuoteHelper.Span;

/**
 * Unit tests for {@link SelectorQuoteHelper} verifying selector quote/pseudo value-span lexing across
 * CSS attributes, XPath literals with doubled-quote escaping, Playwright {@code text=} / {@code text:}
 * engines vs SVG/CSS pseudo-classes ({@code text:visible}, {@code text:has-text(...)}), empty quotes,
 * chained {@code >>} segments, and unclosed parentheses.
 *
 * @author AI-generated: Claude Sonnet 4.6
 * @author Xceptance GmbH 2026
 */
public final class SelectorQuoteHelperTest
{
    private static List<String> extractSpanStrings(final String selector, final List<Span> spans)
    {
        return spans.stream()
            .map(span -> selector.substring(span.start(), span.end()))
            .toList();
    }

    @Test
    public void testCssAttributesAndEmptyQuotesWithoutXPathDoubledQuoteLeakage()
    {
        final String css = "input[placeholder=\"\"][aria-label=\"table\"][data-kind='desk']";
        final List<Span> spans = SelectorQuoteHelper.findValueSpans(css);
        Assertions.assertEquals(List.of("table", "desk"), extractSpanStrings(css, spans));

        final int tableStart = css.indexOf("table");
        Assertions.assertTrue(SelectorQuoteHelper.matchesExactValueSpan(spans, tableStart, tableStart + "table".length()));
        Assertions.assertFalse(SelectorQuoteHelper.matchesExactValueSpan(spans, tableStart, tableStart + "tab".length()));

        // Consecutive empty single-quoted attributes in CSS must NOT treat '' as an escaped XPath quote
        final String cssEmptySingle = "input[placeholder=''][aria-label='table']";
        final List<Span> singleSpans = SelectorQuoteHelper.findValueSpans(cssEmptySingle);
        Assertions.assertEquals(List.of("table"), extractSpanStrings(cssEmptySingle, singleSpans));
    }

    @Test
    public void testXPathLiteralsRespectDoubledQuotesAndXPathEngines()
    {
        final String xpath = "//button[normalize-space(.)='It''s a table' and @title=\"Say \"\"table\"\"\"]";
        final List<Span> spans = SelectorQuoteHelper.findValueSpans(xpath);
        Assertions.assertEquals(List.of("It''s a table", "Say \"\"table\"\""), extractSpanStrings(xpath, spans));

        final String explicitXPath = "xpath=//a[text()='' or @title='desk']";
        final List<Span> explicitSpans = SelectorQuoteHelper.findValueSpans(explicitXPath);
        Assertions.assertEquals(List.of("desk"), extractSpanStrings(explicitXPath, explicitSpans));
    }

    @Test
    public void testPlaywrightTextEnginesQuotedUnquotedAndSvgPseudoClasses()
    {
        // #1 / #2: unquoted and quoted Playwright text= and text: engines across >> chains
        final String pwTextEq = "div.card >> text=table";
        final List<Span> eqSpans = SelectorQuoteHelper.findValueSpans(pwTextEq);
        Assertions.assertEquals(List.of("table"), extractSpanStrings(pwTextEq, eqSpans));

        final String pwQuoted = "text=\"Say >> hello\" >> button:has-text('Confirm')";
        final List<Span> quotedSpans = SelectorQuoteHelper.findValueSpans(pwQuoted);
        Assertions.assertEquals(List.of("Say >> hello", "Confirm"), extractSpanStrings(pwQuoted, quotedSpans));

        final String pwTextColon = "div.list >> text:table >> span.badge";
        final List<Span> colonSpans = SelectorQuoteHelper.findValueSpans(pwTextColon);
        Assertions.assertEquals(List.of("table"), extractSpanStrings(pwTextColon, colonSpans));

        // #7: CSS pseudo-classes attached to SVG <text> element must NOT swallow rest of selector as text-engine value
        final String svgVisible = "svg >> text:visible";
        Assertions.assertTrue(SelectorQuoteHelper.findValueSpans(svgVisible).isEmpty(),
            "svg >> text:visible must treat :visible as CSS pseudo-class, not unquoted text engine");

        final String svgHasText = "svg >> text:has-text('Chart Label')";
        final List<Span> svgHasTextSpans = SelectorQuoteHelper.findValueSpans(svgHasText);
        Assertions.assertEquals(List.of("Chart Label"), extractSpanStrings(svgHasText, svgHasTextSpans));

        final String svgNth = "svg >> text:nth-match(1)";
        Assertions.assertTrue(SelectorQuoteHelper.findValueSpans(svgNth).isEmpty());
    }

    @Test
    public void testHasTextAndUnclosedParenChainHandling()
    {
        // #3 / #5: Quoted and unquoted :has-text(...)
        final String unquotedHasText = "button:has-text(Add to cart)";
        final List<Span> uSpans = SelectorQuoteHelper.findValueSpans(unquotedHasText);
        Assertions.assertEquals(List.of("Add to cart"), extractSpanStrings(unquotedHasText, uSpans));

        // #6: Unclosed paren or quote before >> must not swallow subsequent >> segments
        final String unclosedParenChain = "div:has-text(foo >> span:has-text(ok)";
        final List<Span> chainSpans = SelectorQuoteHelper.findValueSpans(unclosedParenChain);
        Assertions.assertEquals(List.of("ok"), extractSpanStrings(unclosedParenChain, chainSpans));

        final String quoteInUnclosedParen = "div:has-text(say \"unclosed) >> a[title=\"ok\"]";
        final List<Span> quoteChainSpans = SelectorQuoteHelper.findValueSpans(quoteInUnclosedParen);
        Assertions.assertEquals(List.of("say \"unclosed", "ok"), extractSpanStrings(quoteInUnclosedParen, quoteChainSpans));
    }

    @Test
    public void testNullAndEmptyInputsReturnEmptySpans()
    {
        Assertions.assertTrue(SelectorQuoteHelper.findValueSpans(null).isEmpty());
        Assertions.assertTrue(SelectorQuoteHelper.findValueSpans("").isEmpty());
        Assertions.assertTrue(SelectorQuoteHelper.findValueSpans("div.product > span.price").isEmpty());
        Assertions.assertFalse(SelectorQuoteHelper.matchesExactValueSpan(null, 0, 1));
    }

    @Test
    public void testStructuralEnumAttributesExcludedWhileUserTextAttributesPreserved()
    {
        final String cssStructural = "input[type='password'][autocomplete=\"current-password\"]";
        Assertions.assertTrue(SelectorQuoteHelper.findValueSpans(cssStructural).isEmpty(),
            "Structural enum attributes [type]/[autocomplete] must not be treated as parameterizable value spans");
        final List<Span> structuralSpans = SelectorQuoteHelper.findStructuralEnumAttributeSpans(cssStructural);
        Assertions.assertEquals(List.of("password", "current-password"), extractSpanStrings(cssStructural, structuralSpans));
        final int pwdStart = cssStructural.indexOf("password");
        Assertions.assertTrue(SelectorQuoteHelper.isWithinSpan(structuralSpans, pwdStart, pwdStart + "password".length()));

        final String cssMixed = "button[type='submit'][aria-label='submit'] >> input[type^='pass'][placeholder='search'] >> div[role='table']";
        Assertions.assertEquals(List.of("submit", "search"),
            extractSpanStrings(cssMixed, SelectorQuoteHelper.findValueSpans(cssMixed)));
        Assertions.assertEquals(List.of("submit", "pass", "table"),
            extractSpanStrings(cssMixed, SelectorQuoteHelper.findStructuralEnumAttributeSpans(cssMixed)));

        final String cssUserText = "input[value='submit'] >> text=\"submit\" >> button:has-text('submit')";
        Assertions.assertEquals(List.of("submit", "submit", "submit"),
            extractSpanStrings(cssUserText, SelectorQuoteHelper.findValueSpans(cssUserText)));
        Assertions.assertTrue(SelectorQuoteHelper.findStructuralEnumAttributeSpans(cssUserText).isEmpty());

        final String xpathStructural = "//input[@type='password']";
        Assertions.assertTrue(SelectorQuoteHelper.findValueSpans(xpathStructural).isEmpty());
        Assertions.assertEquals(List.of("password"),
            extractSpanStrings(xpathStructural, SelectorQuoteHelper.findStructuralEnumAttributeSpans(xpathStructural)));

        final String xpathMixed = "//button[@role='button' and @title='submit'] >> //button[text()='submit']";
        Assertions.assertEquals(List.of("submit", "submit"),
            extractSpanStrings(xpathMixed, SelectorQuoteHelper.findValueSpans(xpathMixed)));
        Assertions.assertEquals(List.of("button"),
            extractSpanStrings(xpathMixed, SelectorQuoteHelper.findStructuralEnumAttributeSpans(xpathMixed)));
    }

    @Test
    public void testNeodymiumTripleAngleFrameDelimiterWithXPathAndTextEngines()
    {
        final String frameXPathStructural = "#frame >>> //input[@type='password']";
        Assertions.assertTrue(SelectorQuoteHelper.findValueSpans(frameXPathStructural).isEmpty());
        Assertions.assertEquals(List.of("password"),
            extractSpanStrings(frameXPathStructural, SelectorQuoteHelper.findStructuralEnumAttributeSpans(frameXPathStructural)));

        final String frameXPathDoubledQuote = "#frame >>> //a[text()='O''Brien']";
        Assertions.assertEquals(List.of("O''Brien"),
            extractSpanStrings(frameXPathDoubledQuote, SelectorQuoteHelper.findValueSpans(frameXPathDoubledQuote)));

        final String frameTextEngine = "#frame >>> text=table";
        Assertions.assertEquals(List.of("table"),
            extractSpanStrings(frameTextEngine, SelectorQuoteHelper.findValueSpans(frameTextEngine)));

        final String nestedFrameTextEngine = "#frame1 >>> #frame2 >>> text=table";
        Assertions.assertEquals(List.of("table"),
            extractSpanStrings(nestedFrameTextEngine, SelectorQuoteHelper.findValueSpans(nestedFrameTextEngine)));

        final String textBeforeFrame = "text=foo >>> #btn";
        Assertions.assertEquals(List.of("foo"),
            extractSpanStrings(textBeforeFrame, SelectorQuoteHelper.findValueSpans(textBeforeFrame)));

        final String unclosedParenBeforeFrame = "div:has-text(unclosed >>> #frame2 >>> text=table";
        Assertions.assertEquals(List.of("table"),
            extractSpanStrings(unclosedParenBeforeFrame, SelectorQuoteHelper.findValueSpans(unclosedParenBeforeFrame)));

        final String frameCssExplicit = "#frame >>> css=input[type='password'][aria-label='table']";
        Assertions.assertEquals(List.of("table"),
            extractSpanStrings(frameCssExplicit, SelectorQuoteHelper.findValueSpans(frameCssExplicit)));
        Assertions.assertEquals(List.of("password"),
            extractSpanStrings(frameCssExplicit, SelectorQuoteHelper.findStructuralEnumAttributeSpans(frameCssExplicit)));
    }
}
