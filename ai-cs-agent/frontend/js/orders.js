/**
 * 订单管理：分页列表、统计卡、筛选搜索、详情（含商品明细）、状态流转、物流维护。
 *
 * 状态按钮只做"显示哪几个"，真正的合法性由后端状态机判定（非法流转返回 409）。
 * 这里多写一份映射，是为了不让用户点到必然失败的按钮。
 */
(function () {
    /** 当前状态 → 允许流转到的状态，与后端 enums/OrderStatus.TRANSITIONS 保持一致 */
    const NEXT = {
        PAID: ['SHIPPED', 'REFUNDING'],
        SHIPPED: ['DELIVERED', 'REFUNDING'],
        DELIVERED: ['COMPLETED', 'REFUNDING'],
        COMPLETED: ['REFUNDING'],
        REFUNDING: ['COMPLETED']
    };

    /** 按钮文案：用动词而不是状态名，"发货"比"已发货"更像一个动作 */
    const ACTION_TEXT = {
        SHIPPED: '发货',
        DELIVERED: '签收',
        COMPLETED: '完成',
        REFUNDING: '退款'
    };

    const Orders = {
        state: { pageNum: 1, pageSize: 10, status: '', customerId: '', keyword: '', total: 0, pages: 0 },

        init() {
            document.getElementById('orderStatusFilter').addEventListener('change', (e) => {
                this.state.status = e.target.value;
                this.state.pageNum = 1;
                this.load();
            });
            document.getElementById('orderCustomerFilter').addEventListener('change', (e) => {
                this.state.customerId = e.target.value;
                this.state.pageNum = 1;
                this.load();
            });

            let timer = null;
            document.getElementById('orderKeyword').addEventListener('input', (e) => {
                clearTimeout(timer);
                timer = setTimeout(() => {
                    this.state.keyword = e.target.value.trim();
                    this.state.pageNum = 1;
                    this.load();
                }, 320);
            });

            document.getElementById('refreshOrdersBtn').addEventListener('click', () => this.load());

            // 行内按钮统一事件委托，避免每行绑一堆监听
            document.getElementById('orderTbody').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-act]');
                if (!btn) return;
                const orderNo = btn.dataset.no;
                const act = btn.dataset.act;
                if (act === 'detail') this.openDetail(orderNo);
                if (act === 'logistics') this.openLogistics(orderNo);
                if (act === 'status') this.changeStatus(orderNo, btn.dataset.status);
            });

            // 分页按钮用 data-page + 委托，不复用 tickets.js 的全局 id（多页面会互相覆盖）
            document.getElementById('orderPager').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-page]');
                if (!btn || btn.disabled) return;
                if (btn.dataset.page === 'prev' && this.state.pageNum > 1) this.state.pageNum -= 1;
                if (btn.dataset.page === 'next' && this.state.pageNum < this.state.pages) this.state.pageNum += 1;
                this.load();
            });
        },

        fillFilters() {
            document.getElementById('orderStatusFilter').innerHTML = UI.dictOptions('orderStatus', '全部状态');
            const select = document.getElementById('orderCustomerFilter');
            select.innerHTML = '<option value="">全部客户</option>'
                + (Store.customers || []).map((c) =>
                    '<option value="' + c.id + '">' + UI.escapeHtml(c.name) + '</option>').join('');
        },

        customerName(customerId) {
            const hit = (Store.customers || []).find((c) => Number(c.id) === Number(customerId));
            return hit ? hit.name : ('客户 ' + customerId);
        },

        async load() {
            try {
                const data = await Api.ordersPage({
                    pageNum: this.state.pageNum,
                    pageSize: this.state.pageSize,
                    customerId: this.state.customerId,
                    status: this.state.status,
                    keyword: this.state.keyword
                });
                this.state.total = data.total;
                this.state.pages = data.pages;
                this.renderTable(data.list || []);
                this.renderPager();
                this.loadStats();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        async loadStats() {
            try {
                this.renderStats(await Api.orderStats());
            } catch (e) {
                /* 统计是旁路信息，失败不打断列表 */
            }
        },

        renderStats(s) {
            const cards = [
                { label: '订单总数', value: s.total, cls: '' },
                { label: '待发货', value: s.paid, cls: 'warn' },
                { label: '已发货', value: s.shipped, cls: '' },
                { label: '已签收', value: s.delivered, cls: 'success' },
                { label: '已完成', value: s.completed, cls: 'success' },
                { label: '退款中', value: s.refunding, cls: 'danger' }
            ];
            document.getElementById('orderStatsRow').innerHTML = cards.map((c) =>
                '<div class="stat-card ' + c.cls + '"><span>' + c.label + '</span><b>' + c.value + '</b></div>'
            ).join('');
        },

        renderTable(list) {
            const tbody = document.getElementById('orderTbody');
            if (!list.length) {
                tbody.innerHTML = '<tr><td colspan="8" style="text-align:center;color:#8d95a8;padding:40px">没有符合条件的订单</td></tr>';
                return;
            }

            tbody.innerHTML = list.map((o) => {
                const actions = ['<button class="link-btn" data-act="detail" data-no="' + UI.escapeHtml(o.orderNo) + '">详情</button>'];
                const forward = (NEXT[o.status] || [])[0];
                if (forward) {
                    actions.push('<button class="link-btn" data-act="status" data-status="' + forward
                        + '" data-no="' + UI.escapeHtml(o.orderNo) + '">' + ACTION_TEXT[forward] + '</button>');
                }
                actions.push('<button class="link-btn muted" data-act="logistics" data-no="'
                    + UI.escapeHtml(o.orderNo) + '">物流</button>');

                const qty = o.totalQuantity > 1 ? '<div class="cell-sub">共 ' + o.totalQuantity + ' 件</div>' : '';
                const logistics = o.trackingNo
                    ? UI.escapeHtml(o.logisticsCompany || '—')
                    + '<div class="cell-sub cell-mono">' + UI.escapeHtml(o.trackingNo) + '</div>'
                    : UI.logisticsStatusTag(o.logisticsStatus);

                return '<tr>'
                    + '<td class="cell-mono">' + UI.escapeHtml(o.orderNo) + '</td>'
                    + '<td><div class="cell-title cell-strong">' + UI.escapeHtml(o.productName) + '</div>' + qty + '</td>'
                    + '<td>' + UI.escapeHtml(this.customerName(o.customerId)) + '</td>'
                    + '<td class="cell-mono">' + UI.money(o.amount) + '</td>'
                    + '<td>' + UI.orderStatusTag(o.status) + '</td>'
                    + '<td>' + logistics + '</td>'
                    + '<td class="cell-sub">' + UI.fmtDateTime(o.createdAt) + '</td>'
                    + '<td><div class="row-actions">' + actions.join('') + '</div></td>'
                    + '</tr>';
            }, this).join('');
        },

        renderPager() {
            const pager = document.getElementById('orderPager');
            pager.innerHTML = '共 ' + this.state.total + ' 条 · 第 ' + this.state.pageNum
                + ' / ' + Math.max(this.state.pages, 1) + ' 页'
                + '<button class="btn-ghost" data-page="prev"' + (this.state.pageNum <= 1 ? ' disabled' : '') + '>上一页</button>'
                + '<button class="btn-ghost" data-page="next"' + (this.state.pageNum >= this.state.pages ? ' disabled' : '') + '>下一页</button>';
        },

        /* ---------------- 详情（含明细） ---------------- */
        async openDetail(orderNo) {
            let o;
            try {
                o = await Api.orderDetail(orderNo);
            } catch (e) {
                UI.toast(e.message, 'error');
                return;
            }

            const items = o.items || [];
            const itemRows = items.length
                ? items.map((it) =>
                    '<tr>'
                    + '<td><div class="cell-title">' + UI.escapeHtml(it.productName) + '</div>'
                    + '<div class="cell-sub cell-mono">商品 #' + it.productId + '</div></td>'
                    + '<td class="cell-mono">' + UI.money(it.price) + '</td>'
                    + '<td class="cell-mono">×' + it.quantity + '</td>'
                    + '<td class="cell-mono">' + UI.money(it.subtotal) + '</td>'
                    + '</tr>').join('')
                : '<tr><td colspan="4" style="text-align:center;color:#8d95a8;padding:20px">这笔订单没有明细记录</td></tr>';

            const itemsTotal = items.reduce((sum, it) => sum + Number(it.subtotal || 0), 0);
            const diff = Math.abs(itemsTotal - Number(o.amount || 0)) > 0.001;
            const totalHint = diff
                ? '<div class="form-hint" style="text-align:right">订单实付 ' + UI.money(o.amount) + '，与明细合计的差异来自运费或优惠</div>'
                : '';

            const html = ''
                + '<dl class="detail-grid">'
                + '  <dt>订单号</dt><dd class="cell-mono">' + UI.escapeHtml(o.orderNo) + '</dd>'
                + '  <dt>状态</dt><dd>' + UI.orderStatusTag(o.status) + '</dd>'
                + '  <dt>客户</dt><dd>' + UI.escapeHtml(this.customerName(o.customerId)) + '（ID ' + o.customerId + '）</dd>'
                + '  <dt>金额</dt><dd class="cell-mono">' + UI.money(o.amount) + '</dd>'
                + '  <dt>支付时间</dt><dd>' + UI.fmtDateTime(o.payTime) + '</dd>'
                + '  <dt>下单时间</dt><dd>' + UI.fmtDateTime(o.createdAt) + '</dd>'
                + '  <dt>快递</dt><dd>' + UI.escapeHtml(o.logisticsCompany || '—') + '</dd>'
                + '  <dt>运单号</dt><dd class="cell-mono">' + UI.escapeHtml(o.trackingNo || '—') + '</dd>'
                + '  <dt>物流状态</dt><dd>' + UI.logisticsStatusTag(o.logisticsStatus) + '</dd>'
                + '  <dt>最新轨迹</dt><dd>' + UI.escapeHtml(o.logisticsInfo || '—') + '</dd>'
                + '</dl>'
                + '<div class="form-row"><label>商品明细（' + (o.totalQuantity || 0) + ' 件）</label>'
                + '  <div class="table-wrap"><table class="table"><thead><tr>'
                + '    <th>商品</th><th style="width:96px">单价</th><th style="width:64px">数量</th><th style="width:96px">小计</th>'
                + '  </tr></thead><tbody>' + itemRows + '</tbody></table></div>'
                + totalHint
                + '</div>';

            const buttons = [{ label: '关闭窗口' }];
            buttons.push({
                label: '编辑物流',
                onClick: () => {
                    this.openLogistics(orderNo);
                    return false;
                }
            });
            (NEXT[o.status] || []).forEach((target) => {
                buttons.push({
                    label: '流转为「' + UI.label('orderStatus', target) + '」',
                    primary: target !== 'REFUNDING',
                    onClick: async () => {
                        await this.changeStatus(orderNo, target);
                        return false;
                    }
                });
            });

            UI.Modal.open({ title: '订单详情', html, buttons });
        },

        /* ---------------- 物流编辑 ---------------- */
        openLogistics(orderNo, preloaded) {
            const fill = (o) => {
                const html = ''
                    + '<div class="form-grid">'
                    + '  <div class="form-row"><label>快递公司</label>'
                    + '    <input id="olfCompany" class="input" maxlength="50" placeholder="例如 顺丰速运" value="'
                    + UI.escapeHtml(o.logisticsCompany || '') + '"></div>'
                    + '  <div class="form-row"><label>运单号</label>'
                    + '    <input id="olfTracking" class="input" maxlength="50" placeholder="发货前必须填写" value="'
                    + UI.escapeHtml(o.trackingNo || '') + '"></div>'
                    + '</div>'
                    + '<div class="form-grid">'
                    + '  <div class="form-row"><label>物流状态</label>'
                    + '    <select id="olfStatus" class="select">' + UI.dictOptions('logisticsStatus') + '</select></div>'
                    + '  <div class="form-row"><label>订单状态</label>'
                    + '    <input class="input" value="' + UI.escapeHtml(UI.label('orderStatus', o.status)) + '" disabled></div>'
                    + '</div>'
                    + '<div class="form-row"><label>最新轨迹</label>'
                    + '  <textarea id="olfInfo" maxlength="255" placeholder="例如 快件已到达【杭州转运中心】" style="min-height:90px">'
                    + UI.escapeHtml(o.logisticsInfo || '') + '</textarea>'
                    + '  <span class="form-hint">这里写的内容 AI 会原样转述给客户，写清楚一点</span></div>';

                UI.Modal.open({
                    title: '物流信息 · ' + orderNo,
                    html,
                    buttons: [
                        { label: '取消' },
                        { label: '保存', primary: true, onClick: () => this.submitLogistics(orderNo) }
                    ],
                    mount: () => {
                        document.getElementById('olfStatus').value = o.logisticsStatus || 'PENDING';
                    }
                });
            };

            if (preloaded) {
                fill(preloaded);
                return;
            }
            Api.orderDetail(orderNo).then(fill).catch((e) => UI.toast(e.message, 'error'));
        },

        async submitLogistics(orderNo) {
            const body = {
                logisticsCompany: document.getElementById('olfCompany').value.trim(),
                trackingNo: document.getElementById('olfTracking').value.trim(),
                logisticsStatus: document.getElementById('olfStatus').value,
                logisticsInfo: document.getElementById('olfInfo').value.trim()
            };

            if (!body.logisticsCompany || !body.trackingNo) {
                UI.toast('快递公司和运单号都要填，否则客户查不到物流', 'error');
                return true;
            }

            try {
                await Api.updateOrderLogistics(orderNo, body);
                UI.toast('物流信息已保存', 'success');
                this.load();
                return false;
            } catch (e) {
                UI.toast(e.message, 'error');
                return true;
            }
        },

        async changeStatus(orderNo, status) {
            try {
                await Api.updateOrderStatus(orderNo, status);
                UI.toast('订单已流转为「' + UI.label('orderStatus', status) + '」', 'success');
                this.load();
                return false;
            } catch (e) {
                UI.toast(e.message, 'error');
                return true;
            }
        }
    };

    window.Orders = Orders;
})();
