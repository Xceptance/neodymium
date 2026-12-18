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
 * Unit tests for {@link PlaywrightSelectorParser}, covering the 13 defect symptoms of DEF-20261013-1642.
 *
 * @author AI-generated: Gemini 3.8 Flash
 * @author Xceptance GmbH 2026
 */
public class PlaywrightSelectorParserTest
{
    @Test
    public void testVerlaLogoSelectorDoesNotBleedHtmlClass()
    {
        final String raw = "header.top-nav-bar a[href=\"index.html\"]:contains(\"VÉRLA\")";
        final SelectorChain chain = PlaywrightSelectorParser.parse(raw);

        Assertions.assertEquals(1, chain.getSteps().size());
        final SelectorStep step = chain.getSteps().get(0);
        Assertions.assertEquals(SelectorEngine.CSS, step.getEngine());

        final CssAst.Root css = (CssAst.Root) step.getParsed();
        Assertions.assertEquals(1, css.getSelectors().size());

        final CssAst.ComplexSelector complex = css.getSelectors().get(0);
        Assertions.assertEquals(2, complex.getCompounds().size());

        final CssAst.CompoundSelector anchor = complex.getCompounds().get(1);
        Assertions.assertEquals("a", anchor.getTagName());

        boolean hasHrefAttr = false;
        boolean hasHtmlClass = false;
        boolean hasContainsPseudo = false;

        for (final CssAst.SimpleSelector simple : anchor.getSimpleSelectors())
        {
            if (simple instanceof CssAst.AttributeSelector attr)
            {
                if ("href".equals(attr.getName()) && "index.html".equals(attr.getValue()))
                {
                    hasHrefAttr = true;
                }
            }
            if (simple instanceof CssAst.ClassSelector cls && "html".equals(cls.getClassName()))
            {
                hasHtmlClass = true;
            }
            if (simple instanceof CssAst.PseudoClassSelector pseudo && "contains".equals(pseudo.getName()))
            {
                hasContainsPseudo = true;
            }
        }

        Assertions.assertTrue(hasHrefAttr, "Attribute [href='index.html'] must be parsed");
        Assertions.assertTrue(hasContainsPseudo, "Pseudo :contains('VÉRLA') must be parsed");
        Assertions.assertFalse(hasHtmlClass, "Bogus .html class condition must NOT exist");
    }

    @Test
    public void testHashInAttributeIsNotParsedAsId()
    {
        final SelectorChain chain = PlaywrightSelectorParser.parse("a[href=\"#top\"]");
        final SelectorStep step = chain.getSteps().get(0);
        final CssAst.Root css = (CssAst.Root) step.getParsed();
        final CssAst.CompoundSelector compound = css.getSelectors().get(0).getCompounds().get(0);

        boolean hasIdSelector = false;
        boolean hasHrefAttr = false;

        for (final CssAst.SimpleSelector simple : compound.getSimpleSelectors())
        {
            if (simple instanceof CssAst.IdSelector)
            {
                hasIdSelector = true;
            }
            if (simple instanceof CssAst.AttributeSelector attr && "href".equals(attr.getName()) && "#top".equals(attr.getValue()))
            {
                hasHrefAttr = true;
            }
        }

        Assertions.assertTrue(hasHrefAttr, "href='#top' must be an attribute selector");
        Assertions.assertFalse(hasIdSelector, "href='#top' must NOT generate an IdSelector");
    }

    @Test
    public void testChainSeparatorInsideQuotesIsLiteral()
    {
        final SelectorChain chain = PlaywrightSelectorParser.parse("text=\"A >> B\"");
        Assertions.assertEquals(1, chain.getSteps().size());
        final SelectorStep step = chain.getSteps().get(0);
        Assertions.assertEquals(SelectorEngine.TEXT, step.getEngine());
        Assertions.assertEquals("\"A >> B\"", step.getBody());
    }

    @Test
    public void testAutomationIdInsideQuotesIsLiteral()
    {
        final SelectorChain chain = PlaywrightSelectorParser.parse("text=\"Open #xcode\"");
        Assertions.assertEquals(1, chain.getSteps().size());
        final SelectorStep step = chain.getSteps().get(0);
        Assertions.assertEquals(SelectorEngine.TEXT, step.getEngine());
        Assertions.assertEquals("\"Open #xcode\"", step.getBody());
    }

