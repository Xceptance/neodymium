/**
 * Playwright Selector Evaluator for Neodymium
 * Executes Playwright-style selectors, CSS extensions, text, role, and layout matchers
 * while transparently searching across open Shadow DOM boundaries in document order.
 *
 * @author AI-generated: Gemini 3.8 Flash
 * @author Xceptance GmbH 2026
 */
return (function(contextRoot, rawSelector) {
    'use strict';

    if (!rawSelector || typeof rawSelector !== 'string') {
        return [];
    }

    var root = contextRoot && contextRoot.nodeType ? contextRoot : document;

    // Helper: Normalize whitespace and non-breaking spaces (NBSP -> space)
    function normalizeText(str) {
        if (!str) return '';
        return str.replace(/[\u00a0\s]+/g, ' ').trim();
    }

    // Helper: Collect all open shadow roots recursively starting from a root node
    function collectAllRoots(start) {
        var roots = [];
        var visited = new Set();
        function addRoot(node) {
            if (!node || visited.has(node)) return;
            visited.add(node);
            roots.push(node);
            if (node.shadowRoot) {
                addRoot(node.shadowRoot);
            }
            if (node.querySelectorAll) {
                var els = node.querySelectorAll('*');
                for (var i = 0; i < els.length; i++) {
                    var el = els[i];
                    if (el.shadowRoot) {
                        addRoot(el.shadowRoot);
                    }
                }
            }
        }
        addRoot(start);
        return roots;
    }

    // Helper: Determine if element is visible
    function isElementVisible(el) {
        if (!el || !el.isConnected) return false;
        var tag = (el.tagName || '').toLowerCase();
        if (tag === 'body' || tag === 'html') return true;
        try {
            var style = window.getComputedStyle(el);
            if (style.display === 'none' || style.visibility === 'hidden') return false;
            var rect = el.getBoundingClientRect();
            if (rect.width > 0 && rect.height > 0) return true;
            if (['input', 'button', 'a', 'select', 'textarea'].indexOf(tag) !== -1) return true;
        } catch (e) {}
        return false;
    }

    // Helper: Compute length of a CSS backslash escape sequence starting at idx (CSS Syntax Level 3 §4.3.7)
    function cssEscapeLength(str, idx) {
        var len = str.length;
        if (idx >= len || str.charAt(idx) !== '\\' || idx + 1 >= len) {
            return 1;
        }
        var next = str.charAt(idx + 1);
        if (/[0-9a-fA-F]/.test(next)) {
            var j = idx + 1;
            var maxEnd = Math.min(len, idx + 7);
            while (j < maxEnd && /[0-9a-fA-F]/.test(str.charAt(j))) {
                j++;
            }
            if (j < len) {
                var ws = str.charAt(j);
                if (ws === '\r' && j + 1 < len && str.charAt(j + 1) === '\n') {
                    j += 2;
                } else if (ws === ' ' || ws === '\t' || ws === '\n' || ws === '\r' || ws === '\f') {
                    j++;
                }
            }
            return j - idx;
        }
        return 2;
    }

    // Helper: Split selector clauses by >> outside quotes, brackets, parens, and regex
    function splitClauses(selector) {
        var clauses = [];
        var start = 0;
        var inQuote = null;
        var bracketDepth = 0;
        var parenDepth = 0;
        var inRegex = false;
        var len = selector.length;

        for (var i = 0; i < len; i++) {
            var c = selector.charAt(i);
            if (c === '\\' && i + 1 < len) {
                i += (inQuote || inRegex) ? 1 : (cssEscapeLength(selector, i) - 1);
                continue;
            }
            if (inQuote) {
                if (c === inQuote) inQuote = null;
                continue;
            }
            if (c === '"' || c === "'") {
                inQuote = c;
                continue;
            }
            if (inRegex) {
                if (c === '/') {
                    while (i + 1 < len && /[a-zA-Z]/.test(selector.charAt(i + 1))) i++;
                    inRegex = false;
                }
                continue;
            }
            if (c === '/' && bracketDepth === 0 && parenDepth === 0) {
                var prev = selector.substring(0, i).trim();
                var lastChar = prev.charAt(prev.length - 1);
                if (prev.length === 0 || lastChar === '=' || lastChar === '(' || lastChar === ',') {
                    inRegex = true;
                    continue;
                }
            }
            if (c === '[') { bracketDepth++; continue; }
            if (c === ']') { if (bracketDepth > 0) bracketDepth--; continue; }
            if (c === '(') { parenDepth++; continue; }
            if (c === ')') { if (parenDepth > 0) parenDepth--; continue; }

            if (bracketDepth === 0 && parenDepth === 0 && c === '>' && i + 1 < len && selector.charAt(i + 1) === '>') {
                var clause = selector.substring(start, i).trim();
                if (clause.length > 0) clauses.push(clause);
                i++;
                start = i + 1;
            }
        }
        var last = selector.substring(start).trim();
        if (last.length > 0) clauses.push(last);
        return clauses;
    }

    // Helper: Unquote a string literal
    function unquote(s) {
        if (!s) return '';
        var t = s.trim();
        if ((t.startsWith('"') && t.endsWith('"')) || (t.startsWith("'") && t.endsWith("'"))) {
            return t.substring(1, t.length - 1).replace(/\\(["'])/g, '$1');
        }
        return t;
    }

    // Helper: Parse text matcher into a matcher function
    function createTextMatcher(rawVal, forceSubstring) {
        var v = rawVal.trim();
        if (v.startsWith('/') && v.lastIndexOf('/') > 0) {
            var lastSlash = v.lastIndexOf('/');
            var pattern = v.substring(1, lastSlash);
            var flags = v.substring(lastSlash + 1);
            var re = new RegExp(pattern, flags);
            return function(text) { return re.test(text); };
        }
        var isQuoted = (v.startsWith('"') && v.endsWith('"')) || (v.startsWith("'") && v.endsWith("'"));
        var content = unquote(v);
        if (isQuoted && !forceSubstring) {
            return function(text) { return normalizeText(text) === content; };
        }
        var lower = content.toLowerCase();
        return function(text) { return normalizeText(text).toLowerCase().indexOf(lower) !== -1; };
    }

    // Helper: Get element text including submit inputs (excluding non-renderable tags like script/style)
    function getElementText(el) {
        if (!el || el.nodeType !== 1) return '';
        var tag = (el.tagName || '').toLowerCase();
        if (tag === 'script' || tag === 'style' || tag === 'noscript') return '';
        if (tag === 'input' && (el.type === 'submit' || el.type === 'button' || el.type === 'reset')) {
            return el.value || '';
        }
        return el.textContent || '';
    }

    // Helper: Compute W3C Accessible Name and Role
    function computeAriaRole(el) {
        if (!el || el.nodeType !== 1) return '';
        var explicit = el.getAttribute('role');
        if (explicit) return explicit.trim().toLowerCase();
        var tag = (el.tagName || '').toLowerCase();
        if (tag === 'button') return 'button';
        if (tag === 'a' && el.hasAttribute('href')) return 'link';
        if (tag === 'input') {
            var type = (el.type || 'text').toLowerCase();
            if (type === 'button' || type === 'submit' || type === 'reset') return 'button';
            if (type === 'checkbox') return 'checkbox';
            if (type === 'radio') return 'radio';
            if (type === 'number') return 'spinbutton';
            return 'textbox';
        }
        if (tag === 'textarea') return 'textbox';
        if (tag === 'select') return 'combobox';
        if (tag === 'img') return 'img';
        if (/^h[1-6]$/.test(tag)) return 'heading';
        if (tag === 'form') return 'form';
        if (tag === 'table') return 'table';
        if (tag === 'dialog') return 'dialog';
        return '';
    }

    function computeAccessibleName(el) {
        if (!el || el.nodeType !== 1) return '';
        var ariaLabel = el.getAttribute('aria-label');
        if (ariaLabel) return normalizeText(ariaLabel);
        var ariaLabelledBy = el.getAttribute('aria-labelledby');
        if (ariaLabelledBy) {
            var ids = ariaLabelledBy.split(/\s+/);
            var texts = [];
            for (var i = 0; i < ids.length; i++) {
                var ref = document.getElementById(ids[i]);
                if (ref) texts.push(ref.textContent || '');
            }
            if (texts.length > 0) return normalizeText(texts.join(' '));
        }
        var tag = (el.tagName || '').toLowerCase();
        if (tag === 'input') {
            if (el.type === 'submit' || el.type === 'button' || el.type === 'reset') {
                return normalizeText(el.value || '');
            }
            if (el.placeholder) return normalizeText(el.placeholder);
        }
        if (tag === 'img' && el.alt) return normalizeText(el.alt);
        if (['button', 'a', 'h1', 'h2', 'h3', 'h4', 'h5', 'h6'].indexOf(tag) !== -1) {
            return normalizeText(el.textContent || '');
        }
        if (el.title) return normalizeText(el.title);
        return normalizeText(el.textContent || '');
    }

    var CUSTOM_FUNCTIONAL_PSEUDOS = {
        'has-text': true,
        'has-text*': true,
        'contains': true,
        'text-is': true,
        'exact-text': true,
        'has-text-is': true,
        'text': true,
        'text*': true,
        'text-matches': true,
        'has': true,
        'nth-match': true,
        'left-of': true,
        'right-of': true,
        'above': true,
        'below': true,
        'near': true
    };

    // Helper: Find matching ')' for '(' at openIdx, respecting quotes, brackets, and escapes
    function findMatchingParen(str, openIdx) {
        var depth = 0;
        var inQuote = null;
        var bracketDepth = 0;
        var len = str.length;

        for (var k = openIdx; k < len; k++) {
            var ch = str.charAt(k);
            if (ch === '\\' && k + 1 < len) {
                k += inQuote ? 1 : (cssEscapeLength(str, k) - 1);
                continue;
            }
            if (inQuote) {
                if (ch === inQuote) inQuote = null;
                continue;
            }
            if (ch === '"' || ch === "'") {
                inQuote = ch;
                continue;
            }
            if (ch === '[') {
                bracketDepth++;
                continue;
            }
            if (ch === ']') {
                if (bracketDepth > 0) bracketDepth--;
                continue;
            }
            if (bracketDepth === 0) {
                if (ch === '(') {
                    depth++;
                } else if (ch === ')') {
                    depth--;
                    if (depth === 0) {
                        return k;
                    }
                }
            }
        }
        return -1;
    }

    // Helper: Find last comma at depth 0 outside quotes, brackets, and parentheses
    function findLastTopLevelComma(str) {
        var inQuote = null;
        var bracketDepth = 0;
        var parenDepth = 0;
        var lastComma = -1;

        for (var i = 0; i < str.length; i++) {
            var ch = str.charAt(i);
            if (ch === '\\' && i + 1 < str.length) {
                i += inQuote ? 1 : (cssEscapeLength(str, i) - 1);
                continue;
            }
            if (inQuote) {
                if (ch === inQuote) inQuote = null;
                continue;
            }
            if (ch === '"' || ch === "'") {
                inQuote = ch;
                continue;
            }
            if (ch === '[') {
                bracketDepth++;
                continue;
            }
            if (ch === ']') {
                if (bracketDepth > 0) bracketDepth--;
                continue;
            }
            if (ch === '(') {
                parenDepth++;
                continue;
            }
            if (ch === ')') {
                if (parenDepth > 0) parenDepth--;
                continue;
            }
            if (bracketDepth === 0 && parenDepth === 0 && ch === ',') {
                lastComma = i;
            }
        }
        return lastComma;
    }

    // Helper: Detect whether a selector argument contains any custom Playwright pseudo-class
    function containsCustomPseudo(sel) {
        if (!sel) return false;
        var inQuote = null;
        var bracketDepth = 0;
        var len = sel.length;

        for (var i = 0; i < len; i++) {
            var ch = sel.charAt(i);
            if (ch === '\\' && i + 1 < len) {
                i += inQuote ? 1 : (cssEscapeLength(sel, i) - 1);
                continue;
            }
            if (inQuote) {
                if (ch === inQuote) inQuote = null;
                continue;
            }
            if (ch === '"' || ch === "'") {
                inQuote = ch;
                continue;
            }
            if (ch === '[') {
                bracketDepth++;
                continue;
            }
            if (ch === ']') {
                if (bracketDepth > 0) bracketDepth--;
                continue;
            }
            if (bracketDepth === 0 && ch === ':') {
                if (i + 1 < len && sel.charAt(i + 1) === ':') {
                    i++;
                    continue;
                }
                var nameStart = i + 1;
                var j = nameStart;
                while (j < len && /[a-zA-Z0-9_\-\*]/.test(sel.charAt(j))) {
                    j++;
                }
                if (j > nameStart) {
                    var lowerName = sel.substring(nameStart, j).toLowerCase();
                    var hasParen = j < len && sel.charAt(j) === '(';
                    if (lowerName === 'visible' && !hasParen) {
                        return true;
                    }
                    if (CUSTOM_FUNCTIONAL_PSEUDOS[lowerName] && hasParen) {
                        return true;
                    }
                }
                if (j > nameStart) {
                    i = j - 1;
                }
            }
        }
        return false;
    }

    // Helper: Rewrite Neodymium automation IDs (#xc...) outside quotes and attribute brackets
    function rewriteNeodymiumIds(str) {
        if (!str || str.indexOf('#xc') === -1) return str;
        var out = [];
        var inQuote = null;
        var bracketDepth = 0;
        var len = str.length;
        var i = 0;

        while (i < len) {
            var ch = str.charAt(i);
            if (ch === '\\' && i + 1 < len) {
                var escLen = inQuote ? 2 : cssEscapeLength(str, i);
                out.push(str.substring(i, i + escLen));
                i += escLen;
                continue;
            }
            if (inQuote) {
                out.push(ch);
                if (ch === inQuote) inQuote = null;
                i++;
                continue;
            }
            if (ch === '"' || ch === "'") {
                inQuote = ch;
                out.push(ch);
                i++;
                continue;
            }
            if (ch === '[') {
                bracketDepth++;
                out.push(ch);
                i++;
                continue;
            }
            if (ch === ']') {
                if (bracketDepth > 0) bracketDepth--;
                out.push(ch);
                i++;
                continue;
            }
            if (bracketDepth === 0 && ch === '#') {
                var xcMatch = str.substring(i).match(/^#xc([a-zA-Z0-9_\-]+)/);
                if (xcMatch && str.charAt(i + xcMatch[0].length) !== '\\') {
                    out.push('[data-ai="xc' + xcMatch[1] + '"]');
                    i += xcMatch[0].length;
                    continue;
                }
            }
            out.push(ch);
            i++;
        }
        return out.join('');
    }

    // Helper: Parse a compound selector using balanced parentheses into native CSS and Playwright pseudos
    function parseCompoundSelector(compoundCss) {
        var nativeParts = [];
        var pseudos = [];
        var inQuote = null;
        var bracketDepth = 0;
        var len = compoundCss.length;
        var i = 0;

        while (i < len) {
            var ch = compoundCss.charAt(i);
            if (ch === '\\' && i + 1 < len) {
                var escLen = inQuote ? 2 : cssEscapeLength(compoundCss, i);
                nativeParts.push(compoundCss.substring(i, i + escLen));
                i += escLen;
                continue;
            }
            if (inQuote) {
                nativeParts.push(ch);
                if (ch === inQuote) inQuote = null;
                i++;
                continue;
            }
            if (ch === '"' || ch === "'") {
                inQuote = ch;
                nativeParts.push(ch);
                i++;
                continue;
            }
            if (ch === '[') {
                bracketDepth++;
                nativeParts.push(ch);
                i++;
                continue;
            }
            if (ch === ']') {
                if (bracketDepth > 0) bracketDepth--;
                nativeParts.push(ch);
                i++;
                continue;
            }
            if (bracketDepth === 0) {
                if (ch === '#') {
                    // Rewrite Neodymium automation IDs outside quotes/brackets: #xc... -> [data-ai="xc..."]
                    var xcMatch = compoundCss.substring(i).match(/^#xc([a-zA-Z0-9_\-]+)/);
                    if (xcMatch && compoundCss.charAt(i + xcMatch[0].length) !== '\\') {
                        nativeParts.push('[data-ai="xc' + xcMatch[1] + '"]');
                        i += xcMatch[0].length;
                        continue;
                    }
                }
                if (ch === ':') {
                    if (i + 1 < len && compoundCss.charAt(i + 1) === ':') {
                        nativeParts.push('::');
                        i += 2;
                        continue;
                    }
                    var nameStart = i + 1;
                    var j = nameStart;
                    while (j < len && /[a-zA-Z0-9_\-\*]/.test(compoundCss.charAt(j))) {
                        j++;
                    }
                    var lowerName = compoundCss.substring(nameStart, j).toLowerCase();
                    if (lowerName === 'visible' && (j >= len || compoundCss.charAt(j) !== '(')) {
                        pseudos.push({ name: 'visible', arg: null });
                        i = j;
                        continue;
                    }
                    if (j < len && compoundCss.charAt(j) === '(') {
                        var closeIdx = findMatchingParen(compoundCss, j);
                        if (closeIdx === -1) {
                            return { nativeCss: '', pseudos: [], invalid: true };
                        }
                        var innerArg = compoundCss.substring(j + 1, closeIdx);
                        if (CUSTOM_FUNCTIONAL_PSEUDOS[lowerName]
                                || ((lowerName === 'not' || lowerName === 'is' || lowerName === 'where') && containsCustomPseudo(innerArg))) {
                            pseudos.push({ name: lowerName, arg: innerArg });
                        } else {
                            nativeParts.push(compoundCss.substring(i, j + 1) + rewriteNeodymiumIds(innerArg) + ')');
                        }
                        i = closeIdx + 1;
                        continue;
                    }
                    nativeParts.push(compoundCss.substring(i, j));
                    i = j;
                    continue;
                }
            }
            nativeParts.push(ch);
            i++;
        }

        var nativeCss = nativeParts.join('').trim();
        if (!nativeCss) {
            nativeCss = '*';
        }
        return { nativeCss: nativeCss, pseudos: pseudos, invalid: false };
    }

    // Helper: Evaluate :text-matches("pattern", "flags") or :text-matches(/pattern/flags)
    function matchesTextMatches(text, rawArg) {
        if (!rawArg) return false;
        var trimmed = rawArg.trim();
        var commaIdx = findLastTopLevelComma(trimmed);
        var patternPart = trimmed;
        var flags = '';

        if (commaIdx !== -1) {
            patternPart = trimmed.substring(0, commaIdx).trim();
            flags = unquote(trimmed.substring(commaIdx + 1).trim());
        } else if (patternPart.startsWith('/') && patternPart.lastIndexOf('/') > 0) {
            var lastSlash = patternPart.lastIndexOf('/');
            flags = patternPart.substring(lastSlash + 1);
            patternPart = patternPart.substring(1, lastSlash);
        }

        var pattern = unquote(patternPart);
        try {
            var re = new RegExp(pattern, flags);
            return re.test(normalizeText(text));
        } catch (e) {
            return false;
        }
    }

    // Helper: Parse :nth-match(subSelector, index) argument
    function parseNthMatchArg(rawArg) {
        var nthArg = (rawArg || '').trim();
        var nthComma = findLastTopLevelComma(nthArg);
        if (nthComma === -1) return null;
        var subSel = nthArg.substring(0, nthComma).trim();
        var idxStr = nthArg.substring(nthComma + 1).trim();
        if (!/^\d+$/.test(idxStr)) return null;
        var targetIdx = parseInt(idxStr, 10) - 1;
        if (targetIdx < 0) return null;
        return { subSel: subSel, targetIdx: targetIdx };
    }

    // Helper: Get parent element in composed DOM tree (crossing open Shadow DOM boundaries)
    function getComposedParent(el) {
        if (!el) return null;
        if (el.parentElement) return el.parentElement;
        var rootNode = el.getRootNode ? el.getRootNode() : null;
        if (rootNode && rootNode.host && rootNode.host !== el) {
            return rootNode.host;
        }
        return null;
    }

    // Helper: Match an element against pre-tokenized CSS branch (supports combinators right-to-left)
    function matchesBranchTokens(el, tokens) {
        if (tokens.length === 0 || tokens[0].combinator !== null) {
            return false;
        }
        if (tokens.length === 1) {
            return matchesCompound(el, tokens[0].selector);
        }

        var failedAt = [];
        for (var t = 0; t < tokens.length; t++) {
            failedAt.push(new Set());
        }

        function matchFrom(node, idx) {
            if (!node || node.nodeType !== 1) return false;
            if (failedAt[idx].has(node)) return false;
            if (!matchesCompound(node, tokens[idx].selector)) {
                failedAt[idx].add(node);
                return false;
            }
            if (idx === 0) return true;

            var combinator = tokens[idx].combinator;
            if (combinator === '>') {
                if (matchFrom(getComposedParent(node), idx - 1)) return true;
            } else if (combinator === '+') {
                if (matchFrom(node.previousElementSibling, idx - 1)) return true;
            } else if (combinator === '~') {
                var prevSib = node.previousElementSibling;
                while (prevSib) {
                    if (matchFrom(prevSib, idx - 1)) return true;
                    prevSib = prevSib.previousElementSibling;
                }
            } else {
                var anc = getComposedParent(node);
                while (anc) {
                    if (matchFrom(anc, idx - 1)) return true;
                    anc = getComposedParent(anc);
                }
            }

            failedAt[idx].add(node);
            return false;
        }

        return matchFrom(el, tokens.length - 1);
    }

    // Helper: Match an element against a full CSS branch (supports combinators right-to-left)
    function matchesBranch(el, branch) {
        return matchesBranchTokens(el, splitCssCombinators(branch));
    }

    // Helper: Evaluate a single parsed Playwright pseudo-class on an element
    function matchesElementPseudo(el, pseudo) {
        var name = pseudo.name;
        var arg = pseudo.arg;

        if (name === 'has-text' || name === 'has-text*' || name === 'contains') {
            return createTextMatcher(arg || '', true)(getElementText(el));
        }
        if (name === 'text-is' || name === 'exact-text' || name === 'has-text-is') {
            return normalizeText(getElementText(el)) === unquote(arg || '');
        }
        if (name === 'text') {
            return createTextMatcher(arg || '', false)(getElementText(el));
        }
        if (name === 'text*') {
            return createTextMatcher(arg || '', true)(getElementText(el));
        }
        if (name === 'text-matches') {
            return matchesTextMatches(getElementText(el), arg);
        }
        if (name === 'visible') {
            return isElementVisible(el);
        }
        if (name === 'has') {
            var subSel = (arg || '').trim();
            return subSel.length > 0 && evaluateCss([el], subSel).length > 0;
        }
        if (name === 'not') {
            var notBranches = splitCssBranches(arg || '');
            if (notBranches.length === 0) return false;
            for (var nb = 0; nb < notBranches.length; nb++) {
                var nbTokens = splitCssCombinators(notBranches[nb]);
                if (nbTokens.length === 0 || nbTokens[0].combinator !== null) {
                    return false;
                }
                if (matchesBranchTokens(el, nbTokens)) {
                    return false;
                }
            }
            return true;
        }
        if (name === 'is' || name === 'where') {
            var isBranches = splitCssBranches(arg || '');
            return isBranches.some(function(b) {
                return matchesBranch(el, b);
            });
        }
        if (name === 'left-of' || name === 'right-of' || name === 'above' || name === 'below' || name === 'near') {
            return evaluateLayoutPseudo([el], name, (arg || '').trim()).length > 0;
        }
        if (name === 'nth-match') {
            var nthInfo = parseNthMatchArg(arg);
            if (!nthInfo || !nthInfo.subSel) return false;
            var nthRoot = (el.getRootNode && el.getRootNode()) || document;
            var nthMatches = evaluateCss([nthRoot], nthInfo.subSel);
            return nthInfo.targetIdx < nthMatches.length && nthMatches[nthInfo.targetIdx] === el;
        }
        return false;
    }

    // Helper: Query a compound selector once across scopeNode and its open Shadow DOM roots
    function queryCssInComposedScope(scopeNode, compound, excludeSelf) {
        if (!scopeNode) return [];
        var parsed = parseCompoundSelector(compound);
        if (parsed.invalid) return [];

        // If any :nth-match(subSel, N) has a non-empty subSel, resolve it once against scopeNode
        // to avoid scanning '*' across all roots and prevent duplicate matches across Shadow DOM boundaries.
        var firstSubNthIdx = -1;
        var firstSubNthParsed = null;
        for (var p = 0; p < parsed.pseudos.length; p++) {
            if (parsed.pseudos[p].name === 'nth-match') {
                var nthInfo = parseNthMatchArg(parsed.pseudos[p].arg);
                if (!nthInfo) return [];
                if (nthInfo.subSel.length > 0) {
                    firstSubNthIdx = p;
                    firstSubNthParsed = nthInfo;
                    break;
                }
            }
        }

        var elements = [];
        if (firstSubNthIdx !== -1) {
            var subMatches = evaluateCss([scopeNode], firstSubNthParsed.subSel);
            if (excludeSelf) {
                subMatches = subMatches.filter(function(el) {
                    return el !== scopeNode;
                });
            }
            if (firstSubNthParsed.targetIdx >= subMatches.length) {
                return [];
            }
            var target = subMatches[firstSubNthParsed.targetIdx];
            if (scopeNode.nodeType === 1 && !composedContains(scopeNode, target)) {
                return [];
            }
            if (parsed.nativeCss !== '*') {
                try {
                    if (!target.matches(parsed.nativeCss)) return [];
                } catch (e) {
                    return [];
                }
            }
            elements = [target];
        } else {
            var roots = collectAllRoots(scopeNode);
            var seen = new Set();
            for (var r = 0; r < roots.length; r++) {
                var rawList;
                try {
                    rawList = roots[r].querySelectorAll(parsed.nativeCss);
                } catch (e) {
                    continue;
                }
                for (var i = 0; i < rawList.length; i++) {
                    var el = rawList[i];
                    if (excludeSelf && el === scopeNode) continue;
                    if (seen.has(el)) continue;
                    if (scopeNode.nodeType === 1 && !composedContains(scopeNode, el)) continue;
                    seen.add(el);
                    elements.push(el);
                }
            }
        }

        for (var k = 0; k < parsed.pseudos.length; k++) {
            if (elements.length === 0) break;
            if (k === firstSubNthIdx) continue;
            var pseudo = parsed.pseudos[k];

            if (pseudo.name === 'left-of' || pseudo.name === 'right-of' || pseudo.name === 'above' || pseudo.name === 'below' || pseudo.name === 'near') {
                elements = evaluateLayoutPseudo(elements, pseudo.name, (pseudo.arg || '').trim());
            } else if (pseudo.name === 'nth-match') {
                var nextNth = parseNthMatchArg(pseudo.arg);
                if (!nextNth) return [];
                if (nextNth.subSel.length > 0) {
                    var nextSubMatches = evaluateCss([scopeNode], nextNth.subSel);
                    if (excludeSelf) {
                        nextSubMatches = nextSubMatches.filter(function(el) {
                            return el !== scopeNode;
                        });
                    }
                    var nextTarget = nextNth.targetIdx < nextSubMatches.length ? nextSubMatches[nextNth.targetIdx] : null;
                    elements = (nextTarget && elements.indexOf(nextTarget) !== -1) ? [nextTarget] : [];
                } else {
                    elements = nextNth.targetIdx < elements.length ? [elements[nextNth.targetIdx]] : [];
                }
            } else {
                elements = elements.filter(function(el) {
                    return matchesElementPseudo(el, pseudo);
                });
            }
        }

        return elements;
    }

    // Helper for layout matching
    function evaluateLayoutPseudo(elements, pseudoName, argStr) {
        if (!argStr) return elements;
        var commaIdx = findLastTopLevelComma(argStr);
        var innerSel = argStr;
        var maxDist = pseudoName === 'near' ? 50 : Infinity;

        if (commaIdx !== -1) {
            var potentialNum = argStr.substring(commaIdx + 1).trim();
            var parsed = parseFloat(potentialNum);
            if (!isNaN(parsed)) {
                maxDist = parsed;
                innerSel = argStr.substring(0, commaIdx).trim();
            }
        }

        var anchors = evaluateCss([document], innerSel);
        if (anchors.length === 0) return [];

        var scored = [];
        for (var i = 0; i < elements.length; i++) {
            var el = elements[i];
            if (anchors.indexOf(el) !== -1) continue;
            var elRect = el.getBoundingClientRect();
            if (elRect.width === 0 && elRect.height === 0) continue;

            var minAnchorDist = Infinity;
            var valid = false;

            for (var a = 0; a < anchors.length; a++) {
                var aRect = anchors[a].getBoundingClientRect();
                if (aRect.width === 0 && aRect.height === 0) continue;

                var d = Infinity;
                if (pseudoName === 'left-of') {
                    d = aRect.left - elRect.right;
                    if (d >= 0 && d <= maxDist) valid = true;
                } else if (pseudoName === 'right-of') {
                    d = elRect.left - aRect.right;
                    if (d >= 0 && d <= maxDist) valid = true;
                } else if (pseudoName === 'above') {
                    d = aRect.top - elRect.bottom;
                    if (d >= 0 && d <= maxDist) valid = true;
                } else if (pseudoName === 'below') {
                    d = elRect.top - aRect.bottom;
                    if (d >= 0 && d <= maxDist) valid = true;
                } else if (pseudoName === 'near') {
                    var dx = Math.max(0, elRect.left - aRect.right, aRect.left - elRect.right);
                    var dy = Math.max(0, elRect.top - aRect.bottom, aRect.top - elRect.bottom);
                    d = Math.sqrt(dx * dx + dy * dy);
                    if (d <= maxDist) valid = true;
                }
                if (valid && d < minAnchorDist) {
                    minAnchorDist = d;
                }
            }

            if (valid) {
                scored.push({ element: el, dist: minAnchorDist });
            }
        }

        scored.sort(function(x, y) { return x.dist - y.dist; });
        return scored.map(function(s) { return s.element; });
    }

    // Helper: Checks if parent contains child across light and shadow DOM boundaries
    function composedContains(parent, child) {
        if (!parent || !child || parent === child) return false;
        var curr = child;
        while (curr) {
            if (curr.assignedSlot) {
                curr = curr.assignedSlot;
            } else if (curr.parentNode) {
                curr = curr.parentNode;
            } else if (curr.host) {
                curr = curr.host;
            } else {
                break;
            }
            if (curr === parent) return true;
        }
        return false;
    }

    // Helper: Test if a single element matches a compound selector (with custom pseudos)
    function matchesCompound(el, compound) {
        if (!el || el.nodeType !== 1) return false;

        var parsed = parseCompoundSelector(compound);
        if (parsed.invalid) {
            return false;
        }

        if (parsed.nativeCss !== '*') {
            try {
                if (!el.matches(parsed.nativeCss)) return false;
            } catch (e) {
                return false;
            }
        }

        for (var p = 0; p < parsed.pseudos.length; p++) {
            if (!matchesElementPseudo(el, parsed.pseudos[p])) {
                return false;
            }
        }

        return true;
    }

    // Helper: Split CSS by commas outside quotes, brackets, and parens
    function splitCssBranches(css) {
        var branches = [];
        var start = 0;
        var inQuote = null;
        var bracketDepth = 0;
        var parenDepth = 0;
        var len = css.length;

        for (var i = 0; i < len; i++) {
            var c = css.charAt(i);
            if (c === '\\' && i + 1 < len) {
                i += inQuote ? 1 : (cssEscapeLength(css, i) - 1);
                continue;
            }
            if (inQuote) {
                if (c === inQuote) inQuote = null;
                continue;
            }
            if (c === '"' || c === "'") {
                inQuote = c;
                continue;
            }
            if (c === '[') { bracketDepth++; continue; }
            if (c === ']') { if (bracketDepth > 0) bracketDepth--; continue; }
            if (c === '(') { parenDepth++; continue; }
            if (c === ')') { if (parenDepth > 0) parenDepth--; continue; }

            if (bracketDepth === 0 && parenDepth === 0 && c === ',') {
                var branch = css.substring(start, i).trim();
                if (branch.length > 0) branches.push(branch);
                start = i + 1;
            }
        }
        var last = css.substring(start).trim();
        if (last.length > 0) branches.push(last);
        return branches;
    }

    // Helper: Split a single CSS branch into compound selectors and combinators
    function splitCssCombinators(css) {
        var parts = [];
        var currentToken = '';
        var pendingCombinator = null;
        var inQuote = null;
        var bracketDepth = 0;
        var parenDepth = 0;
        var i = 0;

        css = css.trim();

        while (i < css.length) {
            var ch = css[i];

            if (ch === '\\' && i + 1 < css.length) {
                var escLen = inQuote ? 2 : cssEscapeLength(css, i);
                currentToken += css.substring(i, i + escLen);
                i += escLen;
                continue;
            }

            if (inQuote) {
                currentToken += ch;
                if (ch === inQuote) inQuote = null;
                i++;
                continue;
            } else if (ch === '"' || ch === "'") {
                inQuote = ch;
                currentToken += ch;
                i++;
                continue;
            }

            if (ch === '[') {
                bracketDepth++;
                currentToken += ch;
                i++;
                continue;
            } else if (ch === ']') {
                if (bracketDepth > 0) bracketDepth--;
                currentToken += ch;
                i++;
                continue;
            } else if (ch === '(') {
                parenDepth++;
                currentToken += ch;
                i++;
                continue;
            } else if (ch === ')') {
                if (parenDepth > 0) parenDepth--;
                currentToken += ch;
                i++;
                continue;
            }

            if (bracketDepth === 0 && parenDepth === 0) {
                if (ch === '>' || ch === '+' || ch === '~') {
                    if (currentToken.trim().length > 0) {
                        parts.push({ combinator: pendingCombinator, selector: currentToken.trim() });
                        currentToken = '';
                    }
                    pendingCombinator = ch;
                    i++;
                    while (i < css.length && /\s/.test(css[i])) i++;
                    continue;
                } else if (/\s/.test(ch)) {
                    var j = i;
                    while (j < css.length && /\s/.test(css[j])) j++;
                    if (j < css.length && (css[j] === '>' || css[j] === '+' || css[j] === '~')) {
                        if (currentToken.trim().length > 0) {
                            parts.push({ combinator: pendingCombinator, selector: currentToken.trim() });
                            currentToken = '';
                        }
                        pendingCombinator = css[j];
                        i = j + 1;
                        while (i < css.length && /\s/.test(css[i])) i++;
                        continue;
                    } else {
                        if (currentToken.trim().length > 0) {
                            parts.push({ combinator: pendingCombinator, selector: currentToken.trim() });
                            currentToken = '';
                            pendingCombinator = ' ';
                        }
                        i = j;
                        continue;
                    }
                }
            }

            currentToken += ch;
            i++;
        }

        if (currentToken.trim().length > 0) {
            parts.push({ combinator: pendingCombinator, selector: currentToken.trim() });
        }

        return parts;
    }

    // Helper: Find composed descendants of parent matching compound across light and shadow DOM
    function findComposedDescendants(parent, compound) {
        return queryCssInComposedScope(parent, compound, true);
    }

    // Helper: Find direct children of parent in composed tree (light children + shadowRoot children)
    function findComposedChildren(parent, compound) {
        var candidates = [];
        if (parent.children) {
            for (var i = 0; i < parent.children.length; i++) {
                candidates.push(parent.children[i]);
            }
        }
        if (parent.shadowRoot && parent.shadowRoot.children) {
            for (var j = 0; j < parent.shadowRoot.children.length; j++) {
                candidates.push(parent.shadowRoot.children[j]);
            }
        }
        return candidates.filter(function(el) {
            return matchesCompound(el, compound);
        });
    }

    // Helper: Find adjacent next element sibling
    function findNextSibling(element, compound) {
        var sib = element.nextElementSibling;
        if (sib && matchesCompound(sib, compound)) {
            return [sib];
        }
        return [];
    }

    // Helper: Find all following element siblings
    function findSubsequentSiblings(element, compound) {
        var matched = [];
        var sib = element.nextElementSibling;
        while (sib) {
            if (matchesCompound(sib, compound)) {
                matched.push(sib);
            }
            sib = sib.nextElementSibling;
        }
        return matched;
    }

    // Helper: Evaluate a single CSS branch (without top-level commas)
    function evaluateCssBranch(startNodes, branch) {
        var tokens = splitCssCombinators(branch);
        if (tokens.length === 0) return [];

        var currentElements = [];
        var seen = new Set();

        // Step 0: Initial compound selector (respecting optional leading relative combinator)
        var firstCombinator = tokens[0].combinator;
        var firstCompound = tokens[0].selector;
        for (var n = 0; n < startNodes.length; n++) {
            var startNode = startNodes[n];
            var initialMatches = [];

            if (firstCombinator === '>') {
                initialMatches = startNode ? findComposedChildren(startNode, firstCompound) : [];
            } else if (firstCombinator === '+') {
                initialMatches = (startNode && startNode.nodeType === 1) ? findNextSibling(startNode, firstCompound) : [];
            } else if (firstCombinator === '~') {
                initialMatches = (startNode && startNode.nodeType === 1) ? findSubsequentSiblings(startNode, firstCompound) : [];
            } else {
                initialMatches = queryCssInComposedScope(startNode, firstCompound, false);
            }

            for (var im = 0; im < initialMatches.length; im++) {
                var candEl = initialMatches[im];
                if (!seen.has(candEl)) {
                    seen.add(candEl);
                    currentElements.push(candEl);
                }
            }
        }

        // Subsequent compound selectors connected by combinators
        for (var k = 1; k < tokens.length; k++) {
            if (currentElements.length === 0) break;
            var combinator = tokens[k].combinator;
            var compound = tokens[k].selector;
            var nextElements = [];
            var nextSeen = new Set();

            for (var i = 0; i < currentElements.length; i++) {
                var parent = currentElements[i];
                var subList = [];

                if (combinator === '>') {
                    subList = findComposedChildren(parent, compound);
                } else if (combinator === '+') {
                    subList = findNextSibling(parent, compound);
                } else if (combinator === '~') {
                    subList = findSubsequentSiblings(parent, compound);
                } else {
                    subList = findComposedDescendants(parent, compound);
                }

                for (var s = 0; s < subList.length; s++) {
                    var cand = subList[s];
                    if (!nextSeen.has(cand)) {
                        nextSeen.add(cand);
                        nextElements.push(cand);
                    }
                }
            }
            currentElements = nextElements;
        }

        return currentElements;
    }

    // Engine: Query CSS across root and all open shadow roots with combinator support
    function evaluateCss(startNodes, cssClause) {
        var branches = splitCssBranches(cssClause);
        if (branches.length === 0) return [];

        var results = [];
        var seen = new Set();

        for (var b = 0; b < branches.length; b++) {
            var branchMatches = evaluateCssBranch(startNodes, branches[b]);
            for (var m = 0; m < branchMatches.length; m++) {
                var el = branchMatches[m];
                if (!seen.has(el)) {
                    seen.add(el);
                    results.push(el);
                }
            }
        }
        return results;
    }

    // Engine: Query text= across open shadow roots
    function evaluateText(startNodes, textVal, forceSubstring) {
        var matcher = createTextMatcher(textVal, forceSubstring);
        var candidates = [];
        var seen = new Set();

        for (var n = 0; n < startNodes.length; n++) {
            var roots = collectAllRoots(startNodes[n]);
            for (var r = 0; r < roots.length; r++) {
                var allEls = roots[r].querySelectorAll('*');
                for (var i = 0; i < allEls.length; i++) {
                    var el = allEls[i];
                    var tag = (el.tagName || '').toLowerCase();
                    if (tag === 'script' || tag === 'style' || tag === 'noscript') continue;
                    if (matcher(getElementText(el))) {
                        if (!seen.has(el)) {
                            seen.add(el);
                            candidates.push(el);
                        }
                    }
                }
            }
        }

        // Return only innermost elements (elements that do not contain any other matching candidate)
        return candidates.filter(function(a) {
            return !candidates.some(function(b) {
                return composedContains(a, b);
            });
        });
    }

    // Engine: Query role= with attributes across open shadow roots
    function evaluateRole(startNodes, roleClause) {
        var m = roleClause.match(/^([a-zA-Z0-9_\-]+)(?:\[(.*)\])?$/);
        if (!m) return [];
        var expectedRole = m[1].toLowerCase();
        var rawAttrs = m[2] || '';

        var expectedName = null;
        var exactName = false;
        var expectedChecked = null;
        var expectedDisabled = null;
        var expectedLevel = null;
        var includeHidden = false;

        if (rawAttrs) {
            var nameMatch = rawAttrs.match(/name=(["'])(.*?)\1(s)?/i);
            if (nameMatch) {
                expectedName = nameMatch[2];
                exactName = !!nameMatch[3];
            } else {
                var unquotedNameMatch = rawAttrs.match(/name=([^,\]\s]+)/i);
                if (unquotedNameMatch) {
                    expectedName = unquotedNameMatch[1];
                }
            }
            if (/include-hidden/i.test(rawAttrs)) includeHidden = true;
            if (/checked=true/i.test(rawAttrs)) expectedChecked = true;
            if (/checked=false/i.test(rawAttrs)) expectedChecked = false;
            if (/disabled=true/i.test(rawAttrs)) expectedDisabled = true;
            if (/disabled=false/i.test(rawAttrs)) expectedDisabled = false;
            var levelMatch = rawAttrs.match(/level=(\d+)/i);
            if (levelMatch) expectedLevel = parseInt(levelMatch[1], 10);
        }

        var results = [];
        var seen = new Set();

        for (var n = 0; n < startNodes.length; n++) {
            var roots = collectAllRoots(startNodes[n]);
            for (var r = 0; r < roots.length; r++) {
                var els = roots[r].querySelectorAll('*');
                for (var i = 0; i < els.length; i++) {
                    var el = els[i];
                    if (seen.has(el)) continue;

                    var role = computeAriaRole(el);
                    if (role !== expectedRole) continue;

                    if (!includeHidden && !isElementVisible(el)) continue;

                    if (expectedName !== null) {
                        var accName = computeAccessibleName(el);
                        if (exactName) {
                            if (accName !== expectedName) continue;
                        } else {
                            if (accName.toLowerCase().indexOf(expectedName.toLowerCase()) === -1) continue;
                        }
                    }

                    if (expectedLevel !== null) {
                        var tag = (el.tagName || '').toLowerCase();
                        var tagLevel = tag.startsWith('h') ? parseInt(tag.substring(1), 10) : null;
                        var ariaLevel = el.getAttribute('aria-level') ? parseInt(el.getAttribute('aria-level'), 10) : tagLevel;
                        if (ariaLevel !== expectedLevel) continue;
                    }

                    if (expectedChecked !== null) {
                        var isChecked = el.checked === true || el.getAttribute('aria-checked') === 'true';
                        if (isChecked !== expectedChecked) continue;
                    }

                    if (expectedDisabled !== null) {
                        var isDisabled = el.disabled === true || el.getAttribute('aria-disabled') === 'true';
                        if (isDisabled !== expectedDisabled) continue;
                    }

                    seen.add(el);
                    results.push(el);
                }
            }
        }
        return results;
    }

    // Engine: Query label= (for attribute or wrapping label)
    function evaluateLabel(startNodes, labelText) {
        var matcher = createTextMatcher(labelText);
        var inputs = [];
        var seen = new Set();

        for (var n = 0; n < startNodes.length; n++) {
            var roots = collectAllRoots(startNodes[n]);
            for (var r = 0; r < roots.length; r++) {
                var labels = roots[r].querySelectorAll('label');
                for (var i = 0; i < labels.length; i++) {
                    var lbl = labels[i];
                    if (matcher(lbl.textContent || '')) {
                        var forId = lbl.getAttribute('for');
                        if (forId) {
                            var target = document.getElementById(forId);
                            if (target && !seen.has(target)) {
                                seen.add(target);
                                inputs.push(target);
                            }
                        } else {
                            var innerInput = lbl.querySelector('input, select, textarea');
                            if (innerInput && !seen.has(innerInput)) {
                                seen.add(innerInput);
                                inputs.push(innerInput);
                            }
                        }
                    }
                }
            }
        }
        return inputs;
    }

    // Parse a single selector step clause into capture flag, engine prefix/shorthand, and body
    function parseStepClause(stepClause) {
        var s = stepClause.trim();
        var captured = false;
        if (s.startsWith('*')) {
            captured = true;
            s = s.substring(1).trim();
        }

        // Engine prefix parsing
        var engine = 'css';
        var body = s;
        var eqIdx = s.indexOf('=');
        if (eqIdx !== -1) {
            var prefix = s.substring(0, eqIdx).trim().toLowerCase();
            var knownEngines = [
                'css', 'xpath', 'text', 'text*', 'has-text', 'has-text*',
                'role', 'id', 'data-testid', 'testid', 'data-test-id', 'data-test', 'data-qa', 'data-cy',
                'data-ai', 'nth', 'visible', 'label', 'placeholder', 'alt', 'title'
            ];
            if (knownEngines.indexOf(prefix) !== -1 || prefix.startsWith('internal:')) {
                engine = prefix;
                body = s.substring(eqIdx + 1);
            }
        }

        // Shorthands
        if (engine === 'css') {
            var lower = s.toLowerCase();
            if (lower.startsWith('text:') || lower.startsWith('text*:') || lower.startsWith('has-text:') || lower.startsWith('has-text*:')) {
                var colonIdx = s.indexOf(':');
                engine = s.substring(0, colonIdx).trim().toLowerCase();
                body = s.substring(colonIdx + 1);
            } else if (s.startsWith('//') || s.startsWith('..') || s.startsWith('(')) {
                engine = 'xpath';
                body = s;
            } else if (s.startsWith('"') || s.startsWith("'")) {
                engine = 'text';
                body = s;
            } else if (/^xc[a-zA-Z0-9_\-]+$/.test(s)) {
                engine = 'data-ai';
                body = s;
            }
        }

        return {
            captured: captured,
            engine: engine,
            body: body
        };
    }

    // Returns true for engines that filter the current collection in place rather than querying descendants
    function isCollectionFilterEngine(engine) {
        return engine === 'nth' || engine === 'visible';
    }

    // Execute a single step on current set of elements
    function executeStep(currentNodes, stepClause) {
        var parsed = parseStepClause(stepClause);
        var captured = parsed.captured;
        var engine = parsed.engine;
        var body = parsed.body;

        var matched = [];
        if (engine === 'css') {
            matched = evaluateCss(currentNodes, body);
        } else if (engine === 'text' || engine === 'text*' || engine === 'has-text' || engine === 'has-text*' || engine === 'internal:text' || engine === 'internal:has-text') {
            var forceSubstring = engine.indexOf('*') !== -1;
            matched = evaluateText(currentNodes, body, forceSubstring);
        } else if (engine === 'role' || engine === 'internal:role') {
            matched = evaluateRole(currentNodes, body);
        } else if (engine === 'id') {
            matched = evaluateCss(currentNodes, '[id="' + unquote(body) + '"]');
        } else if (engine === 'data-testid' || engine === 'data-test-id' || engine === 'data-test' || engine === 'testid' || engine === 'internal:testid') {
            matched = evaluateCss(currentNodes, '[data-testid="' + unquote(body) + '"], [data-test-id="' + unquote(body) + '"], [data-test="' + unquote(body) + '"]');
        } else if (engine === 'data-qa') {
            matched = evaluateCss(currentNodes, '[data-qa="' + unquote(body) + '"]');
        } else if (engine === 'data-cy') {
            matched = evaluateCss(currentNodes, '[data-cy="' + unquote(body) + '"]');
        } else if (engine === 'data-ai') {
            matched = evaluateCss(currentNodes, '[data-ai="' + unquote(body) + '"]');
        } else if (engine === 'label' || engine === 'internal:label') {
            matched = evaluateLabel(currentNodes, body);
        } else if (engine === 'placeholder') {
            matched = evaluateCss(currentNodes, '[placeholder="' + unquote(body) + '"]');
        } else if (engine === 'alt') {
            matched = evaluateCss(currentNodes, '[alt="' + unquote(body) + '"]');
        } else if (engine === 'title') {
            matched = evaluateCss(currentNodes, '[title="' + unquote(body) + '"]');
        } else if (engine === 'visible') {
            var wantVisible = body.trim().toLowerCase() === 'true';
            matched = currentNodes.filter(function(el) {
                return isElementVisible(el) === wantVisible;
            });
        } else if (engine === 'nth') {
            var n = parseInt(body.trim(), 10);
            if (!isNaN(n)) {
                if (n < 0) n = currentNodes.length + n;
                if (n >= 0 && n < currentNodes.length) {
                    matched = [currentNodes[n]];
                }
            }
        } else if (engine === 'xpath') {
            // XPath strictly does NOT pierce shadow DOM
            var xRes = document.evaluate(body, root, null, XPathResult.ORDERED_NODE_SNAPSHOT_TYPE, null);
            for (var xi = 0; xi < xRes.snapshotLength; xi++) {
                matched.push(xRes.snapshotItem(xi));
            }
        }

        return {
            elements: matched,
            captured: captured,
            engine: engine
        };
    }

    // Main evaluation loop over >> chain
    var clauses = splitClauses(rawSelector);
    if (clauses.length === 0) return [];

    var currentNodes = [root];
    var capturedElements = null;
    var captureTracksCurrent = false;

    for (var i = 0; i < clauses.length; i++) {
        var stepResult = executeStep(currentNodes, clauses[i]);
        if (stepResult.captured) {
            capturedElements = stepResult.elements;
            captureTracksCurrent = true;
        } else if (captureTracksCurrent && isCollectionFilterEngine(stepResult.engine)) {
            capturedElements = stepResult.elements;
        } else {
            captureTracksCurrent = false;
        }
        currentNodes = stepResult.elements;
        if (currentNodes.length === 0) break;
        if (i < clauses.length - 1 && currentNodes.length > 1) {
            var nextClause = parseStepClause(clauses[i + 1]);
            // Collection-filtering engines (nth=, visible=) operate on currentNodes directly rather than
            // querying descendants; single-node probes trivially match nth=0/nth=-1/visible=* and would prune outer containers.
            if (!isCollectionFilterEngine(nextClause.engine)) {
                var productiveNodes = [];
                for (var c = 0; c < currentNodes.length; c++) {
                    var testSubRes = executeStep([currentNodes[c]], clauses[i + 1]);
                    if (testSubRes.elements.length > 0) {
                        productiveNodes.push(currentNodes[c]);
                    }
                }

                if (productiveNodes.length > 1) {
                    var innermostProductive = productiveNodes.filter(function(a) {
                        return !productiveNodes.some(function(b) {
                            return a !== b && composedContains(a, b);
                        });
                    });
                    if (innermostProductive.length > 0) {
                        currentNodes = innermostProductive;
                        if (captureTracksCurrent) {
                            capturedElements = currentNodes;
                        }
                    }
                } else if (productiveNodes.length === 1) {
                    currentNodes = productiveNodes;
                    if (captureTracksCurrent) {
                        capturedElements = currentNodes;
                    }
                }
            }
        }
    }

    return capturedElements !== null ? capturedElements : currentNodes;
})(arguments[0], arguments[1]);
