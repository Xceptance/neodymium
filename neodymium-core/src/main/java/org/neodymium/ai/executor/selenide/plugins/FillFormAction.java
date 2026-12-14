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
package org.neodymium.ai.executor.selenide.plugins;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.executor.selenide.SelenideElementFinder;
import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.WebElement;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.codeborne.selenide.Condition;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.SelenideElement;
import com.codeborne.selenide.ex.ElementNotFound;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Concrete action plugin executing FILL_FORM browser commands.
 * Sequentially populates multiple form fields (inputs, textareas, selects)
 * in a single atomic action during playback.
 *
 * @author AI-generated: Gemini 3.5 Pro
 * @author Xceptance GmbH 2026
 */
public final class FillFormAction implements BrowserActionPlugin
{
    private static final Logger LOGGER = LoggerFactory.getLogger(FillFormAction.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Set<String> NON_TEXT_INPUT_TYPES = Set.of(
        "file", "checkbox", "radio", "submit", "button", "reset", "image",
        "hidden", "range", "color", "number", "date", "time", "month", "week", "datetime-local"
    );

    /**
     * Constructs a FillFormAction.
     */
    public FillFormAction()
    {
    }

    /**
     * Represents a single field to be filled in a form.
     *
     * @param selector the target element selector
     * @param value the text or option value to fill
     * @param clearFirst whether to clear before typing
     */
    public record FormFieldEntry(String selector, String value, boolean clearFirst)
    {
    }

    @Override
    public void execute(final Action action) throws Exception
    {
        if (action == null)
        {
            return;
        }

        final List<FormFieldEntry> fields = extractFields(action);
        if (fields.isEmpty())
        {
            LOGGER.warn("FILL_FORM action contains no fields to populate: {}", action);
            return;
        }

        for (final FormFieldEntry field : fields)
        {
            if (field.selector() == null || field.selector().isBlank())
            {
                continue;
            }

            final SelenideElement el = SelenideElementFinder.findElement(field.selector());
            SelenideElementFinder.scrollIntoViewIfNeeded(el);

            fillElement(el, field.value(), field.clearFirst(), field.selector());
        }
    }

    public static void fillElement(final SelenideElement el, final String text, final boolean clearFirst)
    {
        fillElement(el, text, clearFirst, null);
    }

    public static void fillElement(
        final SelenideElement el,
        final String text,
        final boolean clearFirst,
        final String selector)
    {
        final String val = text != null ? text : "";
        final String tagName = el.getTagName() != null ? el.getTagName().toLowerCase() : "";

        if ("select".equals(tagName))
        {
            el.shouldBe(Condition.visible);
            if (!SelectAction.selectOptionFuzzy(el, val))
            {
                try
                {
                    el.selectOptionByValue(val);
                }
                catch (final Throwable e)
                {
                    el.selectOption(val);
                }
            }
            return;
        }

        final boolean isContentEditable = Boolean.TRUE.equals(Selenide.executeJavaScript(
            "return !!(arguments[0] && (arguments[0].isContentEditable === true || arguments[0].getAttribute('contenteditable') === 'true' || arguments[0].hasAttribute('contenteditable')));",
            el));

        if (isContentEditable)
        {
            el.shouldBe(Condition.visible);
            Selenide.executeJavaScript(
                "var el = arguments[0];"
                + "var clear = arguments[1];"
                + "el.focus();"
                + "if (clear) { el.innerHTML = ''; }"
                + "var range = document.createRange();"
                + "range.selectNodeContents(el);"
                + "range.collapse(false);"
                + "var sel = window.getSelection();"
                + "sel.removeAllRanges();"
                + "sel.addRange(range);",
                el, clearFirst);
            if (!val.isEmpty())
            {
                el.sendKeys(val);
            }
            Selenide.executeJavaScript(
                "arguments[0].dispatchEvent(new Event('input', { bubbles: true }));",
                el);
        }
        else
        {
            el.shouldBe(Condition.visible).shouldBe(Condition.editable);
            if (SelenideElementFinder.isUntargetedFocusTrapShim(el, selector))
            {
                throw new IllegalStateException(
                    "Selector '" + (selector != null ? selector : "") + "' only matched a hidden focus-trap shim element "
                    + "(aria-hidden='true', tabindex='-1', <=1px). Target the real interactive input.");
            }
            if (clearFirst)
            {
                try
                {
                    el.val(val);
                }
                catch (final Exception e)
                {
                    el.clear();
                    el.sendKeys(val);
                }
            }
            else
            {
                el.sendKeys(val);
            }
            if (!val.isEmpty() && !verifyAndFallbackInputValue(el, val))
            {
                throw new IllegalStateException(
                    "Input element remained empty after filling value (verify selector targets the real interactive input rather than a hidden or focus-trap shim).");
            }
        }
    }

    /**
     * Verifies that a non-empty value written into a text-entry {@code <input>} or {@code <textarea>} did not
     * silently result in an empty field. If the DOM {@code value} is confirmed empty ({@code ""}), retries once
     * with a non-polling focus click and native {@code sendKeys} (protecting against JS-value-only modes and
     * controlled/iframe inputs).
     *
     * @param el   the target Selenide element
     * @param text the non-empty text that was entered
     * @return {@code true} if the field now holds a non-empty value, is not a text-entry input, has an
     *         unreadable ({@code null}) value, or became stale due to page transition; {@code false} if the
     *         input is still attached and empty (or non-interactable) after retry
     */
    public static boolean verifyAndFallbackInputValue(final SelenideElement el, final String text)
    {
        if (el == null || text == null || text.isEmpty())
        {
            return true;
        }
        final String currentVal;
        try
        {
            final String tag = el.getTagName();
            if (!"input".equalsIgnoreCase(tag) && !"textarea".equalsIgnoreCase(tag))
            {
                return true;
            }
            if ("input".equalsIgnoreCase(tag))
            {
                final String rawType = el.getAttribute("type");
                final String normalizedType = rawType != null ? rawType.trim().toLowerCase(Locale.ROOT) : "";
                if (NON_TEXT_INPUT_TYPES.contains(normalizedType))
                {
                    return true;
                }
            }
            currentVal = readInputValue(el);
        }
        catch (final StaleElementReferenceException e)
        {
            // Element detached due to navigation or re-render; do not false-fail
            return true;
        }
        catch (final Exception | AssertionError t)
        {
            LOGGER.debug("Post-fill initial value check skipped due to driver error: {}", t.getMessage());
            return true;
        }

        if (currentVal == null || !currentVal.isEmpty())
        {
            return true;
        }

        LOGGER.debug("Input element value is empty after initial fill; retrying with focus click + native sendKeys.");
        WebElement rawEl = null;
        try
        {
            try
            {
                rawEl = el.toWebElement();
                if (rawEl != null)
                {
                    rawEl.click();
                }
                else
                {
                    el.click();
                }
            }
            catch (final StaleElementReferenceException e)
            {
                throw e;
            }
            catch (final Exception | AssertionError ignored)
            {
                LOGGER.debug("Optional focus click before fallback sendKeys failed (proceeding to sendKeys): {}", ignored.getMessage());
            }

            el.sendKeys(text);
        }
        catch (final StaleElementReferenceException e)
        {
            // Element detached due to navigation or re-render; do not false-fail
            return true;
        }
        catch (final Exception | AssertionError e)
        {
            LOGGER.debug("Fallback native sendKeys failed on empty input: {}", e.getMessage());
            return false;
        }

        try
        {
            final String retriedVal = readInputValueAfterRetry(el, rawEl);
            return retriedVal == null || !retriedVal.isEmpty();
        }
        catch (final StaleElementReferenceException | ElementNotFound e)
        {
            // Element unmounted or navigated away after sendKeys succeeded
            return true;
        }
        catch (final Exception | AssertionError e)
        {
            LOGGER.debug("Post-retry value readback failed after sendKeys succeeded: {}", e.getMessage());
            return false;
        }
    }

    private static String readInputValueAfterRetry(final SelenideElement el, final WebElement rawEl)
    {
        if (rawEl != null)
        {
            try
            {
                final String domVal = rawEl.getDomProperty("value");
                if (domVal != null)
                {
                    return domVal;
                }
            }
            catch (final StaleElementReferenceException e)
            {
                throw e;
            }
            catch (final Exception | AssertionError ignored)
            {
            }
            return rawEl.getAttribute("value");
        }
        return readInputValue(el);
    }

    private static String readInputValue(final SelenideElement el)
    {
        try
        {
            final String domVal = el.getDomProperty("value");
            if (domVal != null)
            {
                return domVal;
            }
        }
        catch (final StaleElementReferenceException e)
        {
            throw e;
        }
        catch (final Exception | AssertionError ignored)
        {
        }
        return el.getValue();
    }

    public static List<FormFieldEntry> extractFields(final Action action)
    {
        final List<FormFieldEntry> result = new ArrayList<>();

        // 1. From action parameters
        final Object paramFields = action.getParameters().get("fields");
        if (paramFields != null)
        {
            parseFieldsObject(paramFields, result);
            if (!result.isEmpty())
            {
                return result;
            }
        }

        // 2. From toolCall arguments
        if (action.getToolCall() != null && action.getToolCall().arguments() != null)
        {
            final JsonNode args = action.getToolCall().arguments();
            if (args.hasNonNull("fields"))
            {
                parseFieldsJsonNode(args.get("fields"), result);
                if (!result.isEmpty())
                {
                    return result;
                }
            }
        }

        // 3. From action value
        final Object val = action.getValue();
        if (val != null)
        {
            parseFieldsObject(val, result);
        }

        return result;
    }

    @SuppressWarnings("unchecked")
    private static void parseFieldsObject(final Object raw, final List<FormFieldEntry> out)
    {
        if (raw instanceof final JsonNode jsonNode)
        {
            parseFieldsJsonNode(jsonNode, out);
        }
        else if (raw instanceof final List<?> list)
        {
            for (final Object item : list)
            {
                if (item instanceof final Map<?, ?> map)
                {
                    final Object selObj = map.get("selector") != null ? map.get("selector") : map.get("target");
                    final String sel = selObj != null ? String.valueOf(selObj) : "";
                    final Object valObj = map.get("value") != null ? map.get("value") : map.get("text");
                    final String value = valObj != null ? String.valueOf(valObj) : "";
                    final boolean clear = !map.containsKey("clearFirst") || Boolean.parseBoolean(String.valueOf(map.get("clearFirst")));
                    if (!sel.isBlank())
                    {
                        out.add(new FormFieldEntry(sel, value, clear));
                    }
                }
                else if (item != null)
                {
                    try
                    {
                        final JsonNode node = MAPPER.valueToTree(item);
                        parseFieldsJsonNode(node, out);
                    }
                    catch (final Exception ignored)
                    {
                    }
                }
            }
        }
        else if (raw instanceof final Map<?, ?> map)
        {
            for (final Map.Entry<?, ?> entry : map.entrySet())
            {
                final String sel = String.valueOf(entry.getKey());
                final String value = String.valueOf(entry.getValue());
                if (!sel.isBlank())
                {
                    out.add(new FormFieldEntry(sel, value, true));
                }
            }
        }
        else if (raw instanceof final String str)
        {
            final String trimmed = str.trim();
            if (trimmed.startsWith("[") || trimmed.startsWith("{"))
            {
                try
                {
                    final JsonNode parsed = MAPPER.readTree(trimmed);
                    parseFieldsJsonNode(parsed, out);
                }
                catch (final Exception ignored)
                {
                }
            }
        }
    }

    public static void parseFieldsJsonNode(final JsonNode fieldsNode, final List<FormFieldEntry> out)
    {
        if (fieldsNode.isArray())
        {
            for (final JsonNode item : fieldsNode)
            {
                final String selector = item.hasNonNull("selector")
                        ? item.path("selector").asText()
                        : (item.hasNonNull("target") ? item.path("target").asText() : "");
                final String value = item.hasNonNull("value")
                        ? item.path("value").asText()
                        : (item.hasNonNull("text") ? item.path("text").asText() : "");
                final boolean clearFirst = !item.has("clearFirst") || item.path("clearFirst").asBoolean(true);

                if (!selector.isBlank())
                {
                    out.add(new FormFieldEntry(selector, value, clearFirst));
                }
            }
        }
        else if (fieldsNode.isObject())
        {
            final Iterator<Map.Entry<String, JsonNode>> it = fieldsNode.fields();
            while (it.hasNext())
            {
                final Map.Entry<String, JsonNode> entry = it.next();
                final String selector = entry.getKey();
                final String value = entry.getValue().asText();
                if (!selector.isBlank())
                {
                    out.add(new FormFieldEntry(selector, value, true));
                }
            }
        }
    }
}
