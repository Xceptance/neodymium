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
package org.neodymium.ai.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.codeborne.selenide.WebDriverRunner;

import org.neodymium.ai.tool.browser.BrowserToolProvider;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Universal, domain-neutral DOM inspector extracting structural metadata for visible HTML5
 * {@code :invalid} form controls ({@code input}, {@code select}, {@code textarea}) to ground
 * Visual Root Cause Analysis (RCA) when native browser validation tooltips obscure labels.
 * <p>
 * Security invariant: input values ({@code .value}, {@code .defaultValue}, value attributes,
 * and nested form-control text inside wrapping labels) are never read or serialized. When
 * {@code validity.typeMismatch} is active (for example, Chromium {@code input[type="email"]} /
 * {@code input[type="url"]} messages that echo typed input verbatim), {@code validationMessage}
 * is suppressed and {@code validity=typeMismatch} is emitted instead.
 * </p>
 *
 * @author AI-generated: Orchestrator (Neon)
 * @author Xceptance GmbH 2026
 */
public final class DomFormValidationInspector
{
    private static final Logger LOGGER = LoggerFactory.getLogger(DomFormValidationInspector.class);

    /** Default maximum number of visible invalid controls reported to Visual RCA. */
    public static final int DEFAULT_MAX_CONTROLS = 5;

    /** Maximum character length for any single metadata attribute after whitespace normalization. */
    private static final int MAX_FIELD_LENGTH = 200;

    /** Maximum number of visible candidate controls collected before prioritizing and slicing. */
    private static final int MAX_SCAN_ELEMENTS = 200;

