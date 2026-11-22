/**
 * 提示词库：输入区上方的小抽屉。
 *
 * 职责只有三件事：
 *   1. 拉模板列表（按场景分组、可搜索）；
 *   2. 选一个模板，把变量填进去，本地实时预览；
 *   3. 把渲染结果塞进输入框（或直接发送）。
 *
 * 不负责模板维护（新增 / 改版本）——那是后台的事，入口在接口层，
 * 这里只做「用」，避免把聊天面板做成一个管理后台。
 */
(function () {
    const PromptLib = {
        state: {
            open: false,
            loaded: false,
            loading: false,
            scenes: [],
            items: [],
            scene: '',
            keyword: '',
            current: null,     // 详情页正在看的模板
            vars: {},
            error: null
        },
        el: {},
        searchTimer: null,

        init() {
            this.el = {
                btn: document.getElementById('promptLibBtn'),
                count: document.getElementById('promptLibCount'),
                panel: document.getElementById('promptLibPanel'),
                tabs: document.getElementById('promptLibTabs'),
                body: document.getElementById('promptLibBody'),
                foot: document.getElementById('promptLibFoot'),
                search: document.getElementById('promptLibSearch')
            };
            if (!this.el.btn || !this.el.panel) return;

            this.el.btn.addEventListener('click', (e) => {
                e.stopPropagation();
                this.toggle();
            });

            this.el.search.addEventListener('input', () => {
                // 输入即搜，但别每敲一个字请求一次
                clearTimeout(this.searchTimer);
                this.searchTimer = setTimeout(() => {
                    this.state.keyword = this.el.search.value.trim();
                    // 换搜索词就退出详情：否则列表换了，详情还停在旧模板上
                    this.state.current = null;
                    this.state.vars = {};
                    this.loadList();
                }, 220);
            });

            this.el.tabs.addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-scene]');
                if (!btn) return;
                this.state.scene = btn.dataset.scene;
                this.state.current = null;
                this.state.vars = {};
                this.renderTabs();
                this.loadList();
            });

            this.el.body.addEventListener('click', (e) => this.onBodyClick(e));
            this.el.foot.addEventListener('click', (e) => this.onFootClick(e));

            document.addEventListener('mousedown', (e) => {
                if (!this.state.open) return;
                if (this.el.panel.contains(e.target) || this.el.btn.contains(e.target)) return;
                this.close();
            });
            document.addEventListener('keydown', (e) => {
                if (e.key === 'Escape' && this.state.open) {
                    e.stopPropagation();
                    this.close();
                }
            });

            // 角标先显示总数，进页面就知道库里有多少条
            this.loadScenes();
        },

        /* ---------------- 开关 ---------------- */

        toggle() {
            if (this.state.open) this.close();
            else this.open();
        },

        open() {
            this.state.open = true;
            this.el.panel.hidden = false;
            this.el.btn.setAttribute('aria-expanded', 'true');
            this.el.btn.classList.add('is-on');
            this.el.search.value = this.state.keyword;

            if (!this.state.loaded) {
                this.loadScenes();
                this.loadList();
            } else {
                this.render();
            }
        },

        close() {
            this.state.open = false;
            this.el.panel.hidden = true;
            this.el.btn.setAttribute('aria-expanded', 'false');
            this.el.btn.classList.remove('is-on');
            // 关掉详情，但保留搜索与场景，下次打开还在原处
            this.state.current = null;
        },

        /* ---------------- 数据 ---------------- */

        async loadScenes() {
            try {
                const scenes = await Api.promptScenes();
                this.state.scenes = scenes || [];
                const total = this.state.scenes.reduce((sum, s) => sum + (s.count || 0), 0);
                if (this.el.count) this.el.count.textContent = total;
            } catch (e) {
                // 角标失败不打扰客户：面板里会给出可重试的错误态
                if (this.el.count) this.el.count.textContent = '0';
            }
        },

        async loadList() {
            this.state.loading = true;
            this.state.error = null;
            this.renderBody();
            try {
                const items = await Api.prompts({
                    scene: this.state.scene,
                    keyword: this.state.keyword
                });
                this.state.items = items || [];
                this.state.loaded = true;
            } catch (e) {
                this.state.error = e.message || '加载失败';
                this.state.items = [];
            } finally {
                this.state.loading = false;
                this.render();
            }
        },

        /* ---------------- 渲染 ---------------- */

        render() {
            this.renderTabs();
            this.renderBody();
            this.renderFoot();
        },

        renderTabs() {
            if (!this.el.tabs) return;
            const parts = [];
            const all = this.state.scenes.reduce((sum, s) => sum + (s.count || 0), 0);
            parts.push(this.tabHtml('', '全部', all));
            this.state.scenes.forEach((s) => parts.push(this.tabHtml(s.scene, s.label, s.count)));
            this.el.tabs.innerHTML = parts.join('');
        },

        tabHtml(scene, label, count) {
            const on = this.state.scene === scene ? ' is-on' : '';
            return '<button type="button" class="prompt-tab' + on + '" data-scene="' + this.esc(scene) + '">'
                + this.esc(label) + '<em>' + (count == null ? '' : count) + '</em></button>';
        },

        renderBody() {
            if (!this.el.body) return;
            if (this.state.loading) {
                this.el.body.innerHTML = '<div class="prompt-hint">正在加载提示词…</div>';
                return;
            }
            if (this.state.error) {
                this.el.body.innerHTML = '<div class="prompt-hint is-error">'
                    + this.esc(this.state.error)
                    + '<button type="button" class="prompt-retry" data-act="retry">重试</button></div>';
                return;
            }
            if (this.state.current) {
                this.el.body.innerHTML = this.detailHtml(this.state.current);
                this.el.body.scrollTop = 0;
                this.bindVarInputs();
                return;
            }
            if (!this.state.items.length) {
                this.el.body.innerHTML = '<div class="prompt-hint">'
                    + (this.state.keyword ? '没有匹配的提示词，换个词试试' : '这个场景还没有提示词')
                    + '</div>';
                return;
            }

            // 按场景分组：同一个智能体的模板放一起，找起来不用逐条读标签
            const parts = [];
            let lastScene = null;
            this.state.items.forEach((item) => {
                if (item.scene !== lastScene) {
                    lastScene = item.scene;
                    parts.push('<div class="prompt-group">' + this.esc(item.sceneLabel || item.scene) + '</div>');
                }
                parts.push(this.itemHtml(item));
            });
            this.el.body.innerHTML = parts.join('');
        },

        itemHtml(item) {
            const vars = item.variables || [];
            const required = vars.filter((v) => v.required !== false).length;
            const meta = [];
            if (required) meta.push(required + ' 个变量');
            if (item.useCount) meta.push('用过 ' + item.useCount + ' 次');
            return '<button type="button" class="prompt-item" data-prompt="' + item.id + '">'
                + '<span class="prompt-item-main">'
                + '<b>' + this.esc(item.name) + '</b>'
                + '<small>' + this.esc(item.description || item.promptKey) + '</small>'
                + '</span>'
                + (meta.length ? '<span class="prompt-item-meta">' + this.esc(meta.join(' · ')) + '</span>' : '')
                + '<span class="prompt-arrow" aria-hidden="true">›</span>'
                + '</button>';
        },

        detailHtml(item) {
            const vars = item.variables || [];
            const varHtml = vars.map((v) => {
                const required = v.required !== false;
                return '<label class="prompt-var">'
                    + '<span>' + this.esc(v.label || v.name)
                    + (required ? '<i>必填</i>' : '<i class="is-optional">选填</i>') + '</span>'
                    + '<input type="text" data-var="' + this.esc(v.name) + '" autocomplete="off"'
                    + ' placeholder="' + this.esc(v.example || '') + '"'
                    + ' value="' + this.esc(this.state.vars[v.name] || '') + '">'
                    + '</label>';
            }).join('');

            const extras = [];
            if (item.outputSpec) extras.push('<div><b>输出要求</b>' + this.esc(item.outputSpec) + '</div>');
            if (item.constraints) extras.push('<div><b>约束条件</b>' + this.esc(item.constraints) + '</div>');

            return '<div class="prompt-detail">'
                + '<button type="button" class="prompt-back" data-act="back">‹ 返回列表</button>'
                + '<div class="prompt-detail-head">'
                + '<b>' + this.esc(item.name) + '</b>'
                + '<span class="prompt-badge">' + this.esc(item.sceneLabel || item.scene) + '</span>'
                + '<em>v' + this.esc(item.version || '1.0.0') + '</em>'
                + '</div>'
                + (item.description ? '<p class="prompt-detail-desc">' + this.esc(item.description) + '</p>' : '')
                + (vars.length ? '<div class="prompt-vars">' + varHtml + '</div>' : '')
                + '<div class="prompt-preview">'
                + '<div class="prompt-preview-head">预览<span>（{{占位符}} 会原样保留，方便看出还缺什么）</span></div>'
                + '<pre id="promptPreview">' + this.esc(this.previewText(item)) + '</pre>'
                + '</div>'
                + (extras.length ? '<div class="prompt-extras">' + extras.join('') + '</div>' : '')
                + '</div>';
        },

        /** 底栏：左边提示还缺几项，右边两个动作 */
        renderFoot() {
            if (!this.el.foot) return;
            if (!this.state.current) {
                this.el.foot.innerHTML = '<span class="prompt-foot-hint">共 ' + this.state.items.length
                    + ' 条 · 选中后填好变量即可发送</span>';
                return;
            }
            const missing = this.missingVars(this.state.current);
            const hint = missing.length
                ? '还差：' + missing.map((v) => v.label || v.name).join('、')
                : '变量已填齐，可以填入或直接发送';
            const disabled = missing.length ? ' disabled' : '';
            this.el.foot.innerHTML = '<span class="prompt-foot-hint' + (missing.length ? ' is-warn' : '') + '">'
                + this.esc(hint) + '</span>'
                + '<span class="prompt-foot-actions">'
                + '<button type="button" class="prompt-btn" data-act="fill"' + disabled + '>填入输入框</button>'
                + '<button type="button" class="prompt-btn is-primary" data-act="send"' + disabled + '>发送</button>'
                + '</span>';
        },

        bindVarInputs() {
            this.el.body.querySelectorAll('input[data-var]').forEach((input) => {
                input.addEventListener('input', () => {
                    this.state.vars[input.dataset.var] = input.value;
                    const preview = document.getElementById('promptPreview');
                    if (preview) preview.textContent = this.previewText(this.state.current);
                    this.renderFoot();
                });
            });
        },

        /* ---------------- 交互 ---------------- */

        onBodyClick(e) {
            const retry = e.target.closest('[data-act="retry"]');
            if (retry) {
                this.loadScenes();
                this.loadList();
                return;
            }
            const back = e.target.closest('[data-act="back"]');
            if (back) {
                this.state.current = null;
                this.state.vars = {};
                this.render();
                this.el.body.scrollTop = 0;
                return;
            }
            const item = e.target.closest('[data-prompt]');
            if (!item) return;
            const found = this.state.items.find((p) => String(p.id) === item.dataset.prompt);
            if (!found) return;
            this.state.current = found;
            this.state.vars = {};
            this.render();
            // 详情页第一个输入框自动聚焦，少点一次
            const first = this.el.body.querySelector('input[data-var]');
            if (first) first.focus();
        },

        onFootClick(e) {
            const btn = e.target.closest('button[data-act]');
            if (!btn || btn.disabled || !this.state.current) return;
            const action = btn.dataset.act;
            if (action !== 'fill' && action !== 'send') return;

            const text = this.previewText(this.state.current);
            if (this.missingVars(this.state.current).length) return;

            this.markUsed(this.state.current.id);
            Chat.fillInput(text);
            if (action === 'send') {
                this.close();
                Chat.send({ intent: 'chat' });
            } else {
                this.close();
                UI.toast('已填入输入框，可补充后再发送', 'success');
            }
        },

        markUsed(id) {
            // 计数失败不影响主流程，别弹错打扰客户
            Api.usePrompt(id).catch(() => {});
        },

        /* ---------------- 工具 ---------------- */

        /** 本地渲染：与后端 PromptRenderer 同规则（选填留空 → 空串，必填缺失 → 保留占位） */
        previewText(item) {
            const defs = item.variables || [];
            const optional = new Set(defs.filter((v) => v.required === false).map((v) => v.name));
            const content = item.content || '';
            return content.replace(/\{\{\s*([a-zA-Z_][a-zA-Z0-9_]*)\s*\}\}/g, (raw, name) => {
                const value = this.state.vars[name];
                if (value != null && String(value).trim() !== '') return String(value).trim();
                return optional.has(name) ? '' : raw;
            });
        },

        missingVars(item) {
            const defs = item.variables || [];
            return defs.filter((v) => {
                if (v.required === false) return false;
                const value = this.state.vars[v.name];
                return value == null || String(value).trim() === '';
            });
        },

        esc(text) {
            return String(text == null ? '' : text)
                .replace(/&/g, '&amp;')
                .replace(/</g, '&lt;')
                .replace(/>/g, '&gt;')
                .replace(/"/g, '&quot;');
        }
    };

    window.PromptLib = PromptLib;
})();
