// ============================================================================
// Neodymium Aura Dashboard - Test Execution & Status Polling Engine
// ============================================================================

var wasInLiveRunView = false;
var lastKnownRunning = false;
var pollingIntervalId = null;
var lastLogIndex = 0;
var lastEventIndex = 0;
var currentPollSession = 0;
var serverSessionId = null;
var userAborted = false;

window.wasInLiveRunView = wasInLiveRunView;
window.lastKnownRunning = lastKnownRunning;
window.userAborted = userAborted;

function openInteractiveConsoleViewLive(url) {
    wasInLiveRunView = true;
    window.wasInLiveRunView = true;
    const iframe = document.getElementById('interactiveConsoleIframe');
    let targetUrl = url;
    if (iframe && iframe.src && iframe.src.includes('interactive_console.html') && iframe.src !== 'about:blank') {
        targetUrl = iframe.src;
    } else if (url && url.includes('interactive_console.html') && !url.includes('dataUrl=')) {
        const buster = Date.now();
        targetUrl = url + (url.includes('?') ? '&' : '?') + 't=' + encodeURIComponent(buster);
    }
    if (typeof openInteractiveConsoleView === 'function') {
        openInteractiveConsoleView(targetUrl);
    }
}
window.openInteractiveConsoleViewLive = openInteractiveConsoleViewLive;

function renderLiveTestList() {
    const testsList = document.getElementById('historyTestsList');
    if (!testsList) return;

    let liveTests = activeRunStats.tests || [];
    if (liveTests.length === 0 && activeRunStats.activeFile) {
        liveTests = [{ file: activeRunStats.activeFile, id: null }];
    }

    if (liveTests.length === 0) {
        testsList.innerHTML = `<div style="text-align: center; color: var(--text-secondary); font-style: italic; padding: 20px;">No tests available.</div>`;
        return;
    }

    const activeFile = activeRunStats.activeFile || '';
    const activeTestId = activeRunStats.activeTestId || '';

    let activeIdx = -1;
    if (activeFile) {
        if (activeTestId) {
            const normalizeId = (id) => {
                if (!id) return '';
                let s = String(id).trim().toLowerCase();
                if (s.startsWith('dataset ')) {
                    s = s.substring(8).trim();
                }
                return s;
            };
            const normActive = normalizeId(activeTestId);
            activeIdx = liveTests.findIndex(t => t.file === activeFile && t.id && normalizeId(t.id) === normActive);
        }
        if (activeIdx < 0) {
            activeIdx = liveTests.findIndex(t => t.file === activeFile);
        }
    }

    testsList.innerHTML = liveTests.map((t, idx) => {
        const isCurrent = (activeIdx >= 0) ? (idx === activeIdx) : (t.file === activeFile);
        const isDone = liveCompletedFiles.has(t.file) || (activeIdx >= 0 && idx < activeIdx);
        const isPending = !isDone && !isCurrent;

        let cardStyle = '';
        let iconHtml = '';
        let onclick = '';
        let cursor = 'pointer';

        if (isCurrent) {
            cardStyle = 'background-color: var(--bg-hover); border-left: 3px solid var(--accent);';
            iconHtml = `<span class="material-symbols-outlined spinner" style="color: var(--accent); margin-left: 6px; flex-shrink: 0; font-size: 14px;">progress_activity</span>`;
            onclick = `onclick="openInteractiveConsoleViewLive('/interactive_console.html')"`;
        } else if (isDone) {
            cardStyle = 'opacity: 0.80;';
            iconHtml = `<span class="material-symbols-outlined" style="color: var(--success, #22c55e); margin-left: 6px; flex-shrink: 0; font-size: 14px;">check_circle</span>`;
            onclick = `onclick="openInteractiveConsoleViewLive('/interactive_console.html')"`;
        } else {
            cardStyle = 'opacity: 0.40; pointer-events: none;';
            iconHtml = `<span class="material-symbols-outlined" style="color: var(--text-secondary); margin-left: 6px; flex-shrink: 0; font-size: 14px;">schedule</span>`;
            cursor = 'default';
        }

        const label = t.file ? t.file.replace(/\\/g, '/').split('/').pop() : t.file;
        
        let datasetPart = '';
        if (t.id) {
            const isNumeric = /^\d+$/.test(String(t.id).trim());
            datasetPart = isNumeric ? ` · Dataset ${t.id}` : ` · ${t.id}`;
        }

        const cardClass = isCurrent ? 'test-card active' : 'test-card';
        return `<div class="${cardClass}" style="cursor: ${cursor}; ${cardStyle}" ${onclick}>
            <div class="test-card-title-row" style="display: flex; justify-content: space-between; align-items: center;">
                <span class="test-card-label" style="word-break: break-all; flex: 1;" title="${t.file}">${label}${datasetPart}</span>
                <div style="display: flex; align-items: center; gap: 4px; flex-shrink: 0;">
                    ${iconHtml}
                </div>
            </div>
        </div>`;
    }).join('');

    requestAnimationFrame(() => {
        const activeCard = testsList.querySelector('.test-card.active');
        if (activeCard) {
            activeCard.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
        }
    });
}
window.renderLiveTestList = renderLiveTestList;

function openCurrentRunView() {
    wasInLiveRunView = true;
    window.wasInLiveRunView = true;
    const colRuns = document.getElementById('colRuns');
    if (colRuns) {
        colRuns.classList.remove('col-minimized');
        colRuns.style.width = '320px';
    }

    const colTests = document.getElementById('colTests');
    const historyResizer2 = document.getElementById('historyResizer2');
    if (colTests) {
        colTests.classList.remove('col-minimized');
        colTests.style.display = 'flex';
        colTests.style.width = '280px';
    }
    if (historyResizer2) historyResizer2.style.display = 'block';

    renderLiveTestList();
    openInteractiveConsoleViewLive('/interactive_console.html');
}
window.openCurrentRunView = openCurrentRunView;

function updateRunButtons() {
    const runQueueBtn = document.getElementById('runQueueBtn');
    const runCurrentTestBtn = document.getElementById('runCurrentTestBtn');
    const stopQueueBtn = document.getElementById('stopQueueBtn');
    const btnInteractiveConsole = document.getElementById('btnInteractiveConsole');
    const terminalInteractiveBtn = document.getElementById('terminalInteractiveBtn');
    const runInteractiveConsoleBtn = document.getElementById('runInteractiveConsoleBtn');

    const optInteractive = document.getElementById('optInteractive');
    const isInteractiveEnabled = optInteractive ? optInteractive.checked : true;
    const showInteractiveButtons = isRunning && isInteractiveEnabled;

    if (btnInteractiveConsole) {
        btnInteractiveConsole.style.display = showInteractiveButtons ? 'inline-flex' : 'none';
    }
    if (terminalInteractiveBtn) {
        terminalInteractiveBtn.style.display = showInteractiveButtons ? 'inline-flex' : 'none';
    }
    if (runInteractiveConsoleBtn) {
        if (showInteractiveButtons) {
            runInteractiveConsoleBtn.classList.remove('d-none');
            runInteractiveConsoleBtn.classList.add('d-flex');
        } else {
            runInteractiveConsoleBtn.classList.add('d-none');
            runInteractiveConsoleBtn.classList.remove('d-flex');
        }
    }

    if (isRunning) {
        if (runQueueBtn) {
            runQueueBtn.classList.add('d-none');
            runQueueBtn.classList.remove('d-flex');
        }
        if (runCurrentTestBtn) {
            runCurrentTestBtn.classList.add('d-none');
            runCurrentTestBtn.classList.remove('d-flex');
        }
        if (stopQueueBtn) {
            stopQueueBtn.classList.remove('d-none');
            stopQueueBtn.classList.add('d-flex');
        }
    } else {
        if (stopQueueBtn) {
            stopQueueBtn.classList.add('d-none');
            stopQueueBtn.classList.remove('d-flex');
        }
        if (runQueueBtn) {
            runQueueBtn.classList.remove('d-none');
            runQueueBtn.classList.add('d-flex');
        }
        if (runCurrentTestBtn) {
            const executable = (typeof window.isActiveEditingFileExecutable === 'function')
                ? window.isActiveEditingFileExecutable()
                : true;
            if (activeEditingFile) {
                runCurrentTestBtn.classList.remove('d-none');
                runCurrentTestBtn.classList.add('d-flex');
                runCurrentTestBtn.disabled = !executable;
                runCurrentTestBtn.title = executable
                    ? 'Run currently open test playbook'
                    : 'Cannot run: file is non-executable (no steps or has syntax error)';
            } else {
                runCurrentTestBtn.classList.add('d-none');
                runCurrentTestBtn.classList.remove('d-flex');
                runCurrentTestBtn.disabled = false;
                runCurrentTestBtn.title = 'Run currently open test playbook';
            }
        }
    }
}
window.updateRunButtons = updateRunButtons;

function stopQueue() {
    userAborted = true;
    window.userAborted = true;
    window._pendingRunStart = null;
    window._runAlreadyAutoOpened = false;
    fetch('/api/stop', { method: 'POST' }).catch(e => console.error('Failed to stop queue', e));
    isRunning = false;
    window.isRunning = false;
    if (typeof closeInteractiveConsoleView === 'function') {
        closeInteractiveConsoleView();
    }
    updateRunButtons();
    if (typeof updateCenterLayout === 'function') updateCenterLayout();
}
window.stopQueue = stopQueue;

// ============================================================================
// Neodymium Aura AI - API Key Pre-Flight Verification & Session Dismissal
// ============================================================================

let pendingRunCallback = null;