    /**
     * Universal browser-side script inspecting visible {@code :invalid} controls without ever
     * accessing control values or nested form-control text.
     */
    static final String INSPECT_INVALID_CONTROLS_SCRIPT = """
        const MAX_SCAN = %d;
        const limit = (typeof arguments[0] === 'number' && arguments[0] > 0) ? Math.floor(arguments[0]) : %d;
        const SKIP_TAGS = { INPUT: true, SELECT: true, TEXTAREA: true, BUTTON: true, SCRIPT: true, STYLE: true, NOSCRIPT: true };
        const BLOCK_TAGS = {
          ADDRESS: true, ARTICLE: true, ASIDE: true, BLOCKQUOTE: true, BR: true, DD: true,
          DIV: true, DL: true, DT: true, FIELDSET: true, FIGCAPTION: true, FIGURE: true,
          FOOTER: true, FORM: true, H1: true, H2: true, H3: true, H4: true, H5: true, H6: true,
          HEADER: true, HR: true, LI: true, MAIN: true, NAV: true, OL: true, P: true,
          PRE: true, SECTION: true, TABLE: true, TD: true, TH: true, TR: true, UL: true
        };

        function extractSafeText(root) {
          if (!root) {
            return '';
          }
          const parts = [];
          function walk(node) {
            if (!node) {
              return;
            }
            if (node.nodeType === 3) {
              if (node.data) {
                parts.push(node.data);
              }
              return;
            }
            if (node.nodeType === 1 || node.nodeType === 11) {
              let isBlock = false;
              if (node.nodeType === 1) {
                const tag = (node.tagName || '').toUpperCase();
                if (SKIP_TAGS[tag]) {
                  return;
                }
                isBlock = Boolean(BLOCK_TAGS[tag]);
                if (isBlock) {
                  parts.push(' ');
                }
              }
              const children = node.childNodes;
              for (let i = 0; i < children.length; i++) {
                walk(children[i]);
              }
              if (isBlock) {
                parts.push(' ');
              }
            }
          }
          walk(root);
          return parts.join('').replace(/\\s+/g, ' ').trim();
        }

        const vw = window.innerWidth || (document.documentElement && document.documentElement.clientWidth) || 0;
        const vh = window.innerHeight || (document.documentElement && document.documentElement.clientHeight) || 0;

        function getVisibleRect(el) {
          if (!el || el.disabled || el.hidden || el.willValidate === false) {
            return null;
          }
          const tag = (el.tagName || '').toUpperCase();
          if (tag === 'INPUT' && ((el.type || el.getAttribute('type') || '').toLowerCase() === 'hidden')) {
            return null;
          }
          try {
            if (typeof el.checkVisibility === 'function' && !el.checkVisibility({ checkOpacity: true, checkVisibilityCSS: true })) {
              return null;
            }
          } catch (e) {
            // Ignore checkVisibility errors on unusual DOM nodes
          }
          try {
            const style = window.getComputedStyle(el);
            if (!style || style.display === 'none' || style.visibility === 'hidden' || style.visibility === 'collapse' || parseFloat(style.opacity) === 0) {
              return null;
            }
          } catch (e) {
            // Ignore computed style lookup failures
          }
          try {
            const rect = el.getBoundingClientRect();
            if (!rect || rect.width <= 0 || rect.height <= 0) {
              return null;
            }
            return rect;
          } catch (e) {
            return null;
          }
        }

        function resolveLabel(el) {
          try {
            if (el.labels && el.labels.length > 0) {
              const collected = [];
              for (let i = 0; i < el.labels.length; i++) {
                const text = extractSafeText(el.labels[i]);
                if (text) {
                  collected.push(text);
                }
              }
              if (collected.length > 0) {
                return collected.join(', ');
              }
            }
          } catch (e) {
            // Ignore el.labels access errors
          }
          if (el.id) {
            try {
              const escapedId = (window.CSS && typeof window.CSS.escape === 'function')
                ? window.CSS.escape(el.id)
                : el.id.replace(/["\\\\]/g, '\\\\$&');
              const forLabels = document.querySelectorAll('label[for="' + escapedId + '"]');
              const collected = [];
              for (let i = 0; i < forLabels.length; i++) {
                const text = extractSafeText(forLabels[i]);
                if (text) {
                  collected.push(text);
                }
              }
              if (collected.length > 0) {
                return collected.join(', ');
              }
            } catch (e) {
              // Ignore selector fallback errors
            }
          }
          try {
            const labelledBy = el.getAttribute('aria-labelledby');
            if (labelledBy && labelledBy.trim()) {
              const ids = labelledBy.trim().split(/\\s+/);
              const collected = [];
              for (let i = 0; i < ids.length; i++) {
                const ref = document.getElementById(ids[i]);
                const text = extractSafeText(ref);
                if (text) {
                  collected.push(text);
                }
              }
              if (collected.length > 0) {
                return collected.join(' ');
              }
            }
          } catch (e) {
            // Ignore aria-labelledby resolution errors
          }
          try {
            const ariaLabel = el.getAttribute('aria-label');
            if (ariaLabel && ariaLabel.trim()) {
              return ariaLabel.replace(/\\s+/g, ' ').trim();
            }
          } catch (e) {
            // Ignore aria-label access errors
          }
          return '';
        }

        function isInViewport(rect) {
          return Boolean(rect && rect.bottom > 0 && rect.right > 0 && rect.top < vh && rect.left < vw);
        }

        const selector = 'input:invalid, select:invalid, textarea:invalid';
        let activeEl = null;
        try {
          activeEl = document.activeElement;
        } catch (e) {
          activeEl = null;
        }

        const seen = new Set();
        const radioGroups = new Map();
        const candidates = [];
        let order = 0;

        function addCandidate(el, knownUserInvalid) {
          if (!el || seen.has(el)) {
            return;
          }

          const tag = (el.tagName || '').toLowerCase();
          const type = tag === 'input' ? ((el.type || el.getAttribute('type') || 'text').toLowerCase()) : '';
          const name = el.getAttribute('name') || el.name || '';
          const isNamedRadio = (tag === 'input' && type === 'radio' && Boolean(name));
          const radioScope = isNamedRadio ? (el.form || document) : null;
          let radioByName = isNamedRadio ? radioGroups.get(radioScope) : null;
          const existingRadio = (radioByName && radioByName.has(name)) ? radioByName.get(name) : null;

          if (candidates.length >= MAX_SCAN && !existingRadio) {
            return;
          }

          seen.add(el);
          const rect = getVisibleRect(el);
          if (!rect) {
            return;
          }

          let userInvalid = false;
          if (knownUserInvalid === true) {
            userInvalid = true;
          } else if (knownUserInvalid !== false) {
            try {
              userInvalid = el.matches(':user-invalid');
            } catch (e) {
              // :user-invalid may be unsupported in older browsers
            }
          }
          const inViewport = isInViewport(rect);
          const noValidate = Boolean(el.form && el.form.noValidate);

          let priority = 4;
          if (el === activeEl) {
            priority = 0;
          } else if (userInvalid && inViewport) {
            priority = 1;
          } else if (userInvalid) {
            priority = 2;
          } else if (inViewport && !noValidate) {
            priority = 3;
          }

          if (existingRadio) {
            if (priority < existingRadio.priority) {
              existingRadio.el = el;
              existingRadio.priority = priority;
              existingRadio.userInvalid = userInvalid;
              existingRadio.inViewport = inViewport;
            }
            return;
          }

          const entry = {
            el: el,
            priority: priority,
            order: order++,
            userInvalid: userInvalid,
            inViewport: inViewport
          };
          candidates.push(entry);
          if (isNamedRadio) {
            if (!radioByName) {
              radioByName = new Map();
              radioGroups.set(radioScope, radioByName);
            }
            radioByName.set(name, entry);
          }
        }

        // Pass 1: Focused invalid control (O(1))
        if (activeEl) {
          try {
            if (typeof activeEl.matches === 'function' && activeEl.matches(selector)) {
              addCandidate(activeEl, undefined);
            }
          } catch (e) {
            // Ignore activeElement matching errors
          }
        }

        // Pass 2: User-interacted / submitted invalid controls across the entire document (bounded by MAX_SCAN)
        const userInvalidSelector = 'input:user-invalid, select:user-invalid, textarea:user-invalid';
        let userInvalidPassCompleted = false;
        try {
          const userInvalidMatched = document.querySelectorAll(userInvalidSelector);
          for (let i = 0; i < userInvalidMatched.length; i++) {
            if (candidates.length >= MAX_SCAN && radioGroups.size === 0) {
              break;
            }
            addCandidate(userInvalidMatched[i], true);
          }
          if (candidates.length < MAX_SCAN) {
            userInvalidPassCompleted = true;
          }
        } catch (e) {
          // :user-invalid selector may be unsupported in older browsers
        }

        // Pass 3: Remaining untouched :invalid controls (bounded by MAX_SCAN)
        let matched = [];
        try {
          matched = document.querySelectorAll(selector);
        } catch (e) {
          return [];
        }
        for (let i = 0; i < matched.length; i++) {
          if (candidates.length >= MAX_SCAN && radioGroups.size === 0) {
            break;
          }
          addCandidate(matched[i], userInvalidPassCompleted ? false : undefined);
        }

        candidates.sort(function(a, b) {
          return (a.priority - b.priority) || (a.order - b.order);
        });

        const result = [];
        const count = Math.min(limit, candidates.length);
        for (let i = 0; i < count; i++) {
          const candidate = candidates[i];
          const el = candidate.el;
          const tag = (el.tagName || '').toLowerCase();
          const type = tag === 'input' ? ((el.type || el.getAttribute('type') || 'text').toLowerCase()) : '';
          const placeholder = (el.getAttribute('placeholder') || el.placeholder || '').replace(/\\s+/g, ' ').trim();
          const typeMismatch = Boolean(el.validity && el.validity.typeMismatch);
          result.push({
            label: resolveLabel(el),
            placeholder: placeholder,
            tag: tag,
            type: type,
            name: el.getAttribute('name') || el.name || '',
            id: el.id || '',
            validationMessage: typeMismatch ? '' : (el.validationMessage || ''),
            validity: typeMismatch ? 'typeMismatch' : '',
            focused: el === activeEl,
            userInvalid: candidate.userInvalid,
            inViewport: candidate.inViewport
          });
        }
        return result;
        """.formatted(MAX_SCAN_ELEMENTS, DEFAULT_MAX_CONTROLS);