    @Test
    public void testHiddenInsideAttributeIsNotVisibilityFilter()
    {
        final SelectorChain chain = PlaywrightSelectorParser.parse("[title=\"mode:hidden\"]");
        final SelectorStep step = chain.getSteps().get(0);
        Assertions.assertEquals(SelectorEngine.CSS, step.getEngine());
        final CssAst.Root css = (CssAst.Root) step.getParsed();
        final CssAst.CompoundSelector compound = css.getSelectors().get(0).getCompounds().get(0);

        boolean hasTitleAttr = false;
        boolean hasPseudo = false;
        for (final CssAst.SimpleSelector s : compound.getSimpleSelectors())
        {
            if (s instanceof CssAst.AttributeSelector attr && "title".equals(attr.getName()) && "mode:hidden".equals(attr.getValue()))
            {
                hasTitleAttr = true;
            }
            if (s instanceof CssAst.PseudoClassSelector)
            {
                hasPseudo = true;
            }
        }

        Assertions.assertTrue(hasTitleAttr);
        Assertions.assertFalse(hasPseudo);
    }

    @Test
    public void testAttributeOperatorsParsedCorrectly()
    {
        final SelectorChain chain = PlaywrightSelectorParser.parse("a[href$='.pdf'][title*='Report'][data-rel~='external']");
        final CssAst.Root css = (CssAst.Root) chain.getSteps().get(0).getParsed();
        final CssAst.CompoundSelector compound = css.getSelectors().get(0).getCompounds().get(0);

        Assertions.assertEquals(3, compound.getSimpleSelectors().size());
        final CssAst.AttributeSelector a1 = (CssAst.AttributeSelector) compound.getSimpleSelectors().get(0);
        final CssAst.AttributeSelector a2 = (CssAst.AttributeSelector) compound.getSimpleSelectors().get(1);
        final CssAst.AttributeSelector a3 = (CssAst.AttributeSelector) compound.getSimpleSelectors().get(2);

        Assertions.assertEquals("$=", a1.getOperator());
        Assertions.assertEquals(".pdf", a1.getValue());
        Assertions.assertEquals("*=", a2.getOperator());
        Assertions.assertEquals("Report", a2.getValue());
        Assertions.assertEquals("~=", a3.getOperator());
        Assertions.assertEquals("external", a3.getValue());
    }

    @Test
    public void testUnknownPseudoClassThrowsActionableException()
    {
        final InvalidSelectorException ex = Assertions.assertThrows(
            InvalidSelectorException.class,
            () -> PlaywrightSelectorParser.parse("button:frobnicate")
        );
        Assertions.assertTrue(ex.getMessage().contains(":frobnicate"), "Error message should mention the unknown token");
    }

    @Test
    public void testUnclosedBracketThrowsException()
    {
        Assertions.assertThrows(
            InvalidSelectorException.class,
            () -> PlaywrightSelectorParser.parse("div[data-x=\"1\"")
        );
    }

    @Test
    public void testEnterFrameControlThrowsActionableException()
    {
        final InvalidSelectorException ex = Assertions.assertThrows(
            InvalidSelectorException.class,
            () -> PlaywrightSelectorParser.parse("internal:control=enter-frame")
        );
        Assertions.assertTrue(ex.getMessage().contains("enter-frame"), "Error should explain frame switching requirement");
    }

    @Test
    public void testCaptureIntermediateStep()
    {
        final SelectorChain chain = PlaywrightSelectorParser.parse("*css=article >> text=Hello");
        Assertions.assertEquals(2, chain.getSteps().size());
        Assertions.assertTrue(chain.hasCapture());
        Assertions.assertEquals(0, chain.getCapturedIndex());
        Assertions.assertTrue(chain.getSteps().get(0).isCaptured());
        Assertions.assertFalse(chain.getSteps().get(1).isCaptured());
    }

    @Test
    public void testLegacyXPathShorthands()
    {
        final SelectorChain chain1 = PlaywrightSelectorParser.parse("//button[@type='submit']");
        Assertions.assertEquals(SelectorEngine.XPATH, chain1.getSteps().get(0).getEngine());

        final SelectorChain chain2 = PlaywrightSelectorParser.parse("(//input)[1]");
        Assertions.assertEquals(SelectorEngine.XPATH, chain2.getSteps().get(0).getEngine());

        final SelectorChain chain3 = PlaywrightSelectorParser.parse("../div");
        Assertions.assertEquals(SelectorEngine.XPATH, chain3.getSteps().get(0).getEngine());
    }

