// ============================================================================
// Neodymium Aura Dashboard - Settings Modal & Property Management
// ============================================================================

function openSettingsModal() {
    const modal = document.getElementById('settingsModal');
    if (!modal) {
        return Promise.resolve(null);
    }
    modal.style.display = 'flex';
    if (typeof htmx !== 'undefined' && typeof htmx.ajax === 'function') {
        return htmx.ajax('GET', '/api/settings', { target: '#settingsModal', swap: 'outerHTML settle:0ms' })
            .then(() => {
                const reloadedModal = document.getElementById('settingsModal');
                if (!reloadedModal || reloadedModal === modal) {
                    return null;
                }
                if (modal.style.display === 'none') {
                    reloadedModal.style.display = 'none';
                    return null;
                }
                reloadedModal.style.display = 'flex';
                return reloadedModal;
            })
            .catch(() => null);
    }
    return Promise.resolve(modal);
}
window.openSettingsModal = openSettingsModal;

function closeSettingsModal() {
    const modal = document.getElementById('settingsModal');
    if (modal) modal.style.display = 'none';
}
window.closeSettingsModal = closeSettingsModal;

function toggleSettingsGroup(headerElem) {
    const card = headerElem.closest('.settings-group-card');
    if (!card) return;
    const content = card.querySelector('.settings-group-content');
    const arrow = card.querySelector('.accordion-arrow');
    if (!content) return;

    if (content.style.display === 'none' || content.style.display === '') {
        content.style.display = 'block';
        if (arrow) arrow.classList.add('open');
    } else {
        content.style.display = 'none';
        if (arrow) arrow.classList.remove('open');
    }
}
window.toggleSettingsGroup = toggleSettingsGroup;

function expandAllSettingsGroups() {
    document.querySelectorAll('.settings-group-content').forEach(el => el.style.display = 'block');
    document.querySelectorAll('.accordion-arrow').forEach(el => el.classList.add('open'));
}
window.expandAllSettingsGroups = expandAllSettingsGroups;

function collapseAllSettingsGroups() {
    document.querySelectorAll('.settings-group-content').forEach(el => el.style.display = 'none');
    document.querySelectorAll('.accordion-arrow').forEach(el => el.classList.remove('open'));
}
window.collapseAllSettingsGroups = collapseAllSettingsGroups;

function filterSettingsProperties(query) {
    const q = (query || '').toLowerCase().trim();

    document.querySelectorAll('.settings-entry-row').forEach(row => {
        const key = (row.getAttribute('data-key') || '').toLowerCase();
        const desc = (row.getAttribute('data-desc') || '').toLowerCase();
        if (q === '' || key.includes(q) || desc.includes(q)) {
            row.style.display = 'flex';
        } else {
            row.style.display = 'none';
        }
    });

    document.querySelectorAll('.settings-section').forEach(section => {
        const rows = section.querySelectorAll('.settings-entry-row');
        if (rows.length === 0) {
            section.style.display = (q === '') ? 'block' : 'none';
            return;
        }
        const visibleRows = Array.from(rows).filter(r => r.style.display !== 'none');
        if (q === '' || visibleRows.length > 0) {
            section.style.display = 'block';
        } else {
            section.style.display = 'none';
        }
    });

    document.querySelectorAll('.settings-group-card').forEach(card => {
        if (card.id === 'addBrowserProfileFormCard') return;

        const sections = card.querySelectorAll('.settings-section');
        const devNeoRows = card.querySelectorAll('.dev-neo-row');

        if (q === '') {
            card.style.display = 'block';
            return;
        }

        const visibleSections = Array.from(sections).filter(s => s.style.display !== 'none');
        const visibleDevNeo = Array.from(devNeoRows).filter(r => {
            const key = (r.querySelector('.dev-neo-key-input')?.value || '').toLowerCase();
            const val = (r.querySelector('.dev-neo-val-input')?.value || '').toLowerCase();
            return key.includes(q) || val.includes(q);
        });

        if (visibleSections.length > 0 || visibleDevNeo.length > 0) {
            card.style.display = 'block';
            const content = card.querySelector('.settings-group-content');
            if (content) content.style.display = 'block';
            const arrow = card.querySelector('.accordion-arrow');
            if (arrow) arrow.classList.add('open');
        } else {
            card.style.display = 'none';
        }
    });

    updateSettingsEmptyState(q);
}
window.filterSettingsProperties = filterSettingsProperties;

