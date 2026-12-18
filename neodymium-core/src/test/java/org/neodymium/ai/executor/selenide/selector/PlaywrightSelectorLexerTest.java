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
package org.neodymium.ai.executor.selenide.selector;

import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.InvalidSelectorException;

/**
 * Unit tests for {@link PlaywrightSelectorLexer}.
 *
 * @author AI-generated: Gemini 3.8 Flash
 * @author Xceptance GmbH 2026
 */
public class PlaywrightSelectorLexerTest
{
    @Test
    public void testSplitSimpleClauses()
    {
        final List<String> clauses = PlaywrightSelectorLexer.splitClauses("header >> a");
        Assertions.assertEquals(List.of("header", "a"), clauses);
    }

    @Test
    public void testSplitClausesWithCapture()
    {
        final List<String> clauses = PlaywrightSelectorLexer.splitClauses("*css=article >> text=Hello");
        Assertions.assertEquals(List.of("*css=article", "text=Hello"), clauses);
    }

    @Test
    public void testSplitClausesIgnoresArrowInsideDoubleQuotes()
    {
        final List<String> clauses = PlaywrightSelectorLexer.splitClauses("text=\"A >> B\"");
        Assertions.assertEquals(List.of("text=\"A >> B\""), clauses);
    }

    @Test
    public void testSplitClausesIgnoresArrowInsideSingleQuotes()
    {
        final List<String> clauses = PlaywrightSelectorLexer.splitClauses("button:has-text('Submit >> Next')");
        Assertions.assertEquals(List.of("button:has-text('Submit >> Next')"), clauses);
    }

    @Test
    public void testSplitClausesIgnoresArrowInsideBrackets()
    {
        final List<String> clauses = PlaywrightSelectorLexer.splitClauses("div[data-flow=\"step1 >> step2\"] >> span");
        Assertions.assertEquals(List.of("div[data-flow=\"step1 >> step2\"]", "span"), clauses);
    }

    @Test
    public void testSplitClausesIgnoresArrowInsideParentheses()
    {
        final List<String> clauses = PlaywrightSelectorLexer.splitClauses("div:has(span >> b) >> p");
        Assertions.assertEquals(List.of("div:has(span >> b)", "p"), clauses);
    }

    @Test
    public void testSplitClausesIgnoresArrowInsideRegex()
    {
        final List<String> clauses = PlaywrightSelectorLexer.splitClauses("text=/\\d+ >> \\w+/ >> button");
        Assertions.assertEquals(List.of("text=/\\d+ >> \\w+/", "button"), clauses);
    }

    @Test
    public void testTokenizeCssWithAttributeAndPseudo()
    {
        final String selector = "header.top-nav-bar a[href=\"index.html\"]:contains(\"VÉRLA\")";
        final List<PlaywrightSelectorLexer.Token> tokens = PlaywrightSelectorLexer.tokenize(selector);

        Assertions.assertFalse(tokens.isEmpty());
        // Verify tokens preserve quotes and don't treat .html as a class
        boolean sawIndexHtmlAttr = false;
        boolean sawHtmlClass = false;
        for (final PlaywrightSelectorLexer.Token token : tokens)
        {
            if (token.type() == PlaywrightSelectorLexer.TokenType.STRING && "index.html".equals(token.value()))
            {
                sawIndexHtmlAttr = true;
            }
            if (token.type() == PlaywrightSelectorLexer.TokenType.CLASS && "html".equals(token.value()))
            {
                sawHtmlClass = true;
            }
        }
        Assertions.assertTrue(sawIndexHtmlAttr, "Should have found 'index.html' string token");
        Assertions.assertFalse(sawHtmlClass, "Should NOT have found 'html' as a class token");
    }

    @Test
    public void testTokenizeHashInAttributeIsNotId()
    {
        final String selector = "a[href=\"#top\"]";
        final List<PlaywrightSelectorLexer.Token> tokens = PlaywrightSelectorLexer.tokenize(selector);

        boolean sawTopId = false;
        for (final PlaywrightSelectorLexer.Token token : tokens)
        {
            if (token.type() == PlaywrightSelectorLexer.TokenType.HASH && "top".equals(token.value()))
            {
                sawTopId = true;
            }
        }
        Assertions.assertFalse(sawTopId, "Should NOT parse #top inside attribute as an ID token");
    }