function getAuraAppConfig() {
    const configEl = document.getElementById('auraAppConfig');
    let hasKey = window.AURA_HAS_API_KEY;
    let ignored = window.AURA_API_KEY_WARNING_IGNORED;
    let projId = window.AURA_PROJECT_ID;

    if (configEl) {
        if (hasKey === undefined) {
            hasKey = configEl.getAttribute('data-has-api-key') === 'true';
            window.AURA_HAS_API_KEY = hasKey;
        }
        if (ignored === undefined) {
            ignored = configEl.getAttribute('data-api-key-warning-ignored') === 'true';
            window.AURA_API_KEY_WARNING_IGNORED = ignored;
        }
        if (!projId) {
            projId = configEl.getAttribute('data-project-id') || '';
            window.AURA_PROJECT_ID = projId;
        }
    }

    return {
        hasApiKey: !!window.AURA_HAS_API_KEY,
        warningIgnored: !!window.AURA_API_KEY_WARNING_IGNORED,
        projectId: window.AURA_PROJECT_ID || ''
    };
}
window.getAuraAppConfig = getAuraAppConfig;

function isApiKeyWarningIgnored() {
    const cfg = getAuraAppConfig();
    if (cfg.warningIgnored) {
        return true;
    }
    if (cfg.projectId) {
        const stored = sessionStorage.getItem('neodymium_aura_ignore_api_key_' + cfg.projectId);
        if (stored === 'true') {
            window.AURA_API_KEY_WARNING_IGNORED = true;
            return true;
        }
    }
    return false;
}
window.isApiKeyWarningIgnored = isApiKeyWarningIgnored;

function hasConfiguredApiKey() {
    const cfg = getAuraAppConfig();
    return cfg.hasApiKey;
}
window.hasConfiguredApiKey = hasConfiguredApiKey;

function showApiKeyWarningModal() {
    const modal = document.getElementById('apiKeyWarningModal');
    if (modal) {
        modal.style.display = 'flex';
    }
}
window.showApiKeyWarningModal = showApiKeyWarningModal;

function closeApiKeyWarningModal() {
    const modal = document.getElementById('apiKeyWarningModal');
    if (modal) {
        modal.style.display = 'none';
    }
}
window.closeApiKeyWarningModal = closeApiKeyWarningModal;

function checkApiKeyBeforeRun(event, callback) {
    if (hasConfiguredApiKey() || isApiKeyWarningIgnored()) {
        return true;
    }

    if (event) {
        event.preventDefault();
        event.stopImmediatePropagation();
    }

    pendingRunCallback = callback || null;
    showApiKeyWarningModal();
    return false;
}
window.checkApiKeyBeforeRun = checkApiKeyBeforeRun;

function triggerRunQueue() {
    prepareClientForExecution();
    if (typeof htmx !== 'undefined') {
        htmx.ajax('POST', '/api/run', { swap: 'none' });
    }
}
window.triggerRunQueue = triggerRunQueue;

function triggerRunCurrentTest() {
    if (typeof window.isActiveEditingFileExecutable === 'function' && !window.isActiveEditingFileExecutable()) {
        if (typeof showToast === 'function') {
            showToast('Cannot run non-executable YAML file without steps.', 'error');
        }
        return;
    }
    prepareClientForExecution();
    if (typeof htmx !== 'undefined') {
        const fileToRun = (typeof activeEditingFile !== 'undefined' && activeEditingFile) || window.activeEditingFile;
        const vals = fileToRun ? { file: fileToRun } : {};
        htmx.ajax('POST', '/api/run?runCurrent=true', { swap: 'none', values: vals });
    }
}
window.triggerRunCurrentTest = triggerRunCurrentTest;

async function ignoreApiKeyWarningAndRun() {
    closeApiKeyWarningModal();
    window.AURA_API_KEY_WARNING_IGNORED = true;
    const cfg = getAuraAppConfig();
    if (cfg.projectId) {
        sessionStorage.setItem('neodymium_aura_ignore_api_key_' + cfg.projectId, 'true');
    }

    try {
        await fetch('/api/settings/ignore-api-key-warning', { method: 'POST' });
    } catch (e) {
        console.warn('Failed to register ignored warning on server:', e);
    }

    if (typeof pendingRunCallback === 'function') {
        const cb = pendingRunCallback;
        pendingRunCallback = null;
        cb();
    } else {
        triggerRunQueue();
    }
}
window.ignoreApiKeyWarningAndRun = ignoreApiKeyWarningAndRun;

function openSettingsForApiKey() {
    closeApiKeyWarningModal();
    pendingRunCallback = null;
    if (typeof openSettingsModal === 'function') {
        Promise.resolve(openSettingsModal()).then((modal) => {
            if (!modal) return;
            if (typeof switchSettingsTab === 'function') {
                switchSettingsTab('general');
            }

            let targetValInput = null;
            const devNeoCard = document.getElementById('group-dev-neodymium-properties');
            if (devNeoCard) {
                const content = devNeoCard.querySelector('.settings-group-content');
                const arrow = devNeoCard.querySelector('.accordion-arrow');
                if (content) content.style.display = 'block';
                if (arrow) arrow.classList.add('open');

                const rows = Array.from(devNeoCard.querySelectorAll('#devNeoRowsContainer .dev-neo-row'));
                const existingRow = rows.find(row => {
                    const keyInput = row.querySelector('.dev-neo-key-input');
                    return keyInput && keyInput.value.trim().toLowerCase() === 'neodymium.ai.apikey';
                });

                if (existingRow) {
                    if (typeof syncDevNeoRowInputType === 'function') {
                        syncDevNeoRowInputType(existingRow);
                    }
                    targetValInput = existingRow.querySelector('.dev-neo-val-input');
                } else {
                    const emptyRow = rows.find(row => {
                        const keyInput = row.querySelector('.dev-neo-key-input');
                        const valInput = row.querySelector('.dev-neo-val-input');
                        return keyInput && valInput
                            && keyInput.value.trim() === ''
                            && valInput.value.trim() === '';
                    });
                    if (emptyRow) {
                        const keyInput = emptyRow.querySelector('.dev-neo-key-input');
                        keyInput.value = 'neodymium.ai.apiKey';
                        emptyRow.dataset.prefilledDraft = 'true';
                        emptyRow.dataset.prefilledKey = 'neodymium.ai.apiKey';
                        if (typeof handleDevNeoRowInput === 'function') {
                            handleDevNeoRowInput(keyInput);
                        }
                        targetValInput = emptyRow.querySelector('.dev-neo-val-input');
                    }
                }
            }

            const keyInput = targetValInput || document.querySelector('input[name*="neodymium.ai.apiKey"]');
            if (keyInput) {
                if (typeof keyInput.scrollIntoView === 'function') {
                    keyInput.scrollIntoView({ block: 'nearest' });
                }
                keyInput.focus();
                keyInput.select();
            }
        }).catch(() => {});
    }
}
window.openSettingsForApiKey = openSettingsForApiKey;

// HTMX pre-flight confirmation listener for test execution
document.addEventListener('htmx:confirm', function(evt) {
    if (evt.target && (evt.target.id === 'runQueueBtn' || evt.target.id === 'runCurrentTestBtn')) {
        if (!hasConfiguredApiKey() && !isApiKeyWarningIgnored()) {
            evt.preventDefault();
            const targetBtn = evt.target;
            showApiKeyWarningModal();
            pendingRunCallback = function() {
                if (evt.detail && typeof evt.detail.issueRequest === 'function') {
                    prepareClientForExecution();
                    evt.detail.issueRequest(true);
                } else if (targetBtn.id === 'runQueueBtn') {
                    triggerRunQueue();
                } else {
                    triggerRunCurrentTest();
                }
            };
        }
    }
});

function prepareClientForExecution() {
    userAborted = false;
    window.userAborted = false;
    isRunning = true;
    consoleOpened = true;
    consoleCollapsed = false;
    lastKnownRunning = true;
    window.isRunning = true;
    window.consoleOpened = true;
    window.consoleCollapsed = false;
    window.lastKnownRunning = true;
    window._runAlreadyAutoOpened = true;
    window._pendingRunStart = Date.now();
    currentPollSession++;
    lastLogIndex = 0;
    lastEventIndex = 0;

    activeRunStats.running = true;
    activeRunStats.startTime = new Date();
    activeRunStats.total = 0;
    activeRunStats.passed = 0;
    activeRunStats.failed = 0;
    activeRunStats.skipped = 0;
    activeRunStats.activeFile = null;
    activeRunStats.activeTestId = null;
    activeRunStats.tests = [];
    liveCompletedFiles.clear();
    liveLastActiveFile = null;

    const summaryEl = document.getElementById('consoleMinimizedSummary');
    if (summaryEl) {
        summaryEl.innerHTML = `<span class="console-summary-running" style="display: inline-flex; align-items: center; gap: 4px;">
            <span class="material-symbols-outlined spinner" style="font-size: 12px; color: var(--accent);">progress_activity</span>
            <span id="consoleRunningText">Running tests...</span>
        </span>`;
    }

    const runSpinner = document.getElementById('runSpinner');
    const terminalConsole = document.getElementById('terminalConsole');
    if (runSpinner) runSpinner.style.display = 'inline-block';
    if (typeof updateCenterLayout === 'function') updateCenterLayout();
    updateRunButtons();
    if (terminalConsole) terminalConsole.innerHTML = 'Connecting to run stream...\n';
    hasShownStartMessage = false;
    lastLineWasAi = false;
    if (typeof startPolling === 'function') {
        startPolling();
    } else if (typeof pollStatus === 'function') {
        pollStatus();
    }
}
window.prepareClientForExecution = prepareClientForExecution;

