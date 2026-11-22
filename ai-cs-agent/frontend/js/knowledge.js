/**
 * 知识库：AI 回答的事实来源
 */
(function () {
    const Knowledge = {
        state: { keyword: '', category: '' },

        init() {
            let timer = null;
            document.getElementById('knowledgeSearch').addEventListener('input', (e) => {
                clearTimeout(timer);
                timer = setTimeout(() => {
                    this.state.keyword = e.target.value.trim();
                    this.load();
                }, 320);
            });

            document.getElementById('knowledgeCategory').addEventListener('change', (e) => {
                this.state.category = e.target.value;
                this.load();
            });

            document.getElementById('createKnowledgeBtn').addEventListener('click', () => this.openForm(null));

            document.getElementById('knowledgeGrid').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-act]');
                if (!btn) return;
                const id = Number(btn.dataset.id);
                const card = btn.closest('.k-card');
                const item = this.cache.find((k) => k.id === id);
                if (btn.dataset.act === 'edit' && item) this.openForm(item);
                if (btn.dataset.act === 'delete') this.remove(id, card);
            });
        },

        fillFilters() {
            document.getElementById('knowledgeCategory').innerHTML = UI.dictOptions('knowledgeCategory', '全部分类');
        },

        cache: [],

        async load() {
            try {
                const list = await Api.knowledgeList(this.state.keyword, this.state.category);
                this.cache = list || [];
                this.render(this.cache);
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        render(list) {
            const grid = document.getElementById('knowledgeGrid');
            if (!list.length) {
                grid.innerHTML = '<div class="empty-mini" style="grid-column:1/-1;padding:40px">没有匹配的文章</div>';
                return;
            }

            grid.innerHTML = list.map((k) => ''
                + '<div class="k-card">'
                + '  <div class="k-card-head">'
                + '    <h4>' + UI.escapeHtml(k.title) + '</h4>'
                + '    <span class="tag">' + UI.label('knowledgeCategory', k.category) + '</span>'
                + '  </div>'
                + '  <p>' + UI.escapeHtml(k.content) + '</p>'
                + '  <div class="k-meta">'
                + '    <span>' + (k.enabled === 1 ? '● 已启用' : '○ 已停用') + '</span>'
                + '    <span>·</span>'
                + '    <span>' + UI.fmtDateTime(k.updatedAt) + '</span>'
                + '    ' + (k.keywords ? '<span>· ' + UI.escapeHtml(k.keywords) + '</span>' : '')
                + '  </div>'
                + '  <div class="k-actions">'
                + '    <button class="link-btn" data-act="edit" data-id="' + k.id + '">编辑</button>'
                + '    <button class="link-btn muted" data-act="delete" data-id="' + k.id + '">删除</button>'
                + '  </div>'
                + '</div>').join('');
        },

        openForm(item) {
            const isEdit = !!item;
            const html = ''
                + '<div class="form-row"><label>标题</label>'
                + '<input id="kfTitle" class="input" maxlength="120" value="' + UI.escapeHtml(isEdit ? item.title : '') + '"></div>'
                + '<div class="form-grid">'
                + '  <div class="form-row"><label>分类</label><select id="kfCategory" class="select">'
                + UI.dictOptions('knowledgeCategory') + '</select></div>'
                + '  <div class="form-row"><label>是否启用</label><select id="kfEnabled" class="select">'
                + '    <option value="1">启用</option><option value="0">停用</option></select></div>'
                + '</div>'
                + '<div class="form-row"><label>关键词</label>'
                + '<input id="kfKeywords" class="input" maxlength="255" placeholder="逗号分隔，例如：退货,运费,七天" '
                + 'value="' + UI.escapeHtml(isEdit ? (item.keywords || '') : '') + '"></div>'
                + '<div class="form-row"><label>正文</label>'
                + '<textarea id="kfContent" style="min-height:150px">' + UI.escapeHtml(isEdit ? item.content : '') + '</textarea>'
                + '<span class="form-hint">这段文字会被检索出来作为上下文交给模型，写得越具体，回答越准</span></div>';

            UI.Modal.open({
                title: isEdit ? '编辑知识库文章' : '新增知识库文章',
                html,
                buttons: [
                    { label: '取消' },
                    {
                        label: '保存',
                        primary: true,
                        onClick: () => this.submit(item)
                    }
                ],
                mount: () => {
                    document.getElementById('kfCategory').value = isEdit ? item.category : 'AFTER_SALE';
                    document.getElementById('kfEnabled').value = isEdit ? String(item.enabled) : '1';
                }
            });
        },

        async submit(item) {
            const body = {
                title: document.getElementById('kfTitle').value.trim(),
                category: document.getElementById('kfCategory').value,
                content: document.getElementById('kfContent').value.trim(),
                keywords: document.getElementById('kfKeywords').value.trim(),
                enabled: Number(document.getElementById('kfEnabled').value)
            };

            if (!body.title || !body.content) {
                UI.toast('标题和正文不能为空', 'error');
                return true;
            }

            try {
                if (item) {
                    await Api.updateKnowledge(item.id, body);
                } else {
                    await Api.createKnowledge(body);
                }
                UI.toast('已保存', 'success');
                this.load();
                return false;
            } catch (e) {
                UI.toast(e.message, 'error');
                return true;
            }
        },

        async remove(id) {
            const ok = await UI.confirmDialog('删除文章', '删除后 AI 将无法引用这篇内容，确定删除吗？', '删除');
            if (!ok) return;
            try {
                await Api.deleteKnowledge(id);
                UI.toast('已删除', 'success');
                this.load();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        }
    };

    window.Knowledge = Knowledge;
})();