    private DomFormValidationInspector()
    {
        // Utility class
    }

    /**
     * Collects formatted structural metadata for visible HTML5 {@code :invalid} controls from the
     * currently active Selenide WebDriver, if one has started.
     *
     * @return formatted validation metadata lines, or {@code null} if unavailable or no visible invalid controls exist
     */
    public static String collectActiveFormValidationState()
    {
        try
        {
            if (!WebDriverRunner.hasWebDriverStarted())
            {
                return null;
            }
            return collectActiveFormValidationState(WebDriverRunner.getWebDriver(), DEFAULT_MAX_CONTROLS);
        }
        catch (final Exception e)
        {
            LOGGER.debug("Could not collect active form validation state from current WebDriver: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Collects formatted structural metadata for visible HTML5 {@code :invalid} controls from the
     * specified {@link WebDriver} using {@link #DEFAULT_MAX_CONTROLS}.
     *
     * @param driver the WebDriver instance to inspect
     * @return formatted validation metadata lines, or {@code null} if unavailable or no visible invalid controls exist
     */
    public static String collectActiveFormValidationState(final WebDriver driver)
    {
        return collectActiveFormValidationState(driver, DEFAULT_MAX_CONTROLS);
    }

    /**
     * Collects formatted structural metadata for visible HTML5 {@code :invalid} controls from the
     * specified {@link WebDriver}, capped at {@code maxControls}.
     *
     * @param driver the WebDriver instance to inspect
     * @param maxControls maximum number of controls to report
     * @return formatted validation metadata lines, or {@code null} if unavailable or no visible invalid controls exist
     */
    public static String collectActiveFormValidationState(final WebDriver driver, final int maxControls)
    {
        if (driver == null || !(driver instanceof final JavascriptExecutor js) || maxControls <= 0)
        {
            return null;
        }
        if (BrowserToolProvider.isAlertPresent(driver))
        {
            return null;
        }
        try
        {
            final Object rawResult = js.executeScript(INSPECT_INVALID_CONTROLS_SCRIPT, maxControls);
            return formatInvalidControls(rawResult, maxControls);
        }
        catch (final Exception e)
        {
            LOGGER.debug("Could not inspect DOM :invalid form controls: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Formats the raw {@link JavascriptExecutor} result list into sanitized, value-free Markdown bullet lines.
     * Only allowlisted structural keys are inspected; any unexpected keys (such as {@code value}) are ignored.
     *
     * @param rawResult the raw object returned by {@link JavascriptExecutor#executeScript(String, Object...)}
     * @param maxControls maximum number of lines to format
     * @return formatted bullet list, or {@code null} if no valid metadata entries exist
     */
    static String formatInvalidControls(final Object rawResult, final int maxControls)
    {
        if (!(rawResult instanceof final List<?> list) || list.isEmpty() || maxControls <= 0)
        {
            return null;
        }

        final List<String> lines = new ArrayList<>();
        for (final Object item : list)
        {
            if (lines.size() >= maxControls)
            {
                break;
            }
            if (!(item instanceof final Map<?, ?> map))
            {
                continue;
            }

            final String label = sanitizeValue(map.get("label"));
            final String placeholder = sanitizeValue(map.get("placeholder"));
            final String tag = sanitizeValue(map.get("tag"));
            final String type = sanitizeValue(map.get("type"));
            final String name = sanitizeValue(map.get("name"));
            final String id = sanitizeValue(map.get("id"));
            final String validationMessage = sanitizeValue(map.get("validationMessage"));
            final String validity = sanitizeValue(map.get("validity"));
            final boolean focused = Boolean.TRUE.equals(map.get("focused"));
            final boolean userInvalid = Boolean.TRUE.equals(map.get("userInvalid"));
            final boolean offScreen = Boolean.FALSE.equals(map.get("inViewport"));

            final List<String> parts = new ArrayList<>();
            if (!label.isEmpty())
            {
                parts.add("label=\"" + label + "\"");
            }
            else if (!placeholder.isEmpty())
            {
                parts.add("placeholder=\"" + placeholder + "\"");
            }
            if (!tag.isEmpty())
            {
                parts.add("tag=" + tag);
            }
            if (!type.isEmpty())
            {
                parts.add("type=" + type);
            }
            if (!name.isEmpty())
            {
                parts.add("name=\"" + name + "\"");
            }
            if (!id.isEmpty())
            {
                parts.add("id=\"" + id + "\"");
            }
            if (!validationMessage.isEmpty())
            {
                parts.add("validationMessage=\"" + validationMessage + "\"");
            }
            if (!validity.isEmpty())
            {
                parts.add("validity=" + validity);
            }

            if (parts.isEmpty())
            {
                continue;
            }

            final StringBuilder line = new StringBuilder("- ").append(String.join(" | ", parts));
            if (focused)
            {
                line.append(" [focused]");
            }
            if (userInvalid)
            {
                line.append(" [user-invalid]");
            }
            if (offScreen)
            {
                line.append(" [off-screen]");
            }
            lines.add(line.toString());
        }

        return lines.isEmpty() ? null : String.join("\n", lines);
    }

    /**
     * Normalizes whitespace, replaces double quotes, and bounds string length for safe prompt injection.
     *
     * @param raw the raw attribute value
     * @return sanitized string, or empty string if null/blank
     */
    private static String sanitizeValue(final Object raw)
    {
        if (raw == null)
        {
            return "";
        }
        final String normalized = raw.toString().replaceAll("\\s+", " ").trim().replace('"', '\'');
        if (normalized.isEmpty())
        {
            return "";
        }
        if (normalized.length() > MAX_FIELD_LENGTH)
        {
            return normalized.substring(0, MAX_FIELD_LENGTH - 3) + "...";
        }
        return normalized;
    }
}