async function rerunFullRun(runConfigJson) {
    if (isRunning) return;
    if (!checkApiKeyBeforeRun(null, () => rerunFullRun(runConfigJson))) return;
    let payload;
    try {
        payload = JSON.parse(runConfigJson);
    } catch (e) {
        if (typeof showToast === 'function') showToast('Invalid run configuration — cannot rerun.', 'error');
        return;
    }

    prepareClientForExecution();
    activeRunStats.tests = (payload.datasets || []).map(d => ({ file: d.file, id: d.id }));

    try {
        const res = await fetch('/api/run', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(payload)
        });
        const data = await res.json();
        if (data.error) {
            if (typeof showToast === 'function') showToast('Re-run failed to start: ' + data.error, 'error');
            isRunning = false;
            window.isRunning = false;
            activeRunStats.running = false;
            consoleOpened = false;
            window.consoleOpened = false;
            if (typeof updateCenterLayout === 'function') updateCenterLayout();
        }
    } catch (e) {
        if (typeof showToast === 'function') showToast('Failed to start re-run: ' + e.message, 'error');
        isRunning = false;
        window.isRunning = false;
        activeRunStats.running = false;
        consoleOpened = false;
        window.consoleOpened = false;
        if (typeof updateCenterLayout === 'function') updateCenterLayout();
    }
}
window.rerunFullRun = rerunFullRun;

async function rerunSingleTest(payloadJson) {
    await rerunFullRun(payloadJson);
}
window.rerunSingleTest = rerunSingleTest;

var lastLineWasAi = false;
window.lastLineWasAi = lastLineWasAi;
var logFilterAiOnly = true;
window.logFilterAiOnly = logFilterAiOnly;
var logFilterErrorsOnly = false;
window.logFilterErrorsOnly = logFilterErrorsOnly;

const AI_LOG_EMOJIS_REGEX = /[🤖🧠💭🔧📥🎯🚀🎬🏁🏆👣🔮⚙✨🔍▶✅❌🛑⚠️⚖🔄📊🐞🐛🚨📸💾📜📂⏱🎟⚡💬📌💡🧬🚫•]/u;

const MAVEN_EXCLUDE_PREFIXES = [
    '[info] scanning for projects',
    '[info] --<',
    '[info] building ',
    '[info] --- ',
    '[info] nothing to compile',
    '[info] recompiling the module',
    '[info] compiling ',
    '[info] copying ',
    '[info] using \'utf-8\' encoding',
    '[info] using auto detected provider',
    '[info] running yaml test:',
    '[info] running com.xceptance',
    '[info] tests run:',
    '[info] results:',
    '[info] build success',
    '[info] build failure',
    '[info] total time:',
    '[info] finished at:',
    '[info] command: mvn',
    '[info] skip non existing resource',
    '[info] deleting ',
    '[info] spawning maven subprocess',
    '[info] active maven process',
    '[info] queue execution completed',
    'warning: a terminally deprecated method',
    'warning: please consider reporting this',
    'warning: sun.misc.unsafe',
    'slf4j(w):',
    'slf4j(i):',
    'starting configuration org.apache.logging',
    'stopping configuration org.apache.logging',
    'configuration org.apache.logging',
    'this test uses neodymium library',
    'custom environment data was added'
];

const AI_SUPPRESS_CONTAINS = [
    // Wire logs & HTTP client dumps
    'request:',
    'response:',
    'logginghttpclient',
    'llmcommunicationlogger',
    'dev.langchain4j',
    'org.neodymium.ai.client.communication',
    'okhttp',
    'http/1.',
    'http/2',
    // JSON wire body keys & structures
    '"text" :',
    '"contents" :',
    '"role" :',
    '"parts" :',
    '"functiondeclarations"',
    '"functioncall"',
    '"toolresponse"',
    '"systeminstruction"',
    '"generationconfig"',
    '"inline_data"',
    '"inlinedata"',
    '"mime_type"',
    '"mimetype"',
    '"thought_signature"',
    '"thoughtsignature"',
    '"candidates"',
    '"usagemetadata"',
    '"prompttokencount"',
    '"candidatestokencount"',
    '"totaltokencount"',
    '"finishreason"',
    '"safetyratings"',
    // Internal dumps & class warnings
    'available native tools',
    'conversation context for turn',
    'registered native tools',
    'class path contains multiple slf4j',
    'registered ai action plugin:'
];

