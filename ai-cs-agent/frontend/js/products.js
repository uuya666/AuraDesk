/**
 * 商品管理：分页列表、分类/状态筛选、增删改、上下架。
 *
 * 删除前不做前端判断 —— 商品被订单引用时后端返回 409，这里只负责把原因原样弹给用户。
 */
(function () {
    const Products = {
        state: { pageNum: 1, pageSize: 10, categoryId: '', status: '', keyword: '', total: 0, pages: 0 },
        /** 分类缓存：列表筛选和表单下拉都用它，避免每次开弹窗都重新请求 */
        categories: [],

        init() {
            document.getElementById('productCategoryFilter').addEventListener('change', (e) => {
                this.state.categoryId = e.target.value;
                this.state.pageNum = 1;
                this.load();
            });
            document.getElementById('productStatusFilter').addEventListener('change', (e) => {
                this.state.status = e.target.value;
                this.state.pageNum = 1;
                this.load();
            });

            let timer = null;
            document.getElementById('productKeyword').addEventListener('input', (e) => {
                clearTimeout(timer);
                timer = setTimeout(() => {
                    this.state.keyword = e.target.value.trim();
                    this.state.pageNum = 1;
                    this.load();
                }, 320);
            });

            document.getElementById('refreshProductsBtn').addEventListener('click', () => this.load());
            document.getElementById('createProductBtn').addEventListener('click', () => this.openForm(null));

            document.getElementById('productTbody').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-act]');
                if (!btn) return;
                const id = Number(btn.dataset.id);
                const act = btn.dataset.act;
                const item = this.cache.find((p) => p.id === id);
                if (act === 'edit') this.openForm(item);
                if (act === 'toggle') this.toggleStatus(item);
                if (act === 'delete') this.remove(id);
            });

            document.getElementById('productPager').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-page]');
                if (!btn || btn.disabled) return;
                if (btn.dataset.page === 'prev' && this.state.pageNum > 1) this.state.pageNum -= 1;
                if (btn.dataset.page === 'next' && this.state.pageNum < this.state.pages) this.state.pageNum += 1;
                this.load();
            });
        },

        async loadCategories() {
            try {
                this.categories = await Api.productCategories({});
            } catch (e) {
                this.categories = [];
            }
            return this.categories;
        },

        /**
         * 分类下拉的选项：带 data-depth / data-parent / data-path 交给自绘下拉渲染成级联菜单。
         * 菜单里第一列只显示一级分类，鼠标移上去从右侧展开子分类，不再用「　　└」把三级全铺开。
         */
        categoryOptions(list) {
            return list.map((c) => {
                // 后端一级分类的 parentId 是 0，出参统一成空串，前端拼树时按「没有上级」处理
                const parent = c.parentId == null || Number(c.parentId) <= 0 ? '' : c.parentId;
                return '<option value="' + c.id + '"'
                    + ' data-depth="' + (Number(c.depth) || 1) + '"'
                    + ' data-parent="' + parent + '"'
                    + ' data-path="' + UI.escapeHtml(c.pathName || c.name) + '">'
                    + UI.escapeHtml(c.name) + '</option>';
            }).join('');
        },

        /**
         * 筛选栏同样用级联：选中一级分类等于看它整棵子树，选到二级就只看那一个分支
         * —— 后端本来就是按 categoryId 及其子孙商品筛选的。
         */
        async fillFilters() {
            const list = await this.loadCategories();
            document.getElementById('productCategoryFilter').innerHTML =
                '<option value="">全部分类</option>' + this.categoryOptions(list);
            document.getElementById('productStatusFilter').innerHTML = UI.dictOptions('productStatus', '全部状态');
        },

        async load() {
            try {
                const data = await Api.products({
                    pageNum: this.state.pageNum,
                    pageSize: this.state.pageSize,
                    categoryId: this.state.categoryId,
                    status: this.state.status,
                    keyword: this.state.keyword
                });
                this.state.total = data.total;
                this.state.pages = data.pages;
                this.cache = data.list || [];
                this.renderTable(this.cache);
                this.renderPager();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        renderTable(list) {
            const tbody = document.getElementById('productTbody');
            if (!list.length) {
                tbody.innerHTML = '<tr><td colspan="8" style="text-align:center;color:#8d95a8;padding:40px">没有符合条件的商品</td></tr>';
                return;
            }

            tbody.innerHTML = list.map((p) => {
                const toggleLabel = p.status === 'ON_SALE' ? '下架' : '上架';
                const actions = [
                    '<button class="link-btn" data-act="edit" data-id="' + p.id + '">编辑</button>',
                    '<button class="link-btn" data-act="toggle" data-id="' + p.id + '">' + toggleLabel + '</button>',
                    '<button class="link-btn muted" data-act="delete" data-id="' + p.id + '">删除</button>'
                ];

                return '<tr>'
                    + '<td class="cell-mono">' + UI.escapeHtml(p.productNo) + '</td>'
                    + '<td><div class="cell-title cell-strong">' + UI.escapeHtml(p.name) + '</div>'
                    + '<div class="cell-sub">' + UI.escapeHtml((p.description || '').slice(0, 36)) + '</div></td>'
                    + this.renderCategoryCell(p)
                    + '<td class="cell-mono">' + UI.money(p.price) + '</td>'
                    + '<td class="cell-mono">' + p.stock + ' ' + UI.escapeHtml(p.unit || '') + '</td>'
                    + '<td>' + UI.productStatusTag(p.status) + '</td>'
                    + '<td class="cell-sub">' + UI.fmtDateTime(p.updatedAt) + '</td>'
                    + '<td><div class="row-actions">' + actions.join('') + '</div></td>'
                    + '</tr>';
            }).join('');
        },

        /** 分类列：叶子名称 + 全路径，挂三级分类时也能看出它属于哪个一级分类 */
        renderCategoryCell(product) {
            const name = product.categoryName || '—';
            const path = product.categoryPath || name;
            const sub = path && path !== name ? '<div class="cell-sub">' + UI.escapeHtml(path) + '</div>' : '';
            return '<td><div class="cell-title">' + UI.escapeHtml(name) + '</div>' + sub + '</td>';
        },

        renderPager() {
            const pager = document.getElementById('productPager');
            pager.innerHTML = '共 ' + this.state.total + ' 条 · 第 ' + this.state.pageNum
                + ' / ' + Math.max(this.state.pages, 1) + ' 页'
                + '<button class="btn-ghost" data-page="prev"' + (this.state.pageNum <= 1 ? ' disabled' : '') + '>上一页</button>'
                + '<button class="btn-ghost" data-page="next"' + (this.state.pageNum >= this.state.pages ? ' disabled' : '') + '>下一页</button>';
        },

        /* ---------------- 新增 / 编辑 ---------------- */
        async openForm(item) {
            const isEdit = !!item;
            if (!this.categories.length) {
                await this.loadCategories();
            }

            // 只让选启用的分类：挂在停用分类下，商品上架时会被后端拒绝
            const categoryOptions = this.categoryOptions(
                this.categories.filter((c) => Number(c.enabled) === 1)
            );

            const html = ''
                + '<div class="form-row"><label>商品名称</label>'
                + '  <input id="pfName" class="input" maxlength="120" placeholder="例如 智能咖啡机 Pro K3" value="'
                + UI.escapeHtml(isEdit ? item.name : '') + '"></div>'
                + '<div class="form-grid">'
                + '  <div class="form-row"><label>所属分类</label><select id="pfCategory" class="select">'
                + categoryOptions + '</select></div>'
                + '  <div class="form-row"><label>计量单位</label>'
                + '    <input id="pfUnit" class="input" maxlength="10" placeholder="件 / 台 / 只" value="'
                + UI.escapeHtml(isEdit ? (item.unit || '件') : '件') + '"></div>'
                + '</div>'
                + '<div class="form-grid">'
                + '  <div class="form-row"><label>售价（元）</label>'
                + '    <input id="pfPrice" class="input" type="number" min="0" step="0.01" value="'
                + (isEdit ? item.price : '') + '"></div>'
                + '  <div class="form-row"><label>库存</label>'
                + '    <input id="pfStock" class="input" type="number" min="0" step="1" value="'
                + (isEdit ? item.stock : 0) + '"></div>'
                + '</div>'
                + '<div class="form-row"><label>状态</label><select id="pfStatus" class="select">'
                + UI.dictOptions('productStatus') + '</select></div>'
                + '<div class="form-row"><label>商品描述</label>'
                + '  <textarea id="pfDesc" maxlength="500" style="min-height:90px" placeholder="卖点、规格，客服回答商品问题时也会参考">'
                + UI.escapeHtml(isEdit ? (item.description || '') : '') + '</textarea></div>';

            UI.Modal.open({
                title: isEdit ? '编辑商品 · ' + item.productNo : '新增商品',
                html,
                buttons: [
                    { label: '取消' },
                    { label: '保存', primary: true, onClick: () => this.submit(item) }
                ],
                mount: () => {
                    if (isEdit && item.categoryId) {
                        document.getElementById('pfCategory').value = String(item.categoryId);
                    }
                    document.getElementById('pfStatus').value = isEdit ? item.status : 'ON_SALE';
                    // 值是用代码直接赋的，触发不到 change，手动把自绘下拉的文案同步过来
                    UI.syncSelects();
                }
            });
        },

        async submit(item) {
            const body = {
                name: document.getElementById('pfName').value.trim(),
                categoryId: Number(document.getElementById('pfCategory').value),
                price: Number(document.getElementById('pfPrice').value),
                stock: Number(document.getElementById('pfStock').value),
                unit: document.getElementById('pfUnit').value.trim() || '件',
                status: document.getElementById('pfStatus').value,
                description: document.getElementById('pfDesc').value.trim()
            };

            if (!body.name) {
                UI.toast('商品名称不能为空', 'error');
                return true;
            }
            if (!body.categoryId) {
                UI.toast('请先选择分类（没有可选分类就去「商品分类」页新建一个）', 'error');
                return true;
            }
            if (!(body.price >= 0) || document.getElementById('pfPrice').value === '') {
                UI.toast('售价要填一个不小于 0 的数字', 'error');
                return true;
            }
            if (!(body.stock >= 0)) {
                UI.toast('库存不能为负数', 'error');
                return true;
            }

            try {
                if (item) {
                    await Api.updateProduct(item.id, body);
                } else {
                    await Api.createProduct(body);
                }
                UI.toast('已保存', 'success');
                this.load();
                return false;
            } catch (e) {
                UI.toast(e.message, 'error');
                return true;
            }
        },

        async toggleStatus(item) {
            if (!item) return;
            const target = item.status === 'ON_SALE' ? 'OFF_SHELF' : 'ON_SALE';
            try {
                await Api.updateProductStatus(item.id, target);
                UI.toast(target === 'ON_SALE' ? '已上架' : '已下架', 'success');
                this.load();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        async remove(id) {
            const ok = await UI.confirmDialog('删除商品', '删除后无法恢复。如果这个商品出现在历史订单里，系统会拒绝删除并建议改为下架。', '删除');
            if (!ok) return;
            try {
                await Api.deleteProduct(id);
                UI.toast('已删除', 'success');
                this.load();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        }
    };

    window.Products = Products;
})();
