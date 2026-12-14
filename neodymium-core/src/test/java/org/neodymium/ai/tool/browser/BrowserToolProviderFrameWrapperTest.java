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
package org.neodymium.ai.tool.browser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.codeborne.selenide.SelenideElement;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.executor.selenide.frame.FrameContextManager;
import org.neodymium.ai.executor.selenide.plugins.FillFormAction;
import org.neodymium.ai.tool.AiTool;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolContext;
import org.neodymium.ai.tool.ToolDefinition;
import org.neodymium.ai.tool.ToolResult;
import org.openqa.selenium.StaleElementReferenceException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Browser-less tests for the frame decorators of {@link BrowserToolProvider}, using a recording fake tool
 * (no WebDriver is started, so frame entering is a no-op and only argument handling is verified).
 *
 * @author AI-generated: Claude Sonnet 5.5
 * @author Xceptance GmbH 2026
 */
public class BrowserToolProviderFrameWrapperTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final AtomicReference<JsonNode> seenArgs = new AtomicReference<>();

    @AfterEach
    public void tearDown()
    {
        FrameContextManager.resetActiveFramePath();
    }

    private AiTool fakeTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        schema.putObject("properties").putObject("selector").put("type", "string");
        final ToolDefinition def = new ToolDefinition("fake", "fake tool", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                BrowserToolProviderFrameWrapperTest.this.seenArgs.set(call.arguments());
                return new ToolResult(call.callId(), ToolResult.Status.SUCCESS, "{\"status\":\"SUCCESS\"}", Map.of(), Map.of());
            }
        };
    }

    @Test
    public void testExplicitFrameAndSelectorPrefixAreMergedAndStripped() throws Exception
    {
        final AiTool wrapped = BrowserToolProvider.wrapWithFrameSupport(fakeTool());
        final ObjectNode args = MAPPER.createObjectNode().put("frame", "#outer").put("selector", "#inner >>> #btn");

        final ToolResult result = wrapped.execute(new ToolCall("c1", "fake", args), null);

        assertEquals("#btn", this.seenArgs.get().path("selector").asText());
        assertEquals("#outer >>> #inner", MAPPER.readTree(result.content()).path("frame").asText());
        assertEquals("#inner >>> #btn", args.path("selector").asText(), "Original call arguments must not be mutated");
    }

    @Test
    public void testSelectorPrefixAloneBecomesFrame() throws Exception
    {
        final AiTool wrapped = BrowserToolProvider.wrapWithFrameSupport(fakeTool());
        final ObjectNode args = MAPPER.createObjectNode().put("selector", "#a >>> #b >>> #btn");

        final ToolResult result = wrapped.execute(new ToolCall("c2", "fake", args), null);

        assertEquals("#btn", this.seenArgs.get().path("selector").asText());
        assertEquals("#a >>> #b", MAPPER.readTree(result.content()).path("frame").asText());
    }

    @Test
    public void testNoFrameLeavesResultAndArgumentsUntouched() throws Exception
    {
        final AiTool wrapped = BrowserToolProvider.wrapWithFrameSupport(fakeTool());
        final ObjectNode args = MAPPER.createObjectNode().put("selector", "#btn");

        final ToolResult result = wrapped.execute(new ToolCall("c3", "fake", args), null);

        assertEquals("#btn", this.seenArgs.get().path("selector").asText());
        assertTrue(MAPPER.readTree(result.content()).path("frame").isMissingNode());
    }

    @Test
    public void testFrameParameterAdvertisedInSchema()
    {
        final AiTool wrapped = BrowserToolProvider.wrapWithFrameSupport(fakeTool());
        assertEquals("string", wrapped.getDefinition().parametersSchema().path("properties").path("frame").path("type").asText());
    }

    @Test
    public void testFrameResetToolClearsTrackedPathEvenOnFailure()
    {
        final AiTool failing = new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return fakeTool().getDefinition();
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                throw new IllegalStateException("boom");
            }
        };
        FrameContextManager.setActiveFramePath("#stale");

        final AiTool wrapped = BrowserToolProvider.wrapWithFrameReset(failing);
        try
        {
            wrapped.execute(new ToolCall("c4", "fake", MAPPER.createObjectNode()), null);
        }
        catch (final IllegalStateException expected)
        {
            assertEquals("boom", expected.getMessage());
        }
        catch (final Exception e)
        {
            throw new AssertionError(e);
        }
        assertNull(FrameContextManager.getActiveFramePath());
    }

    @Test
    public void testSourceAndTargetPrefixesAreBothStrippedAndMerged() throws Exception
    {
        final AiTool wrapped = BrowserToolProvider.wrapWithFrameSupport(fakeTool());
        final ObjectNode args = MAPPER.createObjectNode()
            .put("source", "#frame1 >>> #draggable")
            .put("target", "#frame1 >>> #dropzone");

        final ToolResult result = wrapped.execute(new ToolCall("c5", "fake", args), null);

        assertEquals("#draggable", this.seenArgs.get().path("source").asText());
        assertEquals("#dropzone", this.seenArgs.get().path("target").asText());
        assertEquals("#frame1", MAPPER.readTree(result.content()).path("frame").asText());
    }

    @Test
    public void testVerifyAndFallbackInputValueAcceptsFormattedNonEmptyValueWithoutRetry()
    {
        final AtomicInteger sendKeysCalls = new AtomicInteger(0);
        final SelenideElement input = mockSelenideInput("text", "4111 1111 1111 1111", false, false, false, false, sendKeysCalls, new AtomicBoolean(false));

        assertTrue(FillFormAction.verifyAndFallbackInputValue(input, "4111111111111111"));
        assertEquals(0, sendKeysCalls.get(), "No retry sendKeys should occur when input value is already non-empty");
    }

    @Test
    public void testVerifyAndFallbackInputValueRetriesWithClickAndSendKeysWhenEmpty()
    {
        final AtomicInteger sendKeysCalls = new AtomicInteger(0);
        final AtomicBoolean clicked = new AtomicBoolean(false);
        final SelenideElement input = mockSelenideInput("text", "", true, false, false, false, sendKeysCalls, clicked);

        assertTrue(FillFormAction.verifyAndFallbackInputValue(input, "4111111111111111"));
        assertTrue(clicked.get(), "Fallback retry must focus the input via click()");
        assertEquals(1, sendKeysCalls.get(), "Fallback retry must invoke sendKeys once");
    }

    @Test
    public void testVerifyAndFallbackInputValueReturnsFalseWhenStillEmptyAfterRetry()
    {
        final AtomicInteger sendKeysCalls = new AtomicInteger(0);
        final AtomicBoolean clicked = new AtomicBoolean(false);
        final SelenideElement input = mockSelenideInput("text", "", false, false, false, false, sendKeysCalls, clicked);

        assertFalse(FillFormAction.verifyAndFallbackInputValue(input, "4111111111111111"),
            "Must return false when input stays empty even after click + sendKeys retry");
        assertEquals(1, sendKeysCalls.get());
    }

    @Test
    public void testVerifyAndFallbackInputValueToleratesStaleElementAfterNavigation()
    {
        final AtomicInteger sendKeysCalls = new AtomicInteger(0);
        final SelenideElement staleInput = mockSelenideInput("text", "", false, true, false, false, sendKeysCalls, new AtomicBoolean(false));

        assertTrue(FillFormAction.verifyAndFallbackInputValue(staleInput, "4111111111111111"),
            "Stale element after page transition must not cause a false failure");
    }

    @Test
    public void testVerifyAndFallbackInputValueProceedsToSendKeysWhenClickThrowsAssertionError()
    {
        final AtomicInteger sendKeysCalls = new AtomicInteger(0);
        final AtomicBoolean clicked = new AtomicBoolean(false);
        final SelenideElement input = mockSelenideInput("text", "", true, false, true, false, sendKeysCalls, clicked);

        assertTrue(FillFormAction.verifyAndFallbackInputValue(input, "4111111111111111"),
            "AssertionError (UIAssertionError) during optional focus click must not skip fallback sendKeys");
        assertTrue(clicked.get());
        assertEquals(1, sendKeysCalls.get());
    }

    @Test
    public void testVerifyAndFallbackInputValueReturnsFalseWhenSendKeysThrowsAssertionError()
    {
        final AtomicInteger sendKeysCalls = new AtomicInteger(0);
        final AtomicBoolean clicked = new AtomicBoolean(false);
        final SelenideElement input = mockSelenideInput("text", "", false, false, false, true, sendKeysCalls, clicked);

        assertFalse(FillFormAction.verifyAndFallbackInputValue(input, "4111111111111111"),
            "AssertionError (UIAssertionError) during fallback sendKeys on confirmed-empty input must return false");
        assertEquals(1, sendKeysCalls.get());
    }

    @Test
    public void testVerifyAndFallbackInputValueSkipsNonTextAndUnreadableInputs()
    {
        final AtomicInteger fileSendKeys = new AtomicInteger(0);
        final AtomicBoolean fileClicked = new AtomicBoolean(false);
        final SelenideElement fileInput = mockSelenideInput("file", "", false, false, false, false, fileSendKeys, fileClicked);
        assertTrue(FillFormAction.verifyAndFallbackInputValue(fileInput, "/tmp/test.png"));
        assertFalse(fileClicked.get(), "Must never click file inputs during fallback");
        assertEquals(0, fileSendKeys.get());

        final AtomicInteger numberSendKeys = new AtomicInteger(0);
        final SelenideElement numberInput = mockSelenideInput("number", "", false, false, false, false, numberSendKeys, new AtomicBoolean(false));
        assertTrue(FillFormAction.verifyAndFallbackInputValue(numberInput, "abc"));
        assertEquals(0, numberSendKeys.get());

        final AtomicInteger nullValSendKeys = new AtomicInteger(0);
        final SelenideElement nullValInput = mockSelenideInput("text", null, false, false, false, false, nullValSendKeys, new AtomicBoolean(false));
        assertTrue(FillFormAction.verifyAndFallbackInputValue(nullValInput, "hello"));
        assertEquals(0, nullValSendKeys.get(), "Unreadable (null) value must not trigger duplicate sendKeys");
    }

    @Test
    public void testVerifyAndFallbackInputValueToleratesDetachedElementAfterSendKeys()
    {
        final AtomicInteger sendKeysCalls = new AtomicInteger(0);
        final AtomicReference<String> valueRef = new AtomicReference<>("");
        final AtomicBoolean detachedAfterSendKeys = new AtomicBoolean(false);
        final SelenideElement input = (SelenideElement) Proxy.newProxyInstance(
            BrowserToolProviderFrameWrapperTest.class.getClassLoader(),
            new Class<?>[] { SelenideElement.class },
            (proxy, method, args) ->
            {
                final String name = method.getName();
                if ("getTagName".equals(name))
                {
                    return "input";
                }
                if ("getAttribute".equals(name) && args != null && args.length == 1 && "type".equals(args[0]))
                {
                    return "text";
                }
                if ("getDomProperty".equals(name) || "getValue".equals(name))
                {
                    if (detachedAfterSendKeys.get())
                    {
                        throw new StaleElementReferenceException("unmounted after sendKeys");
                    }
                    return valueRef.get();
                }
                if ("toWebElement".equals(name))
                {
                    return null;
                }
                if ("sendKeys".equals(name))
                {
                    sendKeysCalls.incrementAndGet();
                    detachedAfterSendKeys.set(true);
                    return null;
                }
                return null;
            });

        assertTrue(FillFormAction.verifyAndFallbackInputValue(input, "4111111111111111"),
            "Element unmounting after fallback sendKeys succeeds must not be reported as failure");
        assertEquals(1, sendKeysCalls.get());
    }

    private static SelenideElement mockSelenideInput(
        final String inputType,
        final String initialValue,
        final boolean populateOnSendKeys,
        final boolean throwStale,
        final boolean throwAssertionOnClick,
        final boolean throwAssertionOnSendKeys,
        final AtomicInteger sendKeysCalls,
        final AtomicBoolean clicked)
    {
        final AtomicReference<String> valueRef = new AtomicReference<>(initialValue);
        return (SelenideElement) Proxy.newProxyInstance(
            BrowserToolProviderFrameWrapperTest.class.getClassLoader(),
            new Class<?>[] { SelenideElement.class },
            (proxy, method, args) ->
            {
                final String name = method.getName();
                if ("getTagName".equals(name))
                {
                    if (throwStale)
                    {
                        throw new StaleElementReferenceException("stale");
                    }
                    return "input";
                }
                if ("getAttribute".equals(name) && args != null && args.length == 1 && "type".equals(args[0]))
                {
                    return inputType;
                }
                if ("getDomProperty".equals(name) || "getValue".equals(name))
                {
                    if (throwStale)
                    {
                        throw new StaleElementReferenceException("stale");
                    }
                    return valueRef.get();
                }
                if ("toWebElement".equals(name))
                {
                    return null;
                }
                if ("click".equals(name))
                {
                    clicked.set(true);
                    if (throwAssertionOnClick)
                    {
                        throw new AssertionError("Simulated Selenide UIAssertionError on click interception");
                    }
                    return null;
                }
                if ("clear".equals(name))
                {
                    valueRef.set("");
                    return null;
                }
                if ("sendKeys".equals(name))
                {
                    sendKeysCalls.incrementAndGet();
                    if (throwAssertionOnSendKeys)
                    {
                        throw new AssertionError("Simulated Selenide UIAssertionError on non-interactable sendKeys");
                    }
                    if (populateOnSendKeys && args != null && args.length > 0 && args[0] instanceof final CharSequence[] seqs && seqs.length > 0)
                    {
                        valueRef.set(String.valueOf(seqs[0]));
                    }
                    return null;
                }
                return null;
            });
    }
}