function updateSettingsEmptyState(queryOverride) {
    const emptyState = document.getElementById('settingsSearchEmptyState');
    if (!emptyState) return;
    const searchInput = document.getElementById('settingsSearchInput');
    const q = (typeof queryOverride === 'string' ? queryOverride : (searchInput ? searchInput.value : '')).trim();
    if (q === '') {
        emptyState.style.display = 'none';
        return;
    }
    const activeTabVal = (document.getElementById('activeTabInput')?.value || '').trim();
    const paneByTab = activeTabVal === 'browser'
        ? document.getElementById('tabContentBrowser')
        : (activeTabVal === 'mcp'
            ? document.getElementById('tabContentMcp')
            : (activeTabVal === 'general' ? document.getElementById('tabContentGeneral') : null));
    const activePane = paneByTab
        || Array.from(document.querySelectorAll('.settings-tab-pane'))
            .find(pane => pane.classList.contains('active') || pane.style.display !== 'none');
    if (!activePane) {
        emptyState.style.display = 'none';
        return;
    }
    const visibleCards = Array.from(activePane.querySelectorAll('.settings-group-card'))
        .filter(card => card.id !== 'addBrowserProfileFormCard' && card.style.display !== 'none');
    emptyState.style.display = visibleCards.length === 0 ? 'flex' : 'none';
}
window.updateSettingsEmptyState = updateSettingsEmptyState;

function isSensitiveDevNeoKey(key) {
    const lower = (key || '').toLowerCase();
    return lower.includes('apikey') || lower.includes('password') || lower.includes('secret');
}

function syncDevNeoRowInputType(row) {
    if (!row) return;
    const keyInput = row.querySelector('.dev-neo-key-input');
    const valInput = row.querySelector('.dev-neo-val-input');
    const wrapper = row.querySelector('.dev-neo-val-wrapper');
    const toggleBtn = row.querySelector('.dev-neo-toggle-password');
    if (!keyInput || !valInput) return;

    if (isSensitiveDevNeoKey(keyInput.value)) {
        const revealed = wrapper && wrapper.dataset.userRevealed === 'true';
        const targetType = revealed ? 'text' : 'password';
        if (valInput.type !== targetType) valInput.type = targetType;
        valInput.autocomplete = 'new-password';
        if (wrapper) wrapper.classList.add('has-toggle');
        if (toggleBtn) toggleBtn.style.display = 'flex';
    } else {
        if (valInput.type !== 'text') valInput.type = 'text';
        valInput.autocomplete = 'off';
        if (wrapper) {
            wrapper.classList.remove('has-toggle');
            delete wrapper.dataset.userRevealed;
        }
        if (toggleBtn) {
            toggleBtn.style.display = 'none';
            const icon = toggleBtn.querySelector('.material-symbols-outlined');
            if (icon) icon.textContent = 'visibility';
            toggleBtn.title = 'Toggle password visibility';
        }
    }
}
window.syncDevNeoRowInputType = syncDevNeoRowInputType;

function handleDevNeoRowInput(inputElem) {
    const row = inputElem.closest('.dev-neo-row');
    if (row) {
        syncDevNeoRowInputType(row);
        if (row.dataset.prefilledDraft === 'true') {
            const keyInput = row.querySelector('.dev-neo-key-input');
            const prefilledKey = row.dataset.prefilledKey || '';
            if (keyInput && keyInput.value.trim() !== prefilledKey) {
                delete row.dataset.prefilledDraft;
                delete row.dataset.prefilledKey;
            }
        }
    }

    const container = document.getElementById('devNeoRowsContainer');
    if (!container) return;
    const rows = container.querySelectorAll('.dev-neo-row');
    const lastRow = rows[rows.length - 1];

    if (row === lastRow) {
        const keyVal = lastRow.querySelector('.dev-neo-key-input').value.trim();
        const valVal = lastRow.querySelector('.dev-neo-val-input').value.trim();
        if (keyVal !== '' || valVal !== '') {
            const newRow = document.createElement('div');
            newRow.className = 'dev-neo-row';
            newRow.innerHTML = `
                <input type="text" name="devNeoKey" class="modal-input dev-neo-key-input" list="autocompleteKeysList" value="" placeholder="Add new property key..." autocomplete="off" oninput="handleDevNeoRowInput(this)"/>
                <div class="dev-neo-val-wrapper">
                    <input type="text" name="devNeoValue" class="modal-input dev-neo-val-input" value="" placeholder="Value..." autocomplete="off" oninput="handleDevNeoRowInput(this)"/>
                    <button type="button" class="btn-toggle-password dev-neo-toggle-password" onclick="togglePasswordVisibility(this)" title="Toggle password visibility" style="display: none;">
                        <span class="material-symbols-outlined" style="font-size: 18px;">visibility</span>
                    </button>
                </div>
                <button type="button" class="btn-icon-danger" onclick="removeDevNeoRow(this)" title="Delete property override"><span class="material-symbols-outlined">delete</span></button>
            `;
            container.appendChild(newRow);
        }
    }
}
window.handleDevNeoRowInput = handleDevNeoRowInput;

function removeDevNeoRow(btnElem) {
    const row = btnElem.closest('.dev-neo-row');
    if (!row) return;
    const container = document.getElementById('devNeoRowsContainer');
    if (!container) return;

    if (container.querySelectorAll('.dev-neo-row').length > 1) {
        row.remove();
    } else {
        const keyInput = row.querySelector('.dev-neo-key-input');
        const valInput = row.querySelector('.dev-neo-val-input');
        if (keyInput) keyInput.value = '';
        if (valInput) valInput.value = '';
        delete row.dataset.prefilledDraft;
        delete row.dataset.prefilledKey;
        syncDevNeoRowInputType(row);
    }
}
window.removeDevNeoRow = removeDevNeoRow;