    @Test
    public void testTokenizeEscapedColonIds()
    {
        final List<PlaywrightSelectorLexer.Token> tokens = PlaywrightSelectorLexer.tokenize("#dialog\\:\\:r4r\\:\\:content input[name=\"email\"]");
        Assertions.assertEquals(9, tokens.size());

        final PlaywrightSelectorLexer.Token idToken = tokens.get(0);
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.HASH, idToken.type());
        Assertions.assertEquals("dialog::r4r::content", idToken.value());
        Assertions.assertEquals(0, idToken.startPos());
        Assertions.assertEquals(25, idToken.endPos());

        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.COMBINATOR, tokens.get(1).type());
        Assertions.assertEquals(" ", tokens.get(1).value());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.TAG, tokens.get(2).type());
        Assertions.assertEquals("input", tokens.get(2).value());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.LBRACKET, tokens.get(3).type());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.TAG, tokens.get(4).type());
        Assertions.assertEquals("name", tokens.get(4).value());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.ATTR_OP, tokens.get(5).type());
        Assertions.assertEquals("=", tokens.get(5).value());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.STRING, tokens.get(6).type());
        Assertions.assertEquals("email", tokens.get(6).value());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.RBRACKET, tokens.get(7).type());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.EOF, tokens.get(8).type());

        for (final PlaywrightSelectorLexer.Token token : tokens)
        {
            Assertions.assertNotEquals(PlaywrightSelectorLexer.TokenType.PSEUDO, token.type(),
                    "Escaped colons in ID must not produce PSEUDO tokens");
        }

        assertSingleIdentToken("#field\\:\\:address", PlaywrightSelectorLexer.TokenType.HASH, "field::address");
        assertSingleIdentToken("#select\\:\\:r50\\:\\:select", PlaywrightSelectorLexer.TokenType.HASH, "select::r50::select");
        assertSingleIdentToken("#toast\\:toast\\:6f8ulgm", PlaywrightSelectorLexer.TokenType.HASH, "toast:toast:6f8ulgm");
        assertSingleIdentToken("#\\:r0\\:", PlaywrightSelectorLexer.TokenType.HASH, ":r0:");
    }

    @Test
    public void testTokenizeEscapedClassSelectors()
    {
        assertSingleIdentToken(".md\\:grid-cols-2", PlaywrightSelectorLexer.TokenType.CLASS, "md:grid-cols-2");
        assertSingleIdentToken(".w-1\\/2", PlaywrightSelectorLexer.TokenType.CLASS, "w-1/2");
        assertSingleIdentToken(".btn\\.primary", PlaywrightSelectorLexer.TokenType.CLASS, "btn.primary");
        assertSingleIdentToken(".text-\\[\\#ff0000\\]", PlaywrightSelectorLexer.TokenType.CLASS, "text-[#ff0000]");
    }

    @Test
    public void testTokenizeEscapedTagAndAttributeIdentifiers()
    {
        final List<PlaywrightSelectorLexer.Token> attrTokens = PlaywrightSelectorLexer.tokenize("div[xml\\:lang=\"en\"]");
        Assertions.assertEquals(7, attrTokens.size());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.TAG, attrTokens.get(0).type());
        Assertions.assertEquals("div", attrTokens.get(0).value());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.LBRACKET, attrTokens.get(1).type());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.TAG, attrTokens.get(2).type());
        Assertions.assertEquals("xml:lang", attrTokens.get(2).value());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.ATTR_OP, attrTokens.get(3).type());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.STRING, attrTokens.get(4).type());
        Assertions.assertEquals("en", attrTokens.get(4).value());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.RBRACKET, attrTokens.get(5).type());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.EOF, attrTokens.get(6).type());

        final List<PlaywrightSelectorLexer.Token> unquotedAttrTokens = PlaywrightSelectorLexer.tokenize("[data-key=foo\\:bar]");
        Assertions.assertEquals(6, unquotedAttrTokens.size());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.LBRACKET, unquotedAttrTokens.get(0).type());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.TAG, unquotedAttrTokens.get(1).type());
        Assertions.assertEquals("data-key", unquotedAttrTokens.get(1).value());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.ATTR_OP, unquotedAttrTokens.get(2).type());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.TAG, unquotedAttrTokens.get(3).type());
        Assertions.assertEquals("foo:bar", unquotedAttrTokens.get(3).value());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.RBRACKET, unquotedAttrTokens.get(4).type());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.EOF, unquotedAttrTokens.get(5).type());

        assertSingleIdentToken("svg\\:path", PlaywrightSelectorLexer.TokenType.TAG, "svg:path");

        final List<PlaywrightSelectorLexer.Token> hexLeadAttrTokens = PlaywrightSelectorLexer.tokenize("[\\31 a=\"x\"]");
        Assertions.assertEquals(6, hexLeadAttrTokens.size());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.LBRACKET, hexLeadAttrTokens.get(0).type());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.TAG, hexLeadAttrTokens.get(1).type());
        Assertions.assertEquals("1a", hexLeadAttrTokens.get(1).value());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.ATTR_OP, hexLeadAttrTokens.get(2).type());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.STRING, hexLeadAttrTokens.get(3).type());
        Assertions.assertEquals("x", hexLeadAttrTokens.get(3).value());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.RBRACKET, hexLeadAttrTokens.get(4).type());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.EOF, hexLeadAttrTokens.get(5).type());
    }

    @Test
    public void testTokenizeCssUnicodeHexEscapes()
    {
        assertSingleIdentToken("#\\31 23", PlaywrightSelectorLexer.TokenType.HASH, "123");
        assertSingleIdentToken("#\\3a r0\\3a ", PlaywrightSelectorLexer.TokenType.HASH, ":r0:");
        assertSingleIdentToken(".\\32 xl\\:block", PlaywrightSelectorLexer.TokenType.CLASS, "2xl:block");
        assertSingleIdentToken("#foo\\3a\\3a bar", PlaywrightSelectorLexer.TokenType.HASH, "foo::bar");
        assertSingleIdentToken("#\\0 ", PlaywrightSelectorLexer.TokenType.HASH, "\uFFFD");
        assertSingleIdentToken("#\\110000 ", PlaywrightSelectorLexer.TokenType.HASH, "\uFFFD");
        assertSingleIdentToken("#\\d800 ", PlaywrightSelectorLexer.TokenType.HASH, "\uFFFD");
        assertSingleIdentToken("#\\1f600 ", PlaywrightSelectorLexer.TokenType.HASH, "\uD83D\uDE00");
        assertSingleIdentToken("#\\31\r\n23", PlaywrightSelectorLexer.TokenType.HASH, "123");

        final List<PlaywrightSelectorLexer.Token> twoSpacesTokens = PlaywrightSelectorLexer.tokenize("#\\31  span");
        Assertions.assertEquals(4, twoSpacesTokens.size());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.HASH, twoSpacesTokens.get(0).type());
        Assertions.assertEquals("1", twoSpacesTokens.get(0).value());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.COMBINATOR, twoSpacesTokens.get(1).type());
        Assertions.assertEquals(" ", twoSpacesTokens.get(1).value());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.TAG, twoSpacesTokens.get(2).type());
        Assertions.assertEquals("span", twoSpacesTokens.get(2).value());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.EOF, twoSpacesTokens.get(3).type());
    }

    @Test
    public void testTokenizeInvalidBackslashEscapesThrowInvalidSelectorException()
    {
        final String[] invalidSelectors = {
            "#foo\\",
            ".bar\\",
            "div\\",
            "#foo\\\nbar",
            "#foo\\\rbar",
            "#foo\\\fbar",
            "\\",
            ":\\"
        };

        for (final String selector : invalidSelectors)
        {
            Assertions.assertThrows(
                InvalidSelectorException.class,
                () -> PlaywrightSelectorLexer.tokenize(selector),
                "Invalid escape must throw InvalidSelectorException for: " + selector
            );
        }
    }

    private static void assertSingleIdentToken(final String selector, final PlaywrightSelectorLexer.TokenType expectedType, final String expectedValue)
    {
        final List<PlaywrightSelectorLexer.Token> tokens = PlaywrightSelectorLexer.tokenize(selector);
        Assertions.assertEquals(2, tokens.size(), "Expected single token + EOF for selector: " + selector);
        Assertions.assertEquals(expectedType, tokens.get(0).type());
        Assertions.assertEquals(expectedValue, tokens.get(0).value());
        Assertions.assertEquals(PlaywrightSelectorLexer.TokenType.EOF, tokens.get(1).type());
    }
}