const AI_SUPPRESS_PATTERNS = [
    /^\s*"[a-zA-Z0-9_-]+"\s*:/,                                              // JSON object properties (e.g. "text" :, "role" :)
    /^[{}[\],":\s]+$/,                                                      // Pure JSON structural punctuation
    /^(?:request|response|content-type|content-length|accept|authorization|user-agent|host|date|transfer-encoding):\s*/i, // HTTP headers
    /^-\s*(?:method|url|headers|body|status code):\s*/i,                     // LangChain4j/OkHttp request/response blocks
    /^(?:->|<-)\s+(?:GET|POST|PUT|DELETE|\d{3}\b)/i                          // HTTP method & status lines
];

const AI_EXPLICIT_KEYWORDS = [
    'step [',
    'step 🧠',
    '👣 step',
    'step:',
    'agent turn #',
    'thought:',
    'tool call:',
    'result [',
    'goal accomplished',
    'starting agent tool loop',
    'llm reasoning',
    'llm proposed actions',
    'all steps completed successfully',
    'playbook saved',
    'playbook loaded',
    'loaded playbook',
    'visual rca diagnosis',
    'semantic verification',
    'starting test case',
    'test case completed',
    'ai execution statistics',
    'ai step execution statistics',
    'executing action',
    '[exec]',
    '[replay]'
];

function allowsAiContinuation(line) {
    if (!line) return false;
    const trimmed = line.trim();
    const lower = trimmed.toLowerCase();
    // Headlines that are strictly single-line headers should NEVER open an arbitrary indented continuation block:
    if (lower.includes('agent turn #') || lower.includes('starting agent tool loop') ||
        lower.includes('all steps completed') || lower.includes('goal accomplished') ||
        lower.startsWith('🤖') || lower.startsWith('🚀') || lower.startsWith('🎯') || lower.startsWith('🏁')) {
        return false;
    }
    // Genuine multiline blocks: thoughts, tool calls, tool results, banners, bullet items, findings
    if (lower.includes('thought:') || lower.includes('tool call:') || lower.includes('result [') ||
        lower.includes('llm reasoning') || lower.includes('llm proposed actions') ||
        lower.includes('suggested rewrite') || lower.includes('advisory finding') ||
        trimmed.startsWith('•') || trimmed.startsWith('║') || trimmed.startsWith('╔') ||
        trimmed.startsWith('💭') || trimmed.startsWith('🔧') || trimmed.startsWith('📥')) {
        return true;
    }
    // Indented lines that were themselves valid continuations (e.g. subsequent lines of a thought) can continue:
    return line.startsWith('   ') || line.startsWith('\t');
}
window.allowsAiContinuation = allowsAiContinuation;

function formatLogLineForDisplay(line) {
    if (!line) return line;
    // Strip standard Java/Log4j/Logback/Surefire logging boilerplate prefixes:
    // e.g. "15:20:49.742 [main] INFO org.neodymium.ai.pipeline.steps.AgentToolLoopStep -- 🚀 Starting..."
    // or   "2026-11-16 15:20:49.742 [main] INFO org.neodymium.ai.pipeline.steps.AgentToolLoopStep - 🚀 Starting..."
    // or   "15:20:49 [main] INFO dev.langchain4j.http-client: 🚀 Starting..."
    const match = line.match(/^(?:\d{4}-\d{2}-\d{2}[T ])?(\d{2}:\d{2}:\d{2})(?:\.\d+)?(?:\s+\[.*?\])?\s+(?:TRACE|DEBUG|INFO|WARN|ERROR|FATAL)(?:\s+[\w\.\$-]+)?(?:\s+--?|\s*:)\s+(.*)$/i);
    if (match) {
        return match[1] + ' ' + match[2];
    }
    return line;
}
window.formatLogLineForDisplay = formatLogLineForDisplay;

function isAiLogLine(line, previousWasAi) {
    if (!line) return false;
    const trimmed = line.trim();
    if (!trimmed) return false;

    const lower = trimmed.toLowerCase();

    // Check explicit build / maven noise
    if (MAVEN_EXCLUDE_PREFIXES.some(p => lower.startsWith(p))) {
        return false;
    }

    // Check suppressed debug dumps
    if (AI_SUPPRESS_CONTAINS.some(term => lower.includes(term))) {
        return false;
    }

    // Strip leading timestamp / log level / logger header for pattern testing
    const formatted = formatLogLineForDisplay(trimmed);
    const cleanContent = formatted.replace(/^(?:\d{2}:\d{2}:\d{2}\s+)?(?:\[?[A-Z]{3,5}\]?\s*[-:]?\s*)?/, '');

    // Check suppressed patterns (JSON properties, punctuation, HTTP wire headers)
    if (AI_SUPPRESS_PATTERNS.some(p => p.test(cleanContent) || p.test(trimmed))) {
        return false;
    }

    // Banner borders and dividers (stripping any leading timestamp/level)
    if (/^[╔╚║═─]{5,}$/.test(cleanContent)) {
        return true;
    }

    // Explicit AI emojis
    if (AI_LOG_EMOJIS_REGEX.test(line)) {
        return true;
    }

    // Explicit AI keywords / action patterns
    if (AI_EXPLICIT_KEYWORDS.some(k => lower.includes(k))) {
        return true;
    }

    // Continuation of previous AI block (e.g. multi-line thoughts, tool arguments, bullet items)
    if (previousWasAi && (line.startsWith('   ') || line.startsWith('\t') || line.startsWith('║') || (line.startsWith(' ') && !line.startsWith(' [INFO]')))) {
        return true;
    }

    return false;
}
window.isAiLogLine = isAiLogLine;

function toggleAiOnly(checked) {
    logFilterAiOnly = checked;
    window.logFilterAiOnly = logFilterAiOnly;
    refreshLogFiltering();
}
window.toggleAiOnly = toggleAiOnly;

function toggleErrorsOnly(checked) {
    logFilterErrorsOnly = checked;
    window.logFilterErrorsOnly = logFilterErrorsOnly;
    refreshLogFiltering();
}
window.toggleErrorsOnly = toggleErrorsOnly;

let consoleLogsSaveTimeout = null;

function debouncedSaveConsoleLogs() {
    if (consoleLogsSaveTimeout) return;
    consoleLogsSaveTimeout = setTimeout(() => {
        consoleLogsSaveTimeout = null;
        const terminalConsole = document.getElementById('terminalConsole');
        if (terminalConsole) {
            try {
                localStorage.setItem('aura_previous_console_logs', terminalConsole.innerHTML);
            } catch (e) {
                // ignore quota or storage errors
            }
        }
    }, 1000);
}

function refreshLogFiltering() {
    const terminalConsole = document.getElementById('terminalConsole');
    if (!terminalConsole) return;
    const logLines = terminalConsole.querySelectorAll('.log-line');
    let prevAi = false;
    logLines.forEach(line => {
        const text = line.textContent;
        const isErrorOrWarn = line.classList.contains('log-error') || text.includes('[ERROR]') || text.includes('[WARN]') || text.includes('[FATAL]') || text.includes('❌') || text.includes('🛑');

        const matchesErrorFilter = !logFilterErrorsOnly || isErrorOrWarn;
        const matchesAiFilter = !logFilterAiOnly || isAiLogLine(text, prevAi);

        if (logFilterAiOnly) {
            prevAi = matchesAiFilter && !text.trim().startsWith('╚') && allowsAiContinuation(text);
        }

        if (matchesErrorFilter && matchesAiFilter) {
            line.style.display = 'block';
        } else {
            line.style.display = 'none';
        }
    });
    lastLineWasAi = prevAi;
}
window.refreshLogFiltering = refreshLogFiltering;

function appendLog(line) {
    appendLogsBatch([line]);
}
window.appendLog = appendLog;

function appendLogsBatch(lines) {
    if (!lines || lines.length === 0) return;
    const terminalConsole = document.getElementById('terminalConsole');
    if (!terminalConsole) return;

    if (terminalConsole.innerHTML.includes('Console idle.') || terminalConsole.innerHTML.includes('Connecting to run stream...')) {
        terminalConsole.innerHTML = '';
        lastLineWasAi = false;
        if (logFilterAiOnly && !hasShownStartMessage) {
            hasShownStartMessage = true;
            window.hasShownStartMessage = true;
            const startLine = '🤖 Test runner started. Compiling and initializing AI tests (this may take a few seconds)...';
            terminalConsole.insertAdjacentHTML('beforeend', `<div class="log-line log-info" style="display: block; margin: 0; padding: 0;">${startLine}</div>`);
        }
    }

    let batchHtml = '';
    for (let i = 0; i < lines.length; i++) {
        const line = lines[i];
        const isErrorOrWarn = line.includes('[ERROR]') || line.includes('[WARN]') || line.includes('[FATAL]') || line.includes('❌') || line.includes('🛑');

        const matchesAiFilter = !logFilterAiOnly || isAiLogLine(line, lastLineWasAi);
        if (logFilterAiOnly) {
            lastLineWasAi = matchesAiFilter && !line.trim().startsWith('╚') && allowsAiContinuation(line);
        }

        const matchesErrorFilter = !logFilterErrorsOnly || isErrorOrWarn;
        const displayStyle = (matchesErrorFilter && matchesAiFilter) ? 'block' : 'none';
        const displayLine = formatLogLineForDisplay(line);
        const escapedLine = displayLine.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
        const cssClass = isErrorOrWarn ? 'log-error' : 'log-info';

        batchHtml += `<div class="log-line ${cssClass}" style="display: ${displayStyle}; margin: 0; padding: 0;">${escapedLine}</div>`;
    }

    terminalConsole.insertAdjacentHTML('beforeend', batchHtml);
    terminalConsole.scrollTop = terminalConsole.scrollHeight;

    debouncedSaveConsoleLogs();
}
window.appendLogsBatch = appendLogsBatch;

function restorePreviousConsoleLogs() {
    const terminalConsole = document.getElementById('terminalConsole');
    if (!terminalConsole) return;
    try {
        const storedLogs = localStorage.getItem('aura_previous_console_logs');
        if (storedLogs && (terminalConsole.innerHTML.includes('Console idle.') || !terminalConsole.innerHTML.trim())) {
            terminalConsole.innerHTML = storedLogs;
        }
    } catch (e) {
        // ignore
    }
}
window.restorePreviousConsoleLogs = restorePreviousConsoleLogs;
document.addEventListener('DOMContentLoaded', restorePreviousConsoleLogs);

function copyTerminalOutput() {
    const terminalConsole = document.getElementById('terminalConsole');
    if (!terminalConsole) return;

    const logLines = terminalConsole.querySelectorAll('.log-line');
    let textToCopy = '';

    if (logLines.length > 0) {
        const visibleLines = [];
        logLines.forEach(line => {
            if (line.style.display !== 'none' && window.getComputedStyle(line).display !== 'none') {
                visibleLines.push(line.textContent);
            }
        });
        textToCopy = visibleLines.join('\n');
    } else {
        textToCopy = terminalConsole.textContent;
    }

    const copyIcon = document.getElementById('copyTerminalIcon');
    const copyText = document.getElementById('copyTerminalText');

    const showFeedback = () => {
        if (copyIcon && copyText) {
            copyIcon.textContent = 'check';
            copyText.textContent = 'Copied!';
            setTimeout(() => {
                copyIcon.textContent = 'content_copy';
                copyText.textContent = 'Copy';
            }, 2000);
        }
    };

    if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(textToCopy).then(showFeedback).catch(() => {
            fallbackCopyText(textToCopy, showFeedback);
        });
    } else {
        fallbackCopyText(textToCopy, showFeedback);
    }
}
window.copyTerminalOutput = copyTerminalOutput;

function fallbackCopyText(text, callback) {
    const textArea = document.createElement('textarea');
    textArea.value = text;
    textArea.style.position = 'fixed';
    textArea.style.left = '-999999px';
    textArea.style.top = '-999999px';
    document.body.appendChild(textArea);
    textArea.focus();
    textArea.select();
    try {
        document.execCommand('copy');
        if (callback) callback();
    } catch (err) {
        console.error('Fallback copy failed', err);
    }
    document.body.removeChild(textArea);
}

let serverFailureCount = 0;
let isServerOffline = false;

function setServerOffline(offline, message) {
    isServerOffline = offline;
    const banner = document.getElementById('serverOfflineBanner');
    const msgEl = document.getElementById('serverOfflineMessage');
    if (banner) {
        if (offline) {
            banner.style.display = 'flex';
            document.body.classList.add('server-offline-active');
            if (msgEl && message) {
                msgEl.innerText = message;
            }
        } else {
            banner.style.display = 'none';
            document.body.classList.remove('server-offline-active');
        }
    }
    const apiKeyBanner = document.getElementById('apiKeyBanner');
    const apiKeyBannerText = document.getElementById('apiKeyBannerText');
    if (apiKeyBanner && apiKeyBannerText) {
        if (offline) {
            apiKeyBanner.style.display = 'block';
            apiKeyBannerText.innerHTML = message || "Server is offline or unreachable.";
        } else if (apiKeyBannerText.innerHTML.includes('offline')) {
            apiKeyBanner.style.display = 'none';
        }
    }
}
window.setServerOffline = setServerOffline;

async function checkServerConnectivity(manual = false) {
    const msgEl = document.getElementById('serverOfflineMessage');
    if (manual && msgEl) {
        msgEl.innerText = "Attempting to reconnect to Neodymium AI Manager...";
    }
    try {
        const activeClientId = (typeof clientId !== 'undefined') ? clientId : (window.clientId || 'default');
        const res = await fetch('/api/status?clientId=' + encodeURIComponent(activeClientId), { method: 'GET', cache: 'no-store' });
        if (res.ok) {
            serverFailureCount = 0;
            if (isServerOffline) {
                setServerOffline(false);
                if (typeof startPolling === 'function') {
                    startPolling();
                } else if (typeof pollStatus === 'function') {
                    pollStatus();
                }
            }
            return true;
        } else {
            serverFailureCount++;
            if (serverFailureCount >= 2 || manual) {
                setServerOffline(true, "Neodymium AI Manager server returned HTTP " + res.status + ". Reconnecting...");
            }
            return false;
        }
    } catch (e) {
        serverFailureCount++;
        if (serverFailureCount >= 2 || manual) {
            setServerOffline(true, "Neodymium AI Manager server is offline or unreachable. Reconnecting...");
        }
        return false;
    }
}
window.checkServerConnectivity = checkServerConnectivity;

document.addEventListener('htmx:sendError', () => {
    serverFailureCount++;
    if (serverFailureCount >= 2) {
        setServerOffline(true, "Neodymium AI Manager server is offline or unreachable. Reconnecting...");
    }
});