function switchSettingsTab(tabName) {
    const btnGeneral = document.getElementById('tabBtnGeneral');
    const btnBrowser = document.getElementById('tabBtnBrowser');
    const btnMcp = document.getElementById('tabBtnMcp');
    const contentGeneral = document.getElementById('tabContentGeneral');
    const contentBrowser = document.getElementById('tabContentBrowser');
    const contentMcp = document.getElementById('tabContentMcp');
    const activeTabInput = document.getElementById('activeTabInput');

    if (activeTabInput) activeTabInput.value = tabName;

    [btnGeneral, btnBrowser, btnMcp].forEach(btn => {
        if (btn) btn.classList.remove('active');
    });
    [contentGeneral, contentBrowser, contentMcp].forEach(pane => {
        if (pane) {
            pane.classList.remove('active');
            pane.style.display = 'none';
        }
    });

    if (tabName === 'browser') {
        if (btnBrowser) btnBrowser.classList.add('active');
        if (contentBrowser) {
            contentBrowser.classList.add('active');
            contentBrowser.style.display = 'block';
        }
    } else if (tabName === 'mcp') {
        if (btnMcp) btnMcp.classList.add('active');
        if (contentMcp) {
            contentMcp.classList.add('active');
            contentMcp.style.display = 'block';
        }
    } else {
        if (btnGeneral) btnGeneral.classList.add('active');
        if (contentGeneral) {
            contentGeneral.classList.add('active');
            contentGeneral.style.display = 'block';
        }
    }

    updateSettingsEmptyState();
}
window.switchSettingsTab = switchSettingsTab;

function toggleAddBrowserProfileForm() {
    const card = document.getElementById('addBrowserProfileFormCard');
    if (!card) return;
    if (card.style.display === 'none' || !card.style.display) {
        card.style.display = 'block';
    } else {
        card.style.display = 'none';
    }
}
window.toggleAddBrowserProfileForm = toggleAddBrowserProfileForm;

function toggleBrowserHelpGuide(headerElem) {
    const card = headerElem.closest('.browser-help-card');
    if (!card) return;
    const content = card.querySelector('.browser-help-content');
    const arrow = card.querySelector('.help-guide-arrow');
    if (!content) return;

    if (content.style.display === 'none' || !content.style.display) {
        content.style.display = 'block';
        if (arrow) arrow.style.transform = 'rotate(180deg)';
    } else {
        content.style.display = 'none';
        if (arrow) arrow.style.transform = 'rotate(0deg)';
    }
}
window.toggleBrowserHelpGuide = toggleBrowserHelpGuide;

function togglePasswordVisibility(button) {
    const wrapper = button.closest('.password-input-wrapper, .dev-neo-val-wrapper');
    if (!wrapper) return;
    const input = wrapper.querySelector('input');
    const icon = button.querySelector('.material-symbols-outlined');
    if (!input || !icon) return;

    if (input.type === 'password') {
        input.type = 'text';
        icon.textContent = 'visibility_off';
        button.title = 'Hide password';
        if (wrapper.classList.contains('dev-neo-val-wrapper')) {
            wrapper.dataset.userRevealed = 'true';
        }
    } else {
        input.type = 'password';
        icon.textContent = 'visibility';
        button.title = 'Show password';
        if (wrapper.classList.contains('dev-neo-val-wrapper')) {
            delete wrapper.dataset.userRevealed;
        }
    }
}
window.togglePasswordVisibility = togglePasswordVisibility;

// Capture-phase guard clears untouched prefilled draft keys before HTMX serializes #settingsForm
document.addEventListener('submit', function(evt) {
    if (evt.target && evt.target.id === 'settingsForm') {
        evt.target.querySelectorAll('.dev-neo-row[data-prefilled-draft="true"]').forEach(row => {
            const keyInput = row.querySelector('.dev-neo-key-input');
            const valInput = row.querySelector('.dev-neo-val-input');
            if (valInput && valInput.value.trim() === '') {
                if (keyInput) keyInput.value = '';
                delete row.dataset.prefilledDraft;
                delete row.dataset.prefilledKey;
                syncDevNeoRowInputType(row);
            }
        });
    }
}, true);

document.body.addEventListener('htmx:afterSwap', function(evt) {
    if (evt.detail && evt.detail.target && evt.detail.target.id === 'settingsModal') {
        fetch('/api/settings/api-key-status')
            .then(res => (res.ok ? res.json() : null))
            .then(data => {
                if (data && typeof data.hasApiKey === 'boolean') {
                    window.AURA_HAS_API_KEY = data.hasApiKey;
                    const configEl = document.getElementById('auraAppConfig');
                    if (configEl) configEl.setAttribute('data-has-api-key', data.hasApiKey ? 'true' : 'false');
                }
            })
            .catch(() => {});
    }
});