    @Test
    public void testAutomationIdShorthandInCss()
    {
        final SelectorChain chain = PlaywrightSelectorParser.parse("div > #xc4o48u");
        final CssAst.Root css = (CssAst.Root) chain.getSteps().get(0).getParsed();
        final CssAst.CompoundSelector second = css.getSelectors().get(0).getCompounds().get(1);

        Assertions.assertEquals(1, second.getSimpleSelectors().size());
        final CssAst.IdSelector idSel = (CssAst.IdSelector) second.getSimpleSelectors().get(0);
        Assertions.assertEquals("xc4o48u", idSel.getId());
        Assertions.assertTrue(idSel.isAutomationId());
    }

    @Test
    public void testParseEscapedColonIdDescendantSelector()
    {
        final SelectorChain chain = PlaywrightSelectorParser.parse("#dialog\\:\\:r4r\\:\\:content input[name=\"email\"]");
        Assertions.assertEquals(1, chain.getSteps().size());
        Assertions.assertEquals(SelectorEngine.CSS, chain.getSteps().get(0).getEngine());

        final CssAst.Root css = (CssAst.Root) chain.getSteps().get(0).getParsed();
        Assertions.assertEquals(1, css.getSelectors().size());

        final CssAst.ComplexSelector complex = css.getSelectors().get(0);
        Assertions.assertEquals(2, complex.getCompounds().size());
        Assertions.assertEquals(List.of(CssAst.Combinator.DESCENDANT), complex.getCombinators());

        final CssAst.CompoundSelector dialogCompound = complex.getCompounds().get(0);
        Assertions.assertNull(dialogCompound.getTagName());
        Assertions.assertEquals(1, dialogCompound.getSimpleSelectors().size());
        final CssAst.IdSelector idSelector = (CssAst.IdSelector) dialogCompound.getSimpleSelectors().get(0);
        Assertions.assertEquals("dialog::r4r::content", idSelector.getId());
        Assertions.assertFalse(idSelector.isAutomationId());

        final CssAst.CompoundSelector inputCompound = complex.getCompounds().get(1);
        Assertions.assertEquals("input", inputCompound.getTagName());
        Assertions.assertEquals(1, inputCompound.getSimpleSelectors().size());
        final CssAst.AttributeSelector attrSelector = (CssAst.AttributeSelector) inputCompound.getSimpleSelectors().get(0);
        Assertions.assertEquals("name", attrSelector.getName());
        Assertions.assertEquals("=", attrSelector.getOperator());
        Assertions.assertEquals("email", attrSelector.getValue());
    }

    @Test
    public void testParseEscapedIdsClassesAttributesAndUnicodeEscapes()
    {
        assertSingleId("#field\\:\\:address", "field::address");
        assertSingleId("#select\\:\\:r50\\:\\:select", "select::r50::select");
        assertSingleId("#toast\\:toast\\:6f8ulgm", "toast:toast:6f8ulgm");
        assertSingleId("#\\:r0\\:", ":r0:");
        assertSingleId("#\\31 23", "123");

        final SelectorChain escapedXcChain = PlaywrightSelectorParser.parse("#xc1\\:foo");
        final CssAst.Root escapedXcCss = (CssAst.Root) escapedXcChain.getSteps().get(0).getParsed();
        final CssAst.IdSelector escapedXcId = (CssAst.IdSelector) escapedXcCss.getSelectors().get(0).getCompounds().get(0).getSimpleSelectors().get(0);
        Assertions.assertEquals("xc1:foo", escapedXcId.getId());
        Assertions.assertFalse(escapedXcId.isAutomationId(), "Escaped #xc1\\:foo must not be classified as a Neodymium automation ID");

        final SelectorChain classChain = PlaywrightSelectorParser.parse("div.md\\:grid-cols-2.w-1\\/2");
        final CssAst.Root classCss = (CssAst.Root) classChain.getSteps().get(0).getParsed();
        final CssAst.CompoundSelector divCompound = classCss.getSelectors().get(0).getCompounds().get(0);
        Assertions.assertEquals("div", divCompound.getTagName());
        Assertions.assertEquals(2, divCompound.getSimpleSelectors().size());
        Assertions.assertEquals("md:grid-cols-2", ((CssAst.ClassSelector) divCompound.getSimpleSelectors().get(0)).getClassName());
        Assertions.assertEquals("w-1/2", ((CssAst.ClassSelector) divCompound.getSimpleSelectors().get(1)).getClassName());

        final SelectorChain attrChain = PlaywrightSelectorParser.parse("div[xml\\:lang=\"en\"]");
        final CssAst.Root attrCss = (CssAst.Root) attrChain.getSteps().get(0).getParsed();
        final CssAst.CompoundSelector attrCompound = attrCss.getSelectors().get(0).getCompounds().get(0);
        Assertions.assertEquals("div", attrCompound.getTagName());
        final CssAst.AttributeSelector attrSel = (CssAst.AttributeSelector) attrCompound.getSimpleSelectors().get(0);
        Assertions.assertEquals("xml:lang", attrSel.getName());
        Assertions.assertEquals("=", attrSel.getOperator());
        Assertions.assertEquals("en", attrSel.getValue());
        Assertions.assertFalse(attrSel.isCaseInsensitive());
    }