document.addEventListener('htmx:responseError', (evt) => {
    if (evt.detail && evt.detail.xhr && evt.detail.xhr.status === 0) {
        serverFailureCount++;
        if (serverFailureCount >= 2) {
            setServerOffline(true, "Neodymium AI Manager server is offline or unreachable. Reconnecting...");
        }
    }
});

function safeEscape(str) {
    if (typeof escapeHtml === 'function') return escapeHtml(str);
    if (!str) return '';
    return String(str).replace(/[&<>"']/g, function(m) {
        return ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[m];
    });
}

function updateConsoleMinimizedSummary(statusData) {
    const summaryEl = document.getElementById('consoleMinimizedSummary');
    if (!summaryEl) return;

    if (statusData.running) {
        let runningText = '';
        if (statusData.progressText) {
            runningText = statusData.progressText.toLowerCase().startsWith('running')
                ? statusData.progressText
                : 'Running: ' + statusData.progressText;
        } else if (statusData.total !== undefined && statusData.total > 0) {
            const scheduled = statusData.scheduledCount || statusData.total;
            runningText = `Running ${statusData.total} of ${scheduled} tests`;
        } else {
            runningText = 'Running tests...';
        }
        if (statusData.formattedDuration) {
            runningText += ` (${statusData.formattedDuration})`;
        }
        summaryEl.innerHTML = `<span class="console-summary-running" style="display: inline-flex; align-items: center; gap: 4px;">
            <span class="material-symbols-outlined spinner" style="font-size: 12px; color: var(--accent);">progress_activity</span>
            <span id="consoleRunningText">${safeEscape(runningText)}</span>
        </span>`;
    } else {
        if (isRunning && (!statusData.total || statusData.total === 0)) {
            return;
        }
        const total = statusData.total || 0;
        if (total > 0) {
            const passed = statusData.passed || 0;
            const failed = statusData.failed || 0;
            const skipped = statusData.skipped || 0;
            const duration = statusData.formattedDuration || '';

            let html = '<span class="console-summary-label">Last Run:</span>';
            let hasItem = false;

            if (passed > 0) {
                html += ` <span class="summary-pass" style="color: var(--success); font-weight: 500;">
                    <span style="font-size: 8px; vertical-align: middle;">●</span> <span id="consolePassCount">${passed}</span> passed
                </span>`;
                hasItem = true;
            }
            if (failed > 0) {
                if (hasItem) html += '<span style="color: var(--text-muted); margin: 0 2px;">·</span>';
                html += ` <span class="summary-fail" style="color: var(--danger); font-weight: 500;">
                    <span style="font-size: 8px; vertical-align: middle;">●</span> <span id="consoleFailCount">${failed}</span> failed
                </span>`;
                hasItem = true;
            }
            if (skipped > 0) {
                if (hasItem) html += '<span style="color: var(--text-muted); margin: 0 2px;">·</span>';
                html += ` <span class="summary-skip" style="color: var(--warning, #ff9800); font-weight: 500;">
                    <span style="font-size: 8px; vertical-align: middle;">●</span> <span id="consoleSkipCount">${skipped}</span> skipped
                </span>`;
                hasItem = true;
            }
            if (!hasItem) {
                html += ` <span style="color: var(--text-muted);">${total} tests completed</span>`;
            }
            if (duration) {
                html += ` <span class="summary-duration" id="consoleDurationText" style="color: var(--text-muted); margin-left: 2px;">(${safeEscape(duration)})</span>`;
            }
            summaryEl.innerHTML = html;
        } else {
            summaryEl.innerHTML = '<span class="console-summary-idle" style="color: var(--text-muted);">Idle · Ready for execution</span>';
        }
    }
}
window.updateConsoleMinimizedSummary = updateConsoleMinimizedSummary;

function startPolling() {
    if (pollingIntervalId) {
        clearTimeout(pollingIntervalId);
    }
    pollStatus();
}
window.startPolling = startPolling;

