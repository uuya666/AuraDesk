/**
 * 提示词库后台：模板的新增、改版本、归档。
 *
 * 这里只做模板的「管」：列表、新增、编辑、归档。
 * 对话输入区的提示词抽屉已移除，不再维护抽屉缓存。
 *
 * 状态：PUBLISHED（可选）/ DRAFT（草稿，输入区不可见）/ ARCHIVED（归档，只读）。
 * 归档不可再编辑是后端定的规则，这里不另开「恢复」口子，避免绕过它。
 */
(function () {
    const STATUS = {
        PUBLISHED: { text: '已发布', cls: 'tag-resolved' },
        DRAFT: { text: '草稿', cls: 'tag-pending' },
        ARCHIVED: { text: '已归档', cls: 'tag-closed' }
    };

    const CHANNELS = [
        { value: 'chat', text: 'chat · 对话页可用' },
        { value: 'api', text: 'api · 仅后端调用' },
        { value: 'all', text: 'all · 两个渠道都算' }
    ];

    const Prompts = {
        state: { keyword: '', scene: '', status: 'ALL' },
        scenes: [],
        cache: [],
        searchTimer: null,

        init() {
            document.getElementById('createPromptBtn').addEventListener('click', () => this.openForm(null));
            document.getElementById('refreshPromptsBtn').addEventListener('click', () => {
                this.loadScenes();
                this.load();
            });

            document.getElementById('promptSearch').addEventListener('input', (e) => {
                clearTimeout(this.searchTimer);
                this.searchTimer = setTimeout(() => {
                    this.state.keyword = e.target.value.trim();
                    this.load();
                }, 320);
            });
            document.getElementById('promptSceneFilter').addEventListener('change', (e) => {
                this.state.scene = e.target.value;
                this.load();
            });
            document.getElementById('promptStatusFilter').addEventListener('change', (e) => {
                this.state.status = e.target.value;
                this.load();
            });

            document.getElementById('promptGrid').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-act]');
                if (!btn) return;
                const item = this.cache.find((p) => String(p.id) === btn.dataset.id);
                if (!item) return;
                if (btn.dataset.act === 'edit') this.openForm(item);
                if (btn.dataset.act === 'archive') this.archive(item);
            });
        },

        /** 场景下拉用 all=true：没有模板的场景也要能选，不然新建时选不到 */
        async loadScenes() {
            try {
                this.scenes = await Api.promptScenes(true) || [];
            } catch (e) {
                this.scenes = [];
            }
            const select = document.getElementById('promptSceneFilter');
            select.innerHTML = '<option value="">全部场景</option>'
                + this.scenes.map((s) => '<option value="' + this.esc(s.scene) + '">'
                    + this.esc(s.label) + '</option>').join('');
        },

        async load() {
            const grid = document.getElementById('promptGrid');
            grid.innerHTML = '<div class="empty-mini" style="grid-column:1/-1;padding:40px">正在加载…</div>';
            try {
                const list = await Api.prompts({
                    keyword: this.state.keyword,
                    scene: this.state.scene,
                    status: this.state.status
                });
                this.cache = list || [];
                this.render(this.cache);
            } catch (e) {
                grid.innerHTML = '<div class="empty-mini" style="grid-column:1/-1;padding:40px">'
                    + this.esc(e.message) + '</div>';
            }
        },

        render(list) {
            const grid = document.getElementById('promptGrid');
            const total = document.getElementById('promptTotal');
            if (total) total.textContent = '共 ' + list.length + ' 条';

            if (!list.length) {
                grid.innerHTML = '<div class="empty-mini" style="grid-column:1/-1;padding:40px">'
                    + (this.state.keyword ? '没有匹配的提示词，换个词试试' : '还没有提示词，点右上角「新增提示词」')
                    + '</div>';
                return;
            }

            grid.innerHTML = list.map((p) => {
                const status = STATUS[p.status] || { text: p.status || '—', cls: 'tag-closed' };
                const vars = (p.variables || []).length;
                const archived = p.status === 'ARCHIVED';
                return '<div class="k-card' + (archived ? ' is-archived' : '') + '">'
                    + '  <div class="k-card-head">'
                    + '    <h4>' + this.esc(p.name) + '</h4>'
                    + '    <span class="tag">' + this.esc(p.sceneLabel || p.scene) + '</span>'
                    + '  </div>'
                    + '  <div class="cell-mono pa-key">' + this.esc(p.promptKey) + '</div>'
                    + '  <p>' + this.esc(p.description || '（暂无说明）') + '</p>'
                    + '  <div class="k-meta">'
                    + '    <span class="tag ' + status.cls + '">' + this.esc(status.text) + '</span>'
                    + '    <span>v' + this.esc(p.version || '1.0.0') + '</span>'
                    + '    <span>·</span>'
                    + '    <span>' + this.esc(p.channel || 'chat') + '</span>'
                    + '    <span>·</span>'
                    + '    <span>' + (p.useCount || 0) + ' 次</span>'
                    + '    <span>·</span>'
                    + '    <span>' + (vars ? vars + ' 个变量' : '无变量') + '</span>'
                    + '  </div>'
                    + '  <div class="k-actions">'
                    + (archived
                        ? '<span class="cell-mono">归档后只读</span>'
                        : '<button type="button" class="link-btn" data-act="edit" data-id="' + p.id + '">编辑</button>'
                          + '<button type="button" class="link-btn muted" data-act="archive" data-id="' + p.id + '">归档</button>')
                    + '  </div>'
                    + '</div>';
            }).join('');
        },

        /* ---------------- 新增 / 编辑弹窗 ---------------- */

        openForm(item) {
            const isEdit = !!item;
            const html = ''
                + '<div class="form-grid">'
                + '  <div class="form-row"><label>名称 *</label>'
                + '  <input id="pfName" class="input" maxlength="64" placeholder="如：按需求选货"></div>'
                + '  <div class="form-row"><label>标识（唯一，英文 + 点号）</label>'
                + '  <input id="pfKey" class="input" maxlength="64" placeholder="product-advisor.recommend"></div>'
                + '</div>'
                + '<div class="form-grid">'
                + '  <div class="form-row"><label>所属场景 *</label><select id="pfScene" class="select">'
                + this.sceneOptions(item) + '</select></div>'
                + '  <div class="form-row"><label>渠道</label><select id="pfChannel" class="select">'
                + CHANNELS.map((c) => '<option value="' + c.value + '">' + this.esc(c.text) + '</option>').join('')
                + '</select></div>'
                + '</div>'
                + '<div class="form-row"><label>一句话说明</label>'
                + '<input id="pfDesc" class="input" maxlength="200" placeholder="列表里显示，写清什么时候该用它"></div>'
                + '<div class="form-row"><label>提示词正文 *</label>'
                + '<textarea id="pfContent" class="pf-content" placeholder="用 {{变量名}} 写占位，例如：客户需求是 {{message}}"></textarea>'
                + '<span class="form-hint" id="pfVersionHint"></span></div>'
                + '<div class="form-row"><label>变量定义</label>'
                + '<div class="pf-vars" id="pfVars"></div>'
                + '<div class="pf-vars-foot">'
                + '<button type="button" class="link-btn" id="pfAddVar">+ 添加变量</button>'
                + '<button type="button" class="link-btn muted" id="pfScanVars" title="扫一遍正文，把还没登记的 {{占位符}} 补成变量行">从正文提取占位符</button>'
                + '</div></div>'
                + '<div class="form-grid">'
                + '  <div class="form-row"><label>输出要求</label>'
                + '  <input id="pfOutput" class="input" maxlength="500" placeholder="如：三段式，每段不超过 4 行"></div>'
                + '  <div class="form-row"><label>约束条件</label>'
                + '  <input id="pfConstraints" class="input" maxlength="500" placeholder="如：不编造价格与库存"></div>'
                + '</div>'
                + '<div class="form-grid">'
                + '  <div class="form-row"><label>状态</label><select id="pfStatus" class="select">'
                + '    <option value="PUBLISHED">已发布（对话页可选）</option>'
                + '    <option value="DRAFT">草稿（先存着，不上线）</option></select></div>'
                + '  <div class="form-row"><label>排序号（越小越靠前）</label>'
                + '  <input id="pfSort" class="input" type="number" min="0" max="9999" value="100"></div>'
                + '</div>'
                + '<div class="form-row"><label>改动说明</label>'
                + '<input id="pfNote" class="input" maxlength="200" placeholder="这次改了什么，方便下次接手"></div>';

            UI.Modal.open({
                title: isEdit ? '编辑提示词' : '新增提示词',
                wide: true,
                html,
                buttons: [
                    { label: '取消' },
                    { label: '保存', primary: true, onClick: () => this.submit(item) }
                ],
                mount: () => {
                    document.getElementById('pfAddVar').addEventListener('click', () => this.addVarRow());
                    document.getElementById('pfScanVars').addEventListener('click', () => this.scanVars());
                    document.getElementById('pfVars').addEventListener('click', (e) => {
                        const btn = e.target.closest('button[data-remove]');
                        if (btn) btn.closest('.pf-var-row').remove();
                    });

                    if (isEdit) {
                        const key = document.getElementById('pfKey');
                        key.value = item.promptKey;
                        key.readOnly = true;
                        key.title = '标识发布后不可改，换了会让路由与引用断掉';

                        document.getElementById('pfName').value = item.name || '';
                        document.getElementById('pfScene').value = item.scene;
                        document.getElementById('pfChannel').value = item.channel || 'chat';
                        document.getElementById('pfDesc').value = item.description || '';
                        document.getElementById('pfContent').value = item.content || '';
                        document.getElementById('pfOutput').value = item.outputSpec || '';
                        document.getElementById('pfConstraints').value = item.constraints || '';
                        document.getElementById('pfStatus').value = item.status === 'DRAFT' ? 'DRAFT' : 'PUBLISHED';
                        document.getElementById('pfSort').value = item.sortNo == null ? 100 : item.sortNo;
                        document.getElementById('pfVersionHint').textContent =
                            '当前 v' + (item.version || '1.0.0') + ' · 只改名字不动版本，改正文会自动升到下一个 patch 版本';
                        (item.variables || []).forEach((v) => this.addVarRow(v));
                    } else {
                        document.getElementById('pfVersionHint').textContent =
                            '新建默认 v1.0.0；正文里的 {{占位符}} 建议都在下面登记，缺必填变量时不会发出去';
                        document.getElementById('pfScene').value = this.state.scene || 'chat';
                        document.getElementById('pfChannel').value = 'chat';
                    }
                }
            });
        },

        /** 已知场景做下拉；编辑遇到自定义场景时临时补一项，别把原值悄悄改掉 */
        sceneOptions(item) {
            // 字典接口挂了也不能让下拉变空白：退回内置场景表，顺序与后端 PromptScenes 一致
            const source = this.scenes.length ? this.scenes : [
                { scene: 'product-advisor', label: '商品推荐' },
                { scene: 'product-order', label: '商品购买' },
                { scene: 'knowledge-qa', label: '知识问答' },
                { scene: 'sales-report', label: '售货报表' },
                { scene: 'chat', label: '通用对话' },
                { scene: 'router', label: '意图路由' }
            ];
            const options = source.map((s) => ({ scene: s.scene, label: s.label }));
            if (item && !options.some((s) => s.scene === item.scene)) {
                options.push({ scene: item.scene, label: item.sceneLabel || item.scene });
            }
            return options.map((s) => '<option value="' + this.esc(s.scene) + '">'
                + this.esc(s.label + '（' + s.scene + '）') + '</option>').join('');
        },

        addVarRow(variable) {
            const v = variable || {};
            const row = document.createElement('div');
            row.className = 'pf-var-row';
            row.innerHTML = '<input class="input" data-f="name" maxlength="40" placeholder="变量名 message" value="' + this.esc(v.name || '') + '">'
                + '<input class="input" data-f="label" maxlength="20" placeholder="中文名 客户需求" value="' + this.esc(v.label || '') + '">'
                + '<input class="input" data-f="example" maxlength="60" placeholder="输入框示例（可选）" value="' + this.esc(v.example || '') + '">'
                + '<label class="pf-var-req"><input type="checkbox" data-f="required">必填</label>'
                + '<button type="button" class="link-btn muted" data-remove>删除</button>';
            row.querySelector('[data-f="required"]').checked = v.required !== false;
            document.getElementById('pfVars').appendChild(row);
        },

        /** 从正文扫 {{name}}，只补没登记的，已有的行不覆盖（人工填的中文名更准） */
        scanVars() {
            const content = document.getElementById('pfContent').value || '';
            const names = [];
            content.replace(/\{\{\s*([a-zA-Z_][a-zA-Z0-9_]*)\s*\}\}/g, (raw, name) => {
                if (names.indexOf(name) === -1) names.push(name);
                return raw;
            });
            const existing = this.collectVars(false).map((v) => v.name);
            let added = 0;
            names.forEach((name) => {
                if (existing.indexOf(name) === -1) {
                    this.addVarRow({ name, required: true });
                    added++;
                }
            });
            UI.toast(added ? '补了 ' + added + ' 个变量' : '正文里的占位符都已登记', 'success');
        },

        /** 读变量表；strict=false 时跳过校验，扫描功能复用它 */
        collectVars(strict) {
            const rows = document.querySelectorAll('#pfVars .pf-var-row');
            const vars = [];
            for (const row of rows) {
                const name = row.querySelector('[data-f="name"]').value.trim();
                const label = row.querySelector('[data-f="label"]').value.trim();
                const example = row.querySelector('[data-f="example"]').value.trim();
                const required = row.querySelector('[data-f="required"]').checked;
                if (!name && !label && !example) continue;
                if (strict) {
                    if (!/^[a-zA-Z_][a-zA-Z0-9_]*$/.test(name)) {
                        throw new Error('变量名「' + (name || '空') + '」不合法：字母或下划线开头，不能有空格');
                    }
                    if (vars.some((v) => v.name === name)) {
                        throw new Error('变量 ' + name + ' 重复了，合并成一行');
                    }
                }
                vars.push({ name, label, example, required });
            }
            return vars;
        },

        async submit(item) {
            let variables;
            try {
                variables = this.collectVars(true);
            } catch (e) {
                UI.toast(e.message, 'error');
                return true;
            }

            const sort = parseInt(document.getElementById('pfSort').value, 10);
            const body = {
                name: document.getElementById('pfName').value.trim(),
                scene: document.getElementById('pfScene').value,
                channel: document.getElementById('pfChannel').value,
                description: document.getElementById('pfDesc').value.trim(),
                content: document.getElementById('pfContent').value,
                variables,
                outputSpec: document.getElementById('pfOutput').value.trim(),
                constraints: document.getElementById('pfConstraints').value.trim(),
                status: document.getElementById('pfStatus').value,
                sortNo: isNaN(sort) ? 100 : sort,
                changeNote: document.getElementById('pfNote').value.trim()
            };
            if (!item) body.promptKey = document.getElementById('pfKey').value.trim();

            if (!body.name || !body.content.trim()) {
                UI.toast('名称和正文不能为空', 'error');
                return true;
            }
            if (!body.scene) {
                UI.toast('请选择场景', 'error');
                return true;
            }
            if (!item && !/^[a-zA-Z][a-zA-Z0-9_.-]{1,63}$/.test(body.promptKey)) {
                UI.toast('标识要英文开头，可含字母数字和 . _ -，如 chat.generic', 'error');
                return true;
            }

            try {
                const saved = item ? await Api.updatePrompt(item.id, body) : await Api.createPrompt(body);
                UI.toast(item && saved ? '已保存，当前 v' + saved.version : '已保存', 'success');
                this.load();
                return false;
            } catch (e) {
                UI.toast(e.message, 'error');
                return true;
            }
        },

        async archive(item) {
            const ok = await UI.confirmDialog('归档提示词',
                '归档后「' + this.esc(item.name) + '」将标记为只读，记录保留、不可再编辑。要恢复只能新建一条。确定归档吗？', '归档');
            if (!ok) return;
            try {
                await Api.archivePrompt(item.id);
                UI.toast('已归档', 'success');
                this.load();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        esc(text) {
            return String(text == null ? '' : text)
                .replace(/&/g, '&amp;')
                .replace(/</g, '&lt;')
                .replace(/>/g, '&gt;')
                .replace(/"/g, '&quot;');
        }
    };

    window.Prompts = Prompts;
})();