    @Test
    public void testParseEscapedSelectorsWithPseudosAndChains()
    {
        final SelectorChain chained = PlaywrightSelectorParser.parse("#dialog\\:\\:r4r\\:\\:content >> button:visible");
        Assertions.assertEquals(2, chained.getSteps().size());
        Assertions.assertEquals(SelectorEngine.CSS, chained.getSteps().get(0).getEngine());
        Assertions.assertEquals(SelectorEngine.CSS, chained.getSteps().get(1).getEngine());
        final CssAst.Root firstCss = (CssAst.Root) chained.getSteps().get(0).getParsed();
        final CssAst.IdSelector firstId = (CssAst.IdSelector) firstCss.getSelectors().get(0).getCompounds().get(0).getSimpleSelectors().get(0);
        Assertions.assertEquals("dialog::r4r::content", firstId.getId());

        final SelectorChain hasChain = PlaywrightSelectorParser.parse("div:has(> #field\\:\\:address)");
        Assertions.assertEquals(1, hasChain.getSteps().size());
        final CssAst.Root hasCss = (CssAst.Root) hasChain.getSteps().get(0).getParsed();
        final CssAst.CompoundSelector hasDiv = hasCss.getSelectors().get(0).getCompounds().get(0);
        Assertions.assertEquals("div", hasDiv.getTagName());
        final CssAst.PseudoClassSelector hasPseudo = (CssAst.PseudoClassSelector) hasDiv.getSimpleSelectors().get(0);
        Assertions.assertEquals("has", hasPseudo.getName());
        Assertions.assertNotNull(hasPseudo.getArgument());

        final SelectorChain notChain = PlaywrightSelectorParser.parse("div:not(.md\\:hidden)");
        Assertions.assertEquals(1, notChain.getSteps().size());
        final CssAst.Root notCss = (CssAst.Root) notChain.getSteps().get(0).getParsed();
        final CssAst.CompoundSelector notDiv = notCss.getSelectors().get(0).getCompounds().get(0);
        Assertions.assertEquals("div", notDiv.getTagName());
        final CssAst.PseudoClassSelector notPseudo = (CssAst.PseudoClassSelector) notDiv.getSimpleSelectors().get(0);
        Assertions.assertEquals("not", notPseudo.getName());
        Assertions.assertNotNull(notPseudo.getArgument());
    }

    private static void assertSingleId(final String selector, final String expectedId)
    {
        final SelectorChain chain = PlaywrightSelectorParser.parse(selector);
        Assertions.assertEquals(1, chain.getSteps().size());
        Assertions.assertEquals(SelectorEngine.CSS, chain.getSteps().get(0).getEngine());

        final CssAst.Root css = (CssAst.Root) chain.getSteps().get(0).getParsed();
        Assertions.assertEquals(1, css.getSelectors().size());
        final CssAst.CompoundSelector compound = css.getSelectors().get(0).getCompounds().get(0);
        Assertions.assertNull(compound.getTagName());
        Assertions.assertEquals(1, compound.getSimpleSelectors().size());
        final CssAst.IdSelector idSelector = (CssAst.IdSelector) compound.getSimpleSelectors().get(0);
        Assertions.assertEquals(expectedId, idSelector.getId());
    }
}