async function pollStatus() {
    let thisSession = currentPollSession;
    try {
        const response = await fetch('/api/status?clientId=' + encodeURIComponent(clientId) + '&lastIndex=' + lastLogIndex + '&lastEventIndex=' + lastEventIndex);
        if (thisSession !== currentPollSession) return;

        if (response.ok) {
            const data = await response.json();

            if (data.logs && data.logs.length > 0) {
                appendLogsBatch(data.logs);
            }
            if (data.newIndex !== undefined) {
                lastLogIndex = data.newIndex;
            }

            if (data.events && data.events.length > 0) {
                data.events.forEach(event => {
                    if (event.type === 'reportReady') {
                        const reportUrl = `/run-report?runId=${encodeURIComponent(event.reportId)}`;
                        const handledRedirectId = localStorage.getItem('aura_last_redirected_run_id');
                        const wasActivelyRunning = lastKnownRunning || wasInLiveRunView || (activeRunStats && activeRunStats.running);
                        if (!userAborted && event.reportId && handledRedirectId !== String(event.reportId) && wasActivelyRunning) {
                            showRunFinishedPrompt(reportUrl, event.reportId);
                            return;
                        } else if (userAborted && typeof showToast === 'function') {
                            showToast(`Execution finished! <a href="${reportUrl}" style="color: var(--accent); text-decoration: underline; margin-left: 6px;">View Report</a>`, 'info');
                        }
                    }
                    if (event.type === 'interactiveConsoleReady') {
                        openInteractiveConsoleViewLive(event.url);
                    }
                });
            }
            if (data.newEventIndex !== undefined) {
                lastEventIndex = data.newEventIndex;
            }

            if (data.status) {
                const statusData = data.status;

                if (window._pendingRunStart) {
                    if (statusData.running) {
                        window._pendingRunStart = null;
                    } else if (Date.now() - window._pendingRunStart < 3000) {
                        // Execution was just initiated on client; POST /api/run may still be in transit.
                        // Skip this transient idle response and re-poll quickly.
                        return;
                    } else {
                        window._pendingRunStart = null;
                    }
                }

                if (statusData.tests) {
                    activeRunStats.tests = statusData.tests;
                }
                if (statusData.completedFiles) {
                    liveCompletedFiles = new Set(statusData.completedFiles);
                    window.liveCompletedFiles = liveCompletedFiles;
                }

                let prevStoredRunId = null;
                let prevStoredStatus = null;
                try {
                    prevStoredRunId = localStorage.getItem('aura_active_run_id');
                    prevStoredStatus = localStorage.getItem('aura_active_run_status');
                } catch (e) {
                    // ignore storage failure
                }

                const currentRunId = statusData.runId || activeRunStats.runId;
                if (currentRunId) {
                    activeRunStats.runId = currentRunId;
                    const reportUrl = `/run-report?runId=${encodeURIComponent(currentRunId)}`;
                    const runStatus = statusData.running ? 'running' : 'finished';

                    try {
                        localStorage.setItem('aura_active_run_id', currentRunId);
                        localStorage.setItem('aura_active_run_status', runStatus);
                        localStorage.setItem('aura_active_run_report_url', reportUrl);
                    } catch (e) {
                        // ignore storage failure
                    }

                    const sidebarCard = document.getElementById('sidebarContextCard');
                    if (sidebarCard) {
                        sidebarCard.setAttribute('href', reportUrl);
                        sidebarCard.style.display = 'flex';
                    }

                    const sidebarRunIdEl = document.getElementById('sidebarActiveRunId');
                    if (sidebarRunIdEl) {
                        sidebarRunIdEl.textContent = currentRunId.startsWith('#') ? currentRunId : `#${currentRunId}`;
                    }

                    const sidebarBatchNameEl = document.getElementById('sidebarActiveBatchName');
                    const isRealBatchName = statusData.batchName && !['default', 'unknown', 'queue', 'suite', 'all', 'n/a'].includes(statusData.batchName.toLowerCase().trim());
                    if (sidebarBatchNameEl) {
                        if (isRealBatchName) {
                            sidebarBatchNameEl.textContent = statusData.batchName.trim();
                            sidebarBatchNameEl.style.display = 'block';
                        } else {
                            sidebarBatchNameEl.textContent = '';
                            sidebarBatchNameEl.style.display = 'none';
                        }
                    }

                    if (isRealBatchName) {
                        try {
                            localStorage.setItem('aura_active_batch_name', statusData.batchName.trim());
                        } catch (e) {
                            // ignore storage failure
                        }
                    } else {
                        try {
                            localStorage.removeItem('aura_active_batch_name');
                        } catch (e) {
                            // ignore storage failure
                        }
                    }

                    const sidebarStatusEl = document.getElementById('sidebarActiveStatus') || document.getElementById('sidebarActiveEnv');
                    if (sidebarStatusEl) {
                        sidebarStatusEl.textContent = runStatus;
                    }

                    const pulseDot = document.getElementById('sidebarContextPulseDot');
                    if (pulseDot) {
                        pulseDot.style.display = statusData.running ? 'inline-block' : 'none';
                    }

                    if (typeof updateSidebarRunnerProgress === 'function') {
                        updateSidebarRunnerProgress(statusData);
                    } else {
                        const sidebarProgressEl = document.getElementById('sidebarActiveProgress');
                        const sidebarProgressContainer = document.getElementById('sidebarActiveProgressContainer');
                        if (sidebarProgressEl) {
                            if (statusData.progressText) {
                                sidebarProgressEl.textContent = statusData.progressText;
                                if (sidebarProgressContainer) {
                                    sidebarProgressContainer.style.display = 'flex';
                                }
                                try {
                                    localStorage.setItem('aura_active_run_progress', statusData.progressText);
                                } catch (e) {
                                    // ignore storage failure
                                }
                            } else {
                                if (sidebarProgressContainer) {
                                    sidebarProgressContainer.style.display = 'none';
                                }
                                try {
                                    localStorage.removeItem('aura_active_run_progress');
                                } catch (e) {
                                    // ignore storage failure
                                }
                            }
                        }
                    }
                }

                if (serverSessionId === null) {
                    serverSessionId = statusData.sessionId;
                } else if (serverSessionId !== statusData.sessionId) {
                    window.location.reload();
                    return;
                }

                const statsPanel = document.getElementById('statsPanel');
                if (statsPanel) {
                    statsPanel.style.display = (statusData.running || statusData.total > 0) ? 'block' : 'none';
                }

                const elTotal = document.getElementById('statsTotalExecution');
                const elPassed = document.getElementById('statsPassed');
                const elFailed = document.getElementById('statsFailed');
                const elSkipped = document.getElementById('statsSkipped');
                if (elTotal) elTotal.innerText = statusData.total;
                if (elPassed) elPassed.innerText = statusData.passed;
                if (elFailed) elFailed.innerText = statusData.failed;
                if (elSkipped) elSkipped.innerText = statusData.skipped || 0;

                activeRunStats.running = statusData.running;
                activeRunStats.total = statusData.total;
                activeRunStats.passed = statusData.passed;
                activeRunStats.failed = statusData.failed;
                activeRunStats.skipped = statusData.skipped || 0;
                if (statusData.running && !activeRunStats.startTime) {
                    activeRunStats.startTime = new Date();
                }
                const currentStatsStr = `${currentRunId || ''}:${activeRunStats.running}:${statusData.runningCount || 0}:${activeRunStats.total}:${activeRunStats.passed}:${activeRunStats.failed}:${activeRunStats.skipped}`;
                if (window._lastStatsStr !== currentStatsStr) {
                    const hadPrevStats = window._lastStatsStr !== undefined;
                    window._lastStatsStr = currentStatsStr;
                    const hasOpenContainerModal = typeof document.querySelectorAll === 'function'
                        && Array.from(document.querySelectorAll('#mainViewContainer .modal-overlay'))
                            .some(el => el && el.style && el.style.display === 'flex');
                    if (hadPrevStats && !hasOpenContainerModal && window.htmx && typeof window.htmx.ajax === 'function'
                            && document.getElementById('mainViewContainer')
                            && (document.getElementById('pageCustomDashboard') || document.getElementById('pageBatchHistoryOverview'))) {
                        const refreshUrl = (window.location && window.location.pathname ? window.location.pathname : '/')
                            + (window.location && window.location.search ? window.location.search : '');
                        window.htmx.ajax('GET', refreshUrl, {
                            target: '#mainViewContainer',
                            swap: 'innerHTML'
                        });
                    }
                }

                updateConsoleMinimizedSummary(statusData);

                try {
                    const wasRunning = lastKnownRunning || Boolean(prevStoredStatus === 'running' && prevStoredRunId && String(prevStoredRunId) === String(currentRunId));
                    isRunning = statusData.running;
                    window.isRunning = isRunning;
                    updateRunButtons();
                    const runSpinner = document.getElementById('runSpinner');
                    if (isRunning) {
                        const existingFinishedModal = document.getElementById('runFinishedModal');
                        if (existingFinishedModal && existingFinishedModal.style && existingFinishedModal.style.display === 'flex') {
                            existingFinishedModal.style.display = 'none';
                        }
                        if (!wasRunning && !window._runAlreadyAutoOpened) {
                            // Test execution newly detected or just started -> automatically open console once
                            window._runAlreadyAutoOpened = true;
                            consoleCollapsed = false;
                            window.consoleCollapsed = false;
                            if (typeof updateCenterLayout === 'function') updateCenterLayout();
                        }
                        lastKnownRunning = true;
                        window.lastKnownRunning = true;
                        if (activeRunStats.activeFile !== statusData.activeFile || activeRunStats.activeTestId !== statusData.activeTestId) {
                            if (activeRunStats.activeFile && activeRunStats.activeFile !== statusData.activeFile) {
                                liveCompletedFiles.add(activeRunStats.activeFile);
                            }
                            activeRunStats.activeFile = statusData.activeFile;
                            activeRunStats.activeTestId = statusData.activeTestId;
                        }

                        if (runSpinner) runSpinner.style.display = 'inline-block';
                        const sidebarBadge = document.getElementById('sidebarRunBadge');
                        if (sidebarBadge) {
                            const testsCount = statusData.tests ? statusData.tests.length : (statusData.scheduledCount || statusData.total || 0);
                            sidebarBadge.style.display = 'flex';
                            sidebarBadge.innerHTML = `<span class="material-symbols-outlined spinner">progress_activity</span> ${statusData.passed + statusData.failed + (statusData.skipped || 0) + 1}/${testsCount}`;
                        }
                    } else {
                        window._runAlreadyAutoOpened = false;
                        if (runSpinner) runSpinner.style.display = 'none';
                        const sidebarBadge = document.getElementById('sidebarRunBadge');
                        if (sidebarBadge) sidebarBadge.style.display = 'none';

                        activeRunStats.running = false;
                        activeRunStats.startTime = null;

                        const icView = document.getElementById('interactiveConsoleView');
                        const isIcVisible = icView && icView.style.display === 'flex';
                        if (wasInLiveRunView || isIcVisible) {
                            if (typeof closeInteractiveConsoleView === 'function') {
                                closeInteractiveConsoleView();
                            } else if (typeof showView === 'function') {
                                showView('dashboardView');
                            }
                            wasInLiveRunView = false;
                            window.wasInLiveRunView = false;
                        }

                        if (wasRunning) {
                            if (typeof updateCenterLayout === 'function') updateCenterLayout();
                            const runIdToRedirect = activeRunStats.runId || statusData.runId;
                            const handledRedirectId = localStorage.getItem('aura_last_redirected_run_id');
                            const activeUrlRunId = (typeof URLSearchParams !== 'undefined' && window.location && window.location.search)
                                ? new URLSearchParams(window.location.search).get('runId')
                                : null;
                            const pathname = (window.location && window.location.pathname) ? window.location.pathname : '';
                            const isAlreadyOnThisRunReport = pathname.includes('/run-report') && activeUrlRunId === String(runIdToRedirect);
                            if (!isAlreadyOnThisRunReport && runIdToRedirect && handledRedirectId !== String(runIdToRedirect)) {
                                const reportUrl = `/run-report?runId=${encodeURIComponent(runIdToRedirect)}`;
                                showRunFinishedPrompt(reportUrl, runIdToRedirect);
                            }
                        }
                    }
                    lastKnownRunning = statusData.running;
                    window.lastKnownRunning = lastKnownRunning;
                } catch (err) {
                    console.error('Error updating UI state from status:', err);
                }
            }
            if (serverFailureCount > 0 || isServerOffline) {
                serverFailureCount = 0;
                setServerOffline(false);
            }
        } else {
            console.error("Polling response error:", response.status);
            serverFailureCount++;
            if (serverFailureCount >= 2) {
                setServerOffline(true, "Neodymium AI Manager server returned HTTP " + response.status + ". Reconnecting...");
            }
        }
    } catch (err) {
        console.error("Polling fetch error:", err);
        serverFailureCount++;
        if (serverFailureCount >= 2) {
            setServerOffline(true, "Neodymium AI Manager server is offline or unreachable. Reconnecting...");
        }
    } finally {
        if (thisSession !== currentPollSession) return;
        if (!disconnected) {
            const nextDelay = (serverFailureCount > 0 || isServerOffline) ? 300 : (window._pendingRunStart ? 300 : 2000);
            pollingIntervalId = setTimeout(pollStatus, nextDelay);
        }
    }
}
window.pollStatus = pollStatus;

function sendDisconnect() {
    if (!disconnected) {
        disconnected = true;
        window.disconnected = true;
        navigator.sendBeacon('/api/disconnect?clientId=' + encodeURIComponent(clientId));
    }
}
window.sendDisconnect = sendDisconnect;

window.addEventListener('message', (event) => {
    if (event.data && event.data.action === 'stepSelected') {
        if (historyNavState === 3) {
            if (typeof applyHistoryState === 'function') applyHistoryState(4);
        }
    } else if (event.data && event.data.action === 'rerunTest') {
        if (event.data.testId) {
            const testFile = event.data.testId.split('.')[0] + '.yaml';
            if (typeof runTestByFile === 'function') runTestByFile(testFile);
            if (typeof showToast === 'function') showToast("Triggered rerun for " + testFile, "info");
        }
    }
});

window.addEventListener('pagehide', sendDisconnect);

// ============================================================================
// Per-Queue-Item Browser Selection Modal Handler
// ============================================================================

function updateItemBrowserCount() {
    const inheritSwitch = document.getElementById('itemBrowserInheritSwitch');
    const countText = document.getElementById('itemBrowserCountText');
    if (!countText) return;

    if (inheritSwitch && inheritSwitch.checked) {
        countText.textContent = "Inheriting global profiles";
        return;
    }
    const checked = document.querySelectorAll('#itemBrowserCustomList .item-profile-cb:checked');
    const cnt = checked.length;
    countText.textContent = cnt + (cnt === 1 ? ' profile selected' : ' profiles selected');
}

