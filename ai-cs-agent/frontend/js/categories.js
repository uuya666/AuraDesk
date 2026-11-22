/**
 * 商品分类：多级分类的列表与维护。
 *
 * 后端返回先序平铺（一级 → 它的整棵子树 → 下一个一级），每个节点带 depth / pathName / childrenCount。
 * 前端按 parentId 拼回树，子分类默认收在父分类的展开箭头里（下拉展示），
 * 这样分类再多也不会一次铺满整屏。
 */
(function () {
    const LEVEL_LABEL = ['一级', '二级', '三级', '四级', '五级', '六级', '七级', '八级'];

    const Categories = {
        cache: [],
        keyword: '',
        /** 收起的分类 id：默认只展开一级，更深层折叠，靠箭头逐级下拉 */
        collapsed: new Set(),

        init() {
            let timer = null;
            document.getElementById('categoryKeyword').addEventListener('input', (e) => {
                clearTimeout(timer);
                timer = setTimeout(() => {
                    this.keyword = e.target.value.trim();
                    this.load();
                }, 320);
            });

            document.getElementById('refreshCategoriesBtn').addEventListener('click', () => this.load());
            document.getElementById('createCategoryBtn').addEventListener('click', () => this.openForm(null));

            const toggleAll = document.getElementById('toggleAllCategoriesBtn');
            if (toggleAll) {
                toggleAll.addEventListener('click', () => this.toggleAll());
            }

            document.getElementById('categoryTbody').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-act]');
                if (!btn) return;
                const id = Number(btn.dataset.id);
                const item = this.cache.find((c) => c.id === id);
                if (btn.dataset.act === 'toggle') this.toggleNode(id);
                if (btn.dataset.act === 'edit') this.openForm(item);
                if (btn.dataset.act === 'delete') this.remove(id);
            });
        },

        async load() {
            try {
                const list = await Api.productCategories({ keyword: this.keyword });
                const first = !this.cache.length;
                this.cache = list || [];
                // 首次加载：只展开一级，二级以下收起来，让「下拉展示子分类」有东西可点
                if (first) this.collapsed = this.defaultCollapsed(this.cache);
                this.renderTable(this.cache);
                this.syncToggleAllLabel();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        defaultCollapsed(list) {
            const collapsed = new Set();
            list.forEach((c) => {
                if (c.childrenCount > 0 && c.depth > 1) collapsed.add(c.id);
            });
            return collapsed;
        },

        toggleNode(id) {
            if (this.collapsed.has(id)) {
                this.collapsed.delete(id);
            } else {
                this.collapsed.add(id);
            }
            this.renderTable(this.cache);
            this.syncToggleAllLabel();
        },

        /** 一键展开 / 收起（只作用于有子分类的节点） */
        toggleAll() {
            const parents = this.cache.filter((c) => c.childrenCount > 0);
            const allExpanded = parents.every((c) => !this.collapsed.has(c.id));
            this.collapsed = allExpanded ? new Set(parents.map((c) => c.id)) : new Set();
            this.renderTable(this.cache);
            this.syncToggleAllLabel();
        },

        syncToggleAllLabel() {
            const btn = document.getElementById('toggleAllCategoriesBtn');
            if (!btn) return;
            const parents = this.cache.filter((c) => c.childrenCount > 0);
            const allExpanded = parents.length > 0 && parents.every((c) => !this.collapsed.has(c.id));
            btn.textContent = allExpanded ? '全部收起' : '全部展开';
            btn.disabled = parents.length === 0;
        },

        /** 拼父子：后端已排好序，这里只负责分组，不再排序 */
        buildTree(list) {
            const ids = new Set(list.map((c) => c.id));
            const byParent = new Map();
            list.forEach((c) => {
                const pid = ids.has(Number(c.parentId)) ? Number(c.parentId) : 0;
                if (!byParent.has(pid)) byParent.set(pid, []);
                byParent.get(pid).push(c);
            });
            return byParent;
        },

        renderTable(list) {
            const tbody = document.getElementById('categoryTbody');
            if (!list.length) {
                tbody.innerHTML = '<tr><td colspan="8" style="text-align:center;color:#8d95a8;padding:40px">没有符合条件的分类</td></tr>';
                return;
            }

            const byParent = this.buildTree(list);
            // 搜索时全部展开：用户搜了「胶囊咖啡机」，不能还让他一层层点开才看得到
            const expandAll = !!this.keyword;
            const rows = [];
            const walk = (parentId) => {
                (byParent.get(parentId) || []).forEach((c) => {
                    const children = byParent.get(c.id) || [];
                    const open = expandAll || !this.collapsed.has(c.id);
                    rows.push(this.renderRow(c, children.length, open));
                    if (children.length && open) walk(c.id);
                });
            };
            walk(0);
            tbody.innerHTML = rows.join('');
        },

        renderRow(c, childCount, open) {
            const depth = c.depth || 1;
            const indent = 14 + (depth - 1) * 20;
            const levelText = LEVEL_LABEL[depth - 1] || (depth + '级');
            const levelTag = depth === 1
                ? '<span class="tag tag-processing">' + levelText + '</span>'
                : '<span class="tag">' + levelText + '</span>';

            const arrow = childCount > 0
                ? '<button class="cat-toggle' + (open ? ' open' : '') + '" data-act="toggle" data-id="' + c.id
                    + '" title="' + (open ? '收起子分类' : '展开 ' + childCount + ' 个子分类') + '">'
                    + '<svg class="cat-caret" viewBox="0 0 10 10" aria-hidden="true">'
                    + '<path d="M3.4 1.6 7.4 5l-4 3.4z"/></svg></button>'
                : '<span class="cat-toggle cat-toggle-empty"></span>';

            // 收起时给个「+N」提示，不然看不出这颗子树有几层
            const more = childCount > 0 && !open
                ? '<span class="cat-more">+' + childCount + '</span>'
                : '';

            return '<tr>'
                + '<td class="cat-name" style="padding-left:' + indent + 'px">'
                + arrow + '<span class="cat-label' + (depth === 1 ? ' cat-strong' : '') + '">'
                + UI.escapeHtml(c.name) + '</span>' + more
                + '</td>'
                + '<td>' + levelTag + '</td>'
                + '<td class="cell-sub">' + UI.escapeHtml(c.parentName || '—') + '</td>'
                + '<td class="cell-mono">' + (c.sortNo == null ? 0 : c.sortNo) + '</td>'
                + '<td class="cell-mono">' + c.productCount + '</td>'
                + '<td>' + UI.enabledTag(c.enabled) + '</td>'
                + '<td class="cell-sub">' + UI.fmtDateTime(c.createdAt) + '</td>'
                + '<td><div class="row-actions">'
                + '<button class="link-btn" data-act="edit" data-id="' + c.id + '">编辑</button>'
                + '<button class="link-btn muted" data-act="delete" data-id="' + c.id + '">删除</button>'
                + '</div></td>'
                + '</tr>';
        },

        /* ---------------- 新增 / 编辑 ---------------- */
        async openForm(item) {
            const isEdit = !!item;
            if (!this.cache.length) {
                await this.load();
            }

            // 上级分类可以选任意层级，但要排除自己和自己的子孙（否则树会成环）
            const blocked = isEdit ? this.selfAndDescendants(item.id) : new Set();
            const parentOptions = this.cache
                .filter((c) => !blocked.has(c.id))
                .map((c) => '<option value="' + c.id + '">' + '　'.repeat(Math.max(c.depth - 1, 0))
                    + (c.depth > 1 ? '└ ' : '') + UI.escapeHtml(c.name) + '</option>')
                .join('');

            const html = ''
                + '<div class="form-row"><label>分类名称</label>'
                + '  <input id="cfName" class="input" maxlength="50" placeholder="例如 全自动咖啡机" value="'
                + UI.escapeHtml(isEdit ? item.name : '') + '"></div>'
                + '<div class="form-row"><label>上级分类</label>'
                + '  <select id="cfParent" class="select">'
                + '    <option value="0">无（作为一级分类）</option>' + parentOptions
                + '  </select>'
                + '  <span class="form-hint">层级不限，可以一直往下挂；改上级时不能选自己或自己的子分类</span></div>'
                + '<div class="form-grid">'
                + '  <div class="form-row"><label>排序号</label>'
                + '    <input id="cfSort" class="input" type="number" step="1" value="'
                + (isEdit ? (item.sortNo == null ? 0 : item.sortNo) : 0) + '"></div>'
                + '  <div class="form-row"><label>状态</label><select id="cfEnabled" class="select">'
                + '    <option value="1">启用</option><option value="0">停用</option></select></div>'
                + '</div>'
                + '<span class="form-hint">停用前需要先把该分类（含子分类）下的在售商品全部下架</span>';

            UI.Modal.open({
                title: isEdit ? '编辑分类 · ' + (item.pathName || item.name) : '新增分类',
                html,
                buttons: [
                    { label: '取消' },
                    { label: '保存', primary: true, onClick: () => this.submit(item) }
                ],
                mount: () => {
                    document.getElementById('cfParent').value = isEdit ? String(item.parentId || 0) : '0';
                    document.getElementById('cfEnabled').value = isEdit ? String(item.enabled) : '1';
                }
            });
        },

        /** 自己和所有子孙的 id，用于「上级分类」下拉里屏蔽非法选项 */
        selfAndDescendants(id) {
            const byParent = this.buildTree(this.cache);
            const result = new Set();
            const walk = (current) => {
                if (result.has(current)) return;
                result.add(current);
                (byParent.get(current) || []).forEach((c) => walk(c.id));
            };
            walk(id);
            return result;
        },

        async submit(item) {
            const parentId = Number(document.getElementById('cfParent').value);
            const body = {
                name: document.getElementById('cfName').value.trim(),
                parentId: parentId,
                sortNo: Number(document.getElementById('cfSort').value) || 0,
                enabled: Number(document.getElementById('cfEnabled').value)
            };

            if (!body.name) {
                UI.toast('分类名称不能为空', 'error');
                return true;
            }

            try {
                if (item) {
                    await Api.updateCategory(item.id, body);
                } else {
                    await Api.createCategory(body);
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
            const ok = await UI.confirmDialog('删除分类', '分类下还有子分类或商品时无法删除，系统会提示具体原因。', '删除');
            if (!ok) return;
            try {
                await Api.deleteCategory(id);
                UI.toast('已删除', 'success');
                this.load();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        }
    };

    window.Categories = Categories;
})();
