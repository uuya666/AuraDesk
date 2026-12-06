/**
 * 设置：AI 模型配置（OpenAI 兼容协议）
 * 列表 +「添加/编辑模型」弹窗：供应商 / API Key / 测试连接 / 模型名 / 保存
 */
(function () {
    let providers = [];
    let profiles = [];
    let runtimeModel = '—';

    function providerOf(id) {
        return providers.find((p) => p.id === id) || null;
    }

    /** 弹窗内「模型名称」可搜索下拉：选项列表 + 当前值 */
    let modelComboOptions = ['Auto'];
    let modelComboBound = false;

    function modelNamesForProvider(providerId, selected) {
        const provider = providerOf(providerId);
        const names = new Set(['Auto']);
        (provider && provider.suggestedModels || []).forEach((m) => names.add(m));
        if (selected && selected !== 'Auto') names.add(selected);
        return Array.from(names);
    }

    function fillModelOptions(providerId, selected) {
        modelComboOptions = modelNamesForProvider(providerId, selected);
        setModelComboValue(selected || 'Auto');
        renderModelComboList();
    }

    function mergeModelOptions(extra) {
        const cur = getModelComboValue();
        const names = new Set(modelComboOptions);
        (extra || []).forEach((m) => { if (m) names.add(m); });
        modelComboOptions = Array.from(names);
        if (cur && !names.has(cur)) modelComboOptions.push(cur);
        setModelComboValue(cur || 'Auto');
        renderModelComboList();
    }

    function getModelComboValue() {
        const hidden = document.getElementById('mfModel');
        return hidden ? (hidden.value || 'Auto') : 'Auto';
    }

    function setModelComboValue(value) {
        const v = value || 'Auto';
        const hidden = document.getElementById('mfModel');
        const label = document.getElementById('mfModelLabel');
        if (hidden) hidden.value = v;
        if (label) label.textContent = v;
    }

    function renderModelComboList(filter) {
        const list = document.getElementById('mfModelList');
        if (!list) return;
        const q = (filter == null ? '' : String(filter)).trim().toLowerCase();
        const cur = getModelComboValue();
        let items = modelComboOptions.slice();
        if (q) {
            items = items.filter((m) => m.toLowerCase().indexOf(q) > -1);
            // 搜不到时保留「用输入值」入口
            if (!items.some((m) => m.toLowerCase() === q) && q !== 'auto') {
                items = [filter.trim()].concat(items);
            }
        }
        if (!items.length) {
            list.innerHTML = '<div class="model-combo-empty">无匹配模型，回车可使用输入值</div>';
            return;
        }
        list.innerHTML = items.map((m) =>
            '<button type="button" class="model-combo-option'
            + (m === cur ? ' is-active' : '') + '" data-model="'
            + UI.escapeHtml(m) + '" role="option">'
            + UI.escapeHtml(m) + '</button>'
        ).join('');
    }

    function closeModelCombo() {
        const combo = document.getElementById('mfModelCombo');
        if (!combo) return;
        combo.classList.remove('open');
        const panel = document.getElementById('mfModelPanel');
        if (panel) panel.hidden = true;
        const trigger = document.getElementById('mfModelTrigger');
        if (trigger) trigger.setAttribute('aria-expanded', 'false');
    }

    function openModelCombo() {
        const combo = document.getElementById('mfModelCombo');
        if (!combo) return;
        combo.classList.add('open');
        const panel = document.getElementById('mfModelPanel');
        if (panel) panel.hidden = false;
        const trigger = document.getElementById('mfModelTrigger');
        if (trigger) trigger.setAttribute('aria-expanded', 'true');
        const search = document.getElementById('mfModelSearch');
        renderModelComboList(search ? search.value : '');
        if (search) {
            search.focus();
            search.select();
        }
    }

    function bindModelCombo() {
        if (modelComboBound) return;
        const combo = document.getElementById('mfModelCombo');
        if (!combo) return;
        modelComboBound = true;

        const trigger = document.getElementById('mfModelTrigger');
        const search = document.getElementById('mfModelSearch');
        const list = document.getElementById('mfModelList');

        trigger.addEventListener('click', (e) => {
            e.stopPropagation();
            if (combo.classList.contains('open')) closeModelCombo();
            else openModelCombo();
        });

        search.addEventListener('input', () => renderModelComboList(search.value));
        search.addEventListener('keydown', (e) => {
            if (e.key === 'Enter') {
                e.preventDefault();
                const v = search.value.trim() || 'Auto';
                if (!modelComboOptions.includes(v)) modelComboOptions.unshift(v);
                setModelComboValue(v);
                closeModelCombo();
            } else if (e.key === 'Escape') {
                closeModelCombo();
            }
        });

        list.addEventListener('click', (e) => {
            const opt = e.target.closest('.model-combo-option[data-model]');
            if (!opt) return;
            const v = opt.dataset.model;
            if (!modelComboOptions.includes(v)) modelComboOptions.unshift(v);
            setModelComboValue(v);
            search.value = '';
            closeModelCombo();
        });

        document.addEventListener('click', (e) => {
            if (!e.target.closest('#mfModelCombo')) closeModelCombo();
        });
    }

    function readForm(editing) {
        const providerId = document.getElementById('mfProvider').value;
        const apiKey = document.getElementById('mfApiKey').value.trim();
        const modelName = getModelComboValue() || 'Auto';
        const baseUrlEl = document.getElementById('mfBaseUrl');
        const nameEl = document.getElementById('mfName');
        return {
            name: nameEl ? nameEl.value.trim() : '',
            providerId,
            baseUrl: baseUrlEl ? baseUrlEl.value.trim() : '',
            apiKey: apiKey || (editing ? '' : ''),
            modelName
        };
    }

    function openForm(item) {
        const isEdit = !!item;
        const providerId = isEdit ? item.providerId : (providers[0] && providers[0].id) || 'deepseek';
        const provider = providerOf(providerId);
        const docs = provider && provider.docsUrl
            ? '<a class="form-docs" href="' + UI.escapeHtml(provider.docsUrl)
                + '" target="_blank" rel="noopener">查看文档 ↗</a>'
            : '';

        const html = ''
            + '<div class="form-row form-row-head">'
            + '  <label>供应商</label>'
            + docs
            + '</div>'
            + '<div class="form-row">'
            + '  <select id="mfProvider" class="select">'
            + providers.map((p) =>
                '<option value="' + UI.escapeHtml(p.id) + '"'
                + (p.id === providerId ? ' selected' : '') + '>'
                + UI.escapeHtml(p.label) + '</option>'
            ).join('')
            + '  </select>'
            + '</div>'
            + '<div class="form-row" id="mfBaseUrlRow" hidden>'
            + '  <label>Base URL</label>'
            + '  <input id="mfBaseUrl" class="input" maxlength="255" value="'
            + UI.escapeHtml(isEdit ? (item.baseUrl || '') : '') + '">'
            + '</div>'
            + '<div class="form-row">'
            + '  <label>显示名称</label>'
            + '  <input id="mfName" class="input" maxlength="100" value="'
            + UI.escapeHtml(isEdit ? (item.name || '') : '') + '">'
            + '</div>'
            + '<div class="form-row">'
            + '  <label>API Key</label>'
            + '  <div class="key-row">'
            + '    <div class="key-input-wrap">'
            + '      <input id="mfApiKey" class="input" type="password" maxlength="512" autocomplete="off"'
            + '             placeholder="' + (isEdit ? '留空则保持原 Key' : '') + '">'
            + '      <button type="button" class="key-toggle" id="mfKeyToggle" title="显示/隐藏" aria-label="显示或隐藏 Key">👁</button>'
            + '    </div>'
            + '  </div>'
            + '  <p class="form-hint" id="mfTestHint">'
            + (isEdit && item.apiKeyMasked ? ('已保存 Key：' + UI.escapeHtml(item.apiKeyMasked)) : '')
            + '</p>'
            + '</div>'
            + '<div class="form-row">'
            + '  <label>模型名称</label>'
            + '  <div class="model-combo" id="mfModelCombo">'
            + '    <input type="hidden" id="mfModel" value="Auto">'
            + '    <button type="button" class="model-combo-trigger" id="mfModelTrigger"'
            + '            aria-haspopup="listbox" aria-expanded="false">'
            + '      <span class="model-combo-value" id="mfModelLabel">Auto</span>'
            + '      <span class="select-caret" aria-hidden="true"></span>'
            + '    </button>'
            + '    <div class="model-combo-panel" id="mfModelPanel" hidden>'
            + '      <div class="model-combo-search">'
            + '        <svg class="model-combo-search-ico" viewBox="0 0 16 16" aria-hidden="true">'
            + '          <circle cx="7" cy="7" r="4.2" fill="none" stroke="currentColor" stroke-width="1.4"/>'
            + '          <path d="m10.2 10.2 3.2 3.2" fill="none" stroke="currentColor" stroke-width="1.4"'
            + '                stroke-linecap="round"/>'
            + '        </svg>'
            + '        <input type="search" id="mfModelSearch" autocomplete="off"'
            + '               placeholder="搜索">'
            + '      </div>'
            + '      <div class="model-combo-list" id="mfModelList" role="listbox"></div>'
            + '    </div>'
            + '  </div>'
            + '</div>';

        modelComboBound = false;
        UI.Modal.open({
            title: isEdit ? '编辑模型' : '添加模型',
            html,
            buttons: [
                {
                    label: '测试连接',
                    id: 'mfTestBtn',
                    primary: true,
                    left: true,
                    keepOpen: true,
                    onClick: () => testConnection(isEdit ? item : null)
                },
                { label: '取消' },
                {
                    label: '保存',
                    primary: true,
                    onClick: () => submit(item, false)
                },
                {
                    label: '应用',
                    primary: true,
                    onClick: () => submit(item, true)
                }
            ],
            mount: () => {
                const providerSel = document.getElementById('mfProvider');
                const baseRow = document.getElementById('mfBaseUrlRow');

                function syncProviderMeta() {
                    const p = providerOf(providerSel.value);
                    baseRow.hidden = !(p && p.id === 'custom');
                    const head = document.querySelector('.form-row-head .form-docs');
                    if (head) head.remove();
                    if (p && p.docsUrl) {
                        const link = document.createElement('a');
                        link.className = 'form-docs';
                        link.href = p.docsUrl;
                        link.target = '_blank';
                        link.rel = 'noopener';
                        link.textContent = '查看文档 ↗';
                        document.querySelector('.form-row-head').appendChild(link);
                    }
                }

                providerSel.addEventListener('change', () => {
                    syncProviderMeta();
                    fillModelOptions(providerSel.value, 'Auto');
                });
                bindModelCombo();
                syncProviderMeta();
                fillModelOptions(providerId, isEdit ? (item.modelName || 'Auto') : 'Auto');

                document.getElementById('mfKeyToggle').addEventListener('click', () => {
                    const input = document.getElementById('mfApiKey');
                    input.type = input.type === 'password' ? 'text' : 'password';
                });

                UI.syncSelects();
            }
        });
    }

    async function testConnection(editing) {
        const hint = document.getElementById('mfTestHint');
        const body = readForm(!!editing);
        if (!body.apiKey && editing && editing.hasApiKey) {
            UI.toast('测试连接需要重新输入 API Key', 'error');
            return true;
        }
        if (!body.apiKey) {
            UI.toast('请先填写 API Key', 'error');
            return true;
        }
        if (hint) hint.textContent = '正在测试连接…';
        try {
            const result = await Api.testAiModel({
                providerId: body.providerId,
                baseUrl: body.baseUrl,
                apiKey: body.apiKey,
                modelName: body.modelName
            });
            if (result.ok) {
                if (hint) hint.textContent = result.message + '（' + result.latencyMs + ' ms）';
                UI.toast('连接成功', 'success');
                mergeModelOptions(result.models || []);
            } else {
                if (hint) hint.textContent = result.message;
                UI.toast(result.message, 'error');
            }
        } catch (e) {
            if (hint) hint.textContent = e.message;
            UI.toast(e.message, 'error');
        }
        return true;
    }

    async function submit(item, activate) {
        const body = readForm(!!item);
        body.activate = !!activate;
        if (!body.providerId) {
            UI.toast('请选择供应商', 'error');
            return true;
        }
        if (!item && !body.apiKey) {
            UI.toast('请填写 API Key', 'error');
            return true;
        }
        if (body.providerId === 'custom' && !body.baseUrl) {
            UI.toast('自定义供应商请填写 Base URL', 'error');
            return true;
        }
        try {
            if (item) {
                await Api.updateAiModel(item.id, body);
                UI.toast(activate ? '已保存并启用' : '模型已保存', 'success');
            } else {
                await Api.createAiModel(body);
                UI.toast(activate ? '已添加并启用' : '模型已保存', 'success');
            }
            await load();
            refreshChip();
        } catch (e) {
            UI.toast(e.message, 'error');
            return true;
        }
    }

    function render() {
        const tbody = document.getElementById('modelTbody');
        const hint = document.getElementById('modelRuntimeHint');
        if (!tbody) return;

        const active = profiles.find((p) => p.active);
        runtimeModel = active ? (active.resolvedModel || active.modelName) : runtimeModel;
        if (hint) {
            hint.textContent = active
                ? ('当前运行模型：' + (active.name || active.providerLabel) + ' · ' + (active.resolvedModel || active.modelName))
                : '当前运行模型：沿用 application.yml（尚未启用档案）';
        }

        if (!profiles.length) {
            tbody.innerHTML = '<tr><td colspan="6" class="empty-cell">还没有模型配置，点击右上角「添加模型」</td></tr>';
            return;
        }

        tbody.innerHTML = profiles.map((p) => {
            const status = p.active
                ? '<span class="tag tag-resolved">启用中</span>'
                : '<span class="tag">未启用</span>';
            return '<tr data-id="' + p.id + '">'
                + '<td><strong>' + UI.escapeHtml(p.name || '—') + '</strong>'
                + '<div class="cell-sub">' + UI.escapeHtml(p.baseUrl || '') + '</div></td>'
                + '<td>' + UI.escapeHtml(p.providerLabel || p.providerId) + '</td>'
                + '<td>' + UI.escapeHtml(p.modelName || 'Auto')
                + (p.resolvedModel && p.modelName === 'Auto'
                    ? '<div class="cell-sub">→ ' + UI.escapeHtml(p.resolvedModel) + '</div>' : '')
                + '</td>'
                + '<td class="mono">' + UI.escapeHtml(p.apiKeyMasked || '—') + '</td>'
                + '<td>' + status + '</td>'
                + '<td class="ops">'
                + (p.active ? '' : '<button type="button" class="btn-line btn-tiny" data-act="activate">启用</button>')
                + '<button type="button" class="btn-line btn-tiny" data-act="edit">编辑</button>'
                + '<button type="button" class="btn-line btn-tiny" data-act="delete">删除</button>'
                + '</td></tr>';
        }).join('');
    }

    async function load() {
        const tbody = document.getElementById('modelTbody');
        if (tbody) tbody.innerHTML = '<tr><td colspan="6" class="empty-cell">加载中…</td></tr>';
        try {
            if (!providers.length) {
                providers = (await Api.aiProviders()) || [];
            }
            profiles = (await Api.aiModels()) || [];
            const active = profiles.find((p) => p.active);
            if (active) runtimeModel = active.resolvedModel || active.modelName;
            else {
                try {
                    const health = await Api.aiHealth();
                    if (health && health.model) runtimeModel = health.model;
                } catch (e) { /* ignore */ }
            }
            render();
            refreshChip();
        } catch (e) {
            if (tbody) {
                tbody.innerHTML = '<tr><td colspan="6" class="empty-cell">加载失败：'
                    + UI.escapeHtml(e.message) + '</td></tr>';
            }
            UI.toast('模型列表加载失败：' + e.message, 'error');
        }
    }

    async function onTableClick(e) {
        const btn = e.target.closest('button[data-act]');
        if (!btn) return;
        const tr = btn.closest('tr[data-id]');
        if (!tr) return;
        const id = Number(tr.dataset.id);
        const item = profiles.find((p) => Number(p.id) === id);
        if (!item) return;

        if (btn.dataset.act === 'edit') {
            openForm(item);
            return;
        }
        if (btn.dataset.act === 'activate') {
            try {
                await Api.activateAiModel(id);
                UI.toast('已启用：' + (item.resolvedModel || item.modelName), 'success');
                await load();
            } catch (err) {
                UI.toast(err.message, 'error');
            }
            return;
        }
        if (btn.dataset.act === 'delete') {
            const ok = await UI.confirmDialog('删除模型', '确定删除「' + (item.name || item.providerLabel) + '」？');
            if (!ok) return;
            try {
                await Api.deleteAiModel(id);
                UI.toast('已删除', 'success');
                await load();
            } catch (err) {
                UI.toast(err.message, 'error');
            }
        }
    }

    function optionLabel(p) {
        return p.resolvedModel || p.modelName || '—';
    }

    function fillComposerSelect() {
        const sel = document.getElementById('modelSwitch');
        if (!sel) return;
        const active = profiles.find((p) => p.active);
        if (!profiles.length) {
            sel.innerHTML = '<option value="">—</option>'
                + '<option value="__settings__">去设置里添加…</option>';
        } else {
            sel.innerHTML = profiles.map((p) =>
                '<option value="' + p.id + '"'
                + (p.active ? ' selected' : '') + '>'
                + UI.escapeHtml(optionLabel(p)) + '</option>'
            ).join('');
            if (!active) {
                sel.insertAdjacentHTML('afterbegin',
                    '<option value="" selected>—</option>');
            }
        }
        UI.syncSelects();
    }

    async function onComposerChange() {
        const sel = document.getElementById('modelSwitch');
        if (!sel) return;
        const value = sel.value;
        if (value === '__settings__') {
            if (window.App && typeof App.go === 'function') App.go('settings');
            fillComposerSelect();
            return;
        }
        if (!value) {
            fillComposerSelect();
            return;
        }
        const id = Number(value);
        const item = profiles.find((p) => Number(p.id) === id);
        if (!item) return;
        if (item.active) return;
        try {
            await Api.activateAiModel(id);
            UI.toast('已切换模型：' + (item.resolvedModel || item.modelName), 'success');
            await load();
        } catch (e) {
            UI.toast(e.message, 'error');
            fillComposerSelect();
        }
    }

    function refreshChip() {
        fillComposerSelect();
        if (window.Chat && typeof Chat.onAgentChanged === 'function') {
            Chat.onAgentChanged();
        }
    }

    function bind() {
        const add = document.getElementById('addModelBtn');
        if (add) add.addEventListener('click', () => openForm(null));
        const refresh = document.getElementById('refreshModelsBtn');
        if (refresh) refresh.addEventListener('click', () => load());
        const tbody = document.getElementById('modelTbody');
        if (tbody) tbody.addEventListener('click', onTableClick);
        const sel = document.getElementById('modelSwitch');
        if (sel && !sel.dataset.bound) {
            sel.dataset.bound = '1';
            sel.addEventListener('change', () => onComposerChange());
        }
    }

    /** 对话页启动时也拉一次列表，不必先打开设置页 */
    async function bootComposer() {
        bind();
        try {
            if (!providers.length) providers = (await Api.aiProviders()) || [];
            profiles = (await Api.aiModels()) || [];
            const active = profiles.find((p) => p.active);
            if (active) runtimeModel = active.resolvedModel || active.modelName;
            else {
                try {
                    const health = await Api.aiHealth();
                    if (health && health.model) runtimeModel = health.model;
                } catch (e) { /* ignore */ }
            }
            fillComposerSelect();
        } catch (e) {
            fillComposerSelect();
        }
    }

    window.Settings = {
        init: bootComposer,
        load,
        fillComposerSelect,
        /** 兼容旧对话逻辑：模型页不再指定 preferredAgent */
        preferredAgent: () => null,
        currentLabel: () => runtimeModel || '—',
        currentId: () => 'model',
        runtimeModel: () => runtimeModel
    };
})();