function openItemBrowserModal(event, index, file, id, customProfilesCsv) {
    if (event) {
        event.stopPropagation();
        event.preventDefault();
    }
    const modal = document.getElementById('itemBrowserModal');
    if (!modal) return;

    document.getElementById('itemBrowserTargetIndex').value = index;
    const headerTitle = document.getElementById('itemBrowserHeaderTitle');
    if (headerTitle) {
        headerTitle.textContent = 'Item #' + (parseInt(index, 10) + 1) + ' Profiles';
    }
    document.getElementById('itemBrowserTargetFile').textContent = file || '';
    document.getElementById('itemBrowserTargetId').textContent = id ? id : '';

    const inheritSwitch = document.getElementById('itemBrowserInheritSwitch');
    const customList = document.getElementById('itemBrowserCustomList');
    const inheritHint = document.getElementById('itemBrowserInheritHint');

    const customProfiles = (customProfilesCsv && customProfilesCsv.trim().length > 0) 
        ? customProfilesCsv.split(',').map(s => s.trim()) 
        : [];

    const isInherited = (customProfiles.length === 0);
    if (inheritSwitch) inheritSwitch.checked = isInherited;

    // Set checkboxes based on customProfiles
    const rows = document.querySelectorAll('.item-profile-row');
    rows.forEach(row => {
        const profId = row.getAttribute('data-profile-id');
        const cb = row.querySelector('.item-profile-cb');
        if (customProfiles.includes(profId)) {
            if (cb) cb.checked = true;
            row.classList.add('checked');
        } else {
            if (cb) cb.checked = false;
            row.classList.remove('checked');
        }
    });

    toggleItemBrowserInherit();
    updateItemBrowserCount();
    modal.style.display = 'flex';
}
window.openItemBrowserModal = openItemBrowserModal;

function closeItemBrowserModal() {
    const modal = document.getElementById('itemBrowserModal');
    if (modal) modal.style.display = 'none';
}
window.closeItemBrowserModal = closeItemBrowserModal;

function toggleItemBrowserInherit() {
    const inheritSwitch = document.getElementById('itemBrowserInheritSwitch');
    const customList = document.getElementById('itemBrowserCustomList');
    const inheritHint = document.getElementById('itemBrowserInheritHint');

    if (!inheritSwitch || !customList) return;

    if (inheritSwitch.checked) {
        customList.style.opacity = '0.35';
        customList.style.pointerEvents = 'none';
        if (inheritHint) inheritHint.textContent = "Inheriting browser selection from global Run Configuration.";
    } else {
        customList.style.opacity = '1';
        customList.style.pointerEvents = 'auto';
        if (inheritHint) inheritHint.textContent = "Custom profiles configured specifically for this test item.";
    }
    updateItemBrowserCount();
}
window.toggleItemBrowserInherit = toggleItemBrowserInherit;

function toggleItemProfileRow(row) {
    if (!row || row.classList.contains('disabled')) return;
    const inheritSwitch = document.getElementById('itemBrowserInheritSwitch');
    if (inheritSwitch && inheritSwitch.checked) return;

    const cb = row.querySelector('.item-profile-cb');
    if (cb && !cb.disabled) {
        cb.checked = !cb.checked;
        if (cb.checked) {
            row.classList.add('checked');
        } else {
            row.classList.remove('checked');
        }
        updateItemBrowserCount();
    }
}
window.toggleItemProfileRow = toggleItemProfileRow;

async function saveItemBrowserModal() {
    const index = document.getElementById('itemBrowserTargetIndex').value;
    const inheritSwitch = document.getElementById('itemBrowserInheritSwitch');
    const isInherit = inheritSwitch ? inheritSwitch.checked : true;

    let selectedProfiles = [];
    if (!isInherit) {
        const checkedCbs = document.querySelectorAll('#itemBrowserCustomList .item-profile-cb:checked');
        checkedCbs.forEach(cb => selectedProfiles.push(cb.value));
    }

    try {
        const resp = await fetch('/api/queue/item-browser', {
            method: 'POST',
            headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
            body: new URLSearchParams({
                index: index,
                inherit: isInherit,
                profiles: selectedProfiles.join(',')
            })
        });
        if (resp.ok) {
            const html = await resp.text();
            const queueContainer = document.getElementById('queueListContainer');
            if (queueContainer) {
                queueContainer.innerHTML = html;
                if (typeof htmx !== 'undefined') {
                    htmx.process(queueContainer);
                }
            }
        }
    } catch (err) {
        console.error("Error saving item browser profiles:", err);
    } finally {
        closeItemBrowserModal();
    }
}
window.saveItemBrowserModal = saveItemBrowserModal;

// ============================================================================
// Floating Aura AI Assistant Chat Bubble & Drawer Handlers
// ============================================================================

function toggleAuraChat() {
    const overlay = document.getElementById('auraChatOverlay');
    if (!overlay) return;
    if (overlay.style.display === 'none' || !overlay.style.display) {
        openAuraChat();
    } else {
        closeAuraChat();
    }
}
window.toggleAuraChat = toggleAuraChat;

function openAuraChat() {
    if (typeof window.syncHiddenActiveFile === 'function') {
        window.syncHiddenActiveFile();
    }
    const overlay = document.getElementById('auraChatOverlay');
    if (overlay) {
        overlay.style.display = 'block';
        const input = document.getElementById('chatInput');
        if (input) setTimeout(() => input.focus(), 150);
    }
    if (typeof document !== 'undefined' && typeof document.querySelectorAll === 'function') {
        document.querySelectorAll('.aura-chat-launcher').forEach((btn) => btn.classList.add('active'));
    }
}
window.openAuraChat = openAuraChat;

function closeAuraChat() {
    const overlay = document.getElementById('auraChatOverlay');
    if (overlay) overlay.style.display = 'none';
    if (typeof document !== 'undefined' && typeof document.querySelectorAll === 'function') {
        document.querySelectorAll('.aura-chat-launcher').forEach((btn) => btn.classList.remove('active'));
    }
}
window.closeAuraChat = closeAuraChat;

function showRunFinishedPrompt(reportUrl, reportId) {
    if (!reportUrl || !reportId) return;
    const handledRedirectId = localStorage.getItem('aura_last_redirected_run_id');
    if (handledRedirectId === String(reportId)) return;

    let modal = document.getElementById('runFinishedModal');
    if (!modal) {
        modal = document.createElement('div');
        modal.className = 'modal-overlay';
        modal.id = 'runFinishedModal';
        modal.style.display = 'none';
        modal.innerHTML = `
            <div class="modal-card">
                <div class="modal-header">Run Finished</div>
                <div class="modal-body">
                    <p style="margin: 0; font-size: 0.95rem; color: var(--text-color, inherit);">Run is finished. Would you like to open the report?</p>
                </div>
                <div class="modal-footer" style="margin-top: 1rem; display: flex; gap: 0.5rem; justify-content: flex-end;">
                    <button type="button" class="btn-editor" id="runFinishedStayBtn">No, stay on the page</button>
                    <button type="button" class="btn-primary" id="runFinishedOpenBtn">Open the report</button>
                </div>
            </div>
        `;
        document.body.appendChild(modal);
    }

    const stayBtn = modal.querySelector('#runFinishedStayBtn');
    const openBtn = modal.querySelector('#runFinishedOpenBtn');

    if (stayBtn) {
        stayBtn.onclick = function() {
            try {
                localStorage.setItem('aura_last_redirected_run_id', String(reportId));
            } catch (e) {}
            modal.style.display = 'none';
        };
    }

    if (openBtn) {
        openBtn.onclick = function() {
            try {
                localStorage.setItem('aura_last_redirected_run_id', String(reportId));
            } catch (e) {}
            modal.style.display = 'none';
            isRunning = false;
            window.isRunning = false;
            window.location.href = reportUrl;
        };
    }

    modal.style.display = 'flex';
}
window.showRunFinishedPrompt = showRunFinishedPrompt;

// Playbook Inspector Side Drawer Engine
function openPlaybookInspector(file, datasetId) {
    if (!file) return;
    const url = `/api/playbook/view?file=${encodeURIComponent(file)}&id=${encodeURIComponent(datasetId || '')}`;
    
    const existing = document.getElementById('playbookInspectorContainer') || document.getElementById('playbookSidePagePanel');
    if (existing) {
        existing.remove();
    }
    
    fetch(url, { headers: { 'HX-Request': 'true' } })
        .then(res => {
            if (!res.ok) throw new Error('Failed to load playbook inspector');
            return res.text();
        })
        .then(html => {
            const container = document.createElement('div');
            container.id = 'playbookInspectorContainer';
            container.innerHTML = html;
            document.body.appendChild(container);
            if (window.htmx) htmx.process(container);
        })
        .catch(err => {
            console.error('Error loading playbook inspector:', err);
        });
}

function closePlaybookInspector() {
    const el = document.getElementById('playbookInspectorContainer') || document.getElementById('playbookSidePagePanel');
    if (el) {
        el.remove();
    }
}

function acceptPlaybookHealing(btnOrFile, datasetId, stepIndex, actionIndex) {
    let file = btnOrFile;
    let dsId = datasetId;
    let sIdx = stepIndex;
    let aIdx = actionIndex;
    if (typeof btnOrFile === 'object' && btnOrFile !== null) {
        file = btnOrFile.getAttribute('data-file');
        dsId = btnOrFile.getAttribute('data-id') || '';
        sIdx = btnOrFile.getAttribute('data-step-index');
        aIdx = btnOrFile.getAttribute('data-action-index');
    }
    let url = `/api/playbook/accept-healing?file=${encodeURIComponent(file || '')}&id=${encodeURIComponent(dsId || '')}`;
    if (sIdx !== null && sIdx !== undefined && sIdx !== '') {
        url += `&stepIndex=${encodeURIComponent(sIdx)}`;
    }
    if (aIdx !== null && aIdx !== undefined && aIdx !== '') {
        url += `&actionIndex=${encodeURIComponent(aIdx)}`;
    }
    fetch(url, { method: 'POST', headers: { 'HX-Request': 'true' } })
        .then(res => {
            if (!res.ok) throw new Error('Failed to accept playbook healing');
            return res.text();
        })
        .then(html => {
            const currentPanel = document.getElementById('playbookSidePagePanel');
            if (currentPanel) {
                const temp = document.createElement('div');
                temp.innerHTML = html;
                const newPanel = temp.querySelector('#playbookSidePagePanel') || temp.firstElementChild;
                if (newPanel) {
                    currentPanel.replaceWith(newPanel);
                    if (window.htmx) htmx.process(newPanel);
                }
            }
        })
        .catch(err => {
            console.error('Error accepting playbook healing:', err);
        });
}

window.openPlaybookInspector = openPlaybookInspector;
window.closePlaybookInspector = closePlaybookInspector;
window.acceptPlaybookHealing = acceptPlaybookHealing;

// ============================================================================
// Queue Run Tags: Add, Remove, Modal
// ============================================================================

function openRunTagModal() {
    const modal = document.getElementById('tagModal');
    if (!modal) return;
    const title = document.getElementById('tagModalTitle');
    const typeInput = document.getElementById('tagModalTargetType');
    const colInput = document.getElementById('tagModalTargetCol');
    const keyInput = document.getElementById('tagModalKeyInput');
    const valInput = document.getElementById('tagModalValueInput');
    const errBox = document.getElementById('tagModalError');

    if (title) title.textContent = 'Add Tag to Queue Run';
    if (typeInput) typeInput.value = 'queue';
    if (colInput) colInput.value = '-1';
    if (keyInput) keyInput.value = '';
    if (valInput) valInput.value = '';
    if (errBox) {
        errBox.style.display = 'none';
        errBox.textContent = '';
    }
    modal.style.display = 'flex';
    if (keyInput) setTimeout(() => keyInput.focus(), 50);
}
window.openRunTagModal = openRunTagModal;

async function submitQueueRunTag(key, values) {
    if (!key || !values || values.length === 0) return;
    try {
        if (window.htmx && typeof window.htmx.ajax === 'function') {
            await window.htmx.ajax('POST', '/api/queue/tags/add', {
                target: '#queueListContainer',
                swap: 'innerHTML',
                values: { key: key, value: values.join(',') }
            });
            await window.htmx.ajax('GET', '/api/config/panel', {
                target: '#configPanel',
                swap: 'outerHTML'
            });
            return;
        }
        const params = new URLSearchParams();
        params.append('key', key);
        params.append('value', values.join(','));
        const response = await fetch('/api/queue/tags/add', {
            method: 'POST',
            headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
            body: params.toString()
        });
        if (response.ok) {
            const html = await response.text();
            const target = document.getElementById('queueListContainer');
            if (target && window.htmx) {
                window.htmx.swap(target, html, { swapStyle: 'innerHTML' });
            }
        }
        const cfgResp = await fetch('/api/config/panel');
        if (cfgResp.ok) {
            const cfgHtml = await cfgResp.text();
            const cfgTarget = document.getElementById('configPanel');
            if (cfgTarget && window.htmx) {
                window.htmx.swap(cfgTarget, cfgHtml, { swapStyle: 'outerHTML' });
            }
        }
    } catch (e) {
        console.error('Failed to add tag to queue run:', e);
    }
}
window.submitQueueRunTag = submitQueueRunTag;

async function removeQueueRunTag(key, value) {
    if (!key) return;
    try {
        if (window.htmx && typeof window.htmx.ajax === 'function') {
            const vals = { key: key };
            if (value) vals.value = value;
            await window.htmx.ajax('POST', '/api/queue/tags/remove', {
                target: '#queueListContainer',
                swap: 'innerHTML',
                values: vals
            });
            await window.htmx.ajax('GET', '/api/config/panel', {
                target: '#configPanel',
                swap: 'outerHTML'
            });
            return;
        }
        const params = new URLSearchParams();
        params.append('key', key);
        if (value) params.append('value', value);
        const response = await fetch('/api/queue/tags/remove', {
            method: 'POST',
            headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
            body: params.toString()
        });
        if (response.ok) {
            const html = await response.text();
            const target = document.getElementById('queueListContainer');
            if (target && window.htmx) {
                window.htmx.swap(target, html, { swapStyle: 'innerHTML' });
            }
        }
        const cfgResp = await fetch('/api/config/panel');
        if (cfgResp.ok) {
            const cfgHtml = await cfgResp.text();
            const cfgTarget = document.getElementById('configPanel');
            if (cfgTarget && window.htmx) {
                window.htmx.swap(cfgTarget, cfgHtml, { swapStyle: 'outerHTML' });
            }
        }
    } catch (e) {
        console.error('Failed to remove tag from queue run:', e);
    }
}
window.removeQueueRunTag = removeQueueRunTag;

// ============================================================================
// Batch Operations: Save Queue as Batch & Run Batch
// ============================================================================

function openSaveBatchModal() {
    const queueItems = document.querySelectorAll('#queueListContainer .queue-item');
    if (!queueItems || queueItems.length === 0) {
        if (typeof showToast === 'function') {
            showToast('Cannot save batch: The run queue is currently empty.', 'warning');
        } else {
            alert('Cannot save batch: The run queue is currently empty.');
        }
        return;
    }

    const modal = document.getElementById('saveBatchModal');
    if (modal) {
        modal.style.display = 'flex';
        const err = document.getElementById('saveBatchError');
        if (err) {
            err.style.display = 'none';
            err.textContent = '';
        }
        const input = document.getElementById('saveBatchNameInput');
        if (input) {
            input.value = '';
            input.focus();
        }
    }
}

function closeSaveBatchModal() {
    const modal = document.getElementById('saveBatchModal');
    if (modal) {
        modal.style.display = 'none';
    }
}

async function submitSaveBatch() {
    const nameInput = document.getElementById('saveBatchNameInput');
    const envInput = document.getElementById('saveBatchEnvInput');
    const descInput = document.getElementById('saveBatchDescInput');
    const errBox = document.getElementById('saveBatchError');
    const submitBtn = document.getElementById('submitSaveBatchBtn');

    const batchName = nameInput ? nameInput.value.trim() : '';
    const environment = envInput ? envInput.value.trim() : 'Staging';
    const description = descInput ? descInput.value.trim() : '';

    if (!batchName) {
        if (errBox) {
            errBox.textContent = 'Please enter a batch name.';
            errBox.style.display = 'block';
        }
        return;
    }

    if (submitBtn) {
        submitBtn.disabled = true;
        submitBtn.textContent = 'Saving...';
    }

    try {
        const response = await fetch('/api/batch/save', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ batchName, environment, description })
        });
        const data = await response.json();

        if (!response.ok || data.status === 'error') {
            if (errBox) {
                errBox.textContent = data.message || 'Failed to save batch.';
                errBox.style.display = 'block';
            }
        } else {
            closeSaveBatchModal();
            if (typeof showToast === 'function') {
                showToast(`Batch "${batchName}" saved successfully!`, 'success');
            }
        }
    } catch (e) {
        if (errBox) {
            errBox.textContent = 'Network or server error: ' + e.message;
            errBox.style.display = 'block';
        }
    } finally {
        if (submitBtn) {
            submitBtn.disabled = false;
            submitBtn.textContent = 'Save Batch';
        }
    }
}

async function runBatch(batchName) {
    if (!batchName) return;

    if (window.isRunning) {
        if (typeof showToast === 'function') {
            showToast('Another test execution is currently running.', 'warning');
        } else {
            alert('Another test execution is currently running.');
        }
        return;
    }

    const btns = document.querySelectorAll(`[data-batch-name="${batchName}"]`);
    btns.forEach(b => {
        b.disabled = true;
        b.style.opacity = '0.7';
    });

    if (typeof showToast === 'function') {
        showToast(`Starting batch "${batchName}"...`, 'info');
    }

    try {
        if (typeof prepareClientForExecution === 'function') {
            prepareClientForExecution();
        }

        const response = await fetch(`/api/batch/run?batchName=${encodeURIComponent(batchName)}`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' }
        });

        const data = await response.json();
        if (!response.ok || data.status === 'error' || data.error) {
            const msg = data.error || data.message || 'Failed to start batch execution.';
            if (typeof showToast === 'function') {
                showToast(msg, 'error');
            } else {
                alert(msg);
            }
            window.isRunning = false;
            if (window.activeRunStats) window.activeRunStats.running = false;
            window.consoleOpened = false;
            if (typeof updateCenterLayout === 'function') updateCenterLayout();
        } else {
            if (typeof showToast === 'function') {
                showToast(`Batch "${batchName}" execution started!`, 'success');
            }
            const pulse = document.getElementById('sidebarContextPulseDot');
            if (pulse) pulse.style.display = 'inline-block';
            const card = document.getElementById('sidebarContextCard');
            if (card) card.style.display = 'flex';
        }
    } catch (e) {
        if (typeof showToast === 'function') {
            showToast('Failed to trigger batch run: ' + e.message, 'error');
        } else {
            alert('Failed to trigger batch run: ' + e.message);
        }
        window.isRunning = false;
        if (window.activeRunStats) window.activeRunStats.running = false;
        window.consoleOpened = false;
        if (typeof updateCenterLayout === 'function') updateCenterLayout();
    } finally {
        btns.forEach(b => {
            b.disabled = false;
            b.style.opacity = '1';
        });
    }
}

window.openSaveBatchModal = openSaveBatchModal;
window.closeSaveBatchModal = closeSaveBatchModal;
window.submitSaveBatch = submitSaveBatch;
window.runBatch = runBatch;





