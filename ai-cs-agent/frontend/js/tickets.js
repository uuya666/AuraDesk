/**
 * 工单中心：统计、筛选、分页、状态流转、新建（含 AI 智能归类）
 */
(function () {
    const Tickets = {
        state: { pageNum: 1, pageSize: 10, status: '', priority: '', keyword: '', total: 0, pages: 0 },

        init() {
            document.getElementById('filterStatus').addEventListener('change', (e) => {
                this.state.status = e.target.value;
                this.state.pageNum = 1;
                this.load();
            });
            document.getElementById('filterPriority').addEventListener('change', (e) => {
                this.state.priority = e.target.value;
                this.state.pageNum = 1;
                this.load();
            });

            let timer = null;
            document.getElementById('filterKeyword').addEventListener('input', (e) => {
                clearTimeout(timer);
                timer = setTimeout(() => {
                    this.state.keyword = e.target.value.trim();
                    this.state.pageNum = 1;
                    this.load();
                }, 320);
            });

            document.getElementById('refreshTicketsBtn').addEventListener('click', () => this.load());
            document.getElementById('createTicketBtn').addEventListener('click', () => this.openCreate());

            document.getElementById('ticketTbody').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-act]');
                if (!btn) return;
                const id = Number(btn.dataset.id);
                const act = btn.dataset.act;
                if (act === 'detail') this.openDetail(id);
                if (act === 'process') this.changeStatus(id, 'PROCESSING');
                if (act === 'resolve') this.changeStatus(id, 'RESOLVED');
                if (act === 'close') this.changeStatus(id, 'CLOSED');
            });
        },

        fillFilters() {
            document.getElementById('filterStatus').innerHTML = UI.dictOptions('ticketStatus', '全部状态');
            document.getElementById('filterPriority').innerHTML = UI.dictOptions('ticketPriority', '全部优先级');
        },

        async load() {
            try {
                const data = await Api.tickets({
                    pageNum: this.state.pageNum,
                    pageSize: this.state.pageSize,
                    status: this.state.status,
                    priority: this.state.priority,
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
                const s = await Api.get('/api/tickets/stats');
                this.renderStats(s);
                document.getElementById('navTicketBadge').textContent = s.pending;
            } catch (e) {
                /* 静默失败，不打断主流程 */
            }
        },

        renderStats(s) {
            const cards = [
                { label: '工单总数', value: s.total, cls: '' },
                { label: '待处理', value: s.pending, cls: 'warn' },
                { label: '处理中', value: s.processing, cls: '' },
                { label: '已解决', value: s.resolved, cls: 'success' },
                { label: '紧急未关闭', value: s.urgent, cls: 'danger' }
            ];
            document.getElementById('statsRow').innerHTML = cards.map((c) =>
                '<div class="stat-card ' + c.cls + '"><span>' + c.label + '</span><b>' + c.value + '</b></div>'
            ).join('');
        },

        renderTable(list) {
            const tbody = document.getElementById('ticketTbody');
            if (!list.length) {
                tbody.innerHTML = '<tr><td colspan="9" style="text-align:center;color:#8d95a8;padding:40px">没有符合条件的工单</td></tr>';
                return;
            }

            tbody.innerHTML = list.map((t) => {
                const actions = ['<button class="link-btn" data-act="detail" data-id="' + t.id + '">详情</button>'];
                if (t.status === 'PENDING') {
                    actions.push('<button class="link-btn" data-act="process" data-id="' + t.id + '">开始处理</button>');
                }
                if (t.status === 'PROCESSING') {
                    actions.push('<button class="link-btn" data-act="resolve" data-id="' + t.id + '">标记解决</button>');
                }
                if (t.status !== 'CLOSED') {
                    actions.push('<button class="link-btn muted" data-act="close" data-id="' + t.id + '">关闭</button>');
                }

                return '<tr>'
                    + '<td class="cell-mono">' + UI.escapeHtml(t.ticketNo) + '</td>'
                    + '<td><div class="cell-title cell-strong">' + UI.escapeHtml(t.title) + '</div>'
                    + '<div class="cell-sub">' + UI.escapeHtml(t.aiSummary || t.content || '').slice(0, 40) + '</div></td>'
                    + '<td>' + UI.escapeHtml(t.customerName) + '</td>'
                    + '<td>' + UI.label('ticketCategory', t.category) + '</td>'
                    + '<td>' + UI.priorityTag(t.priority) + '</td>'
                    + '<td>' + UI.statusTag(t.status) + '</td>'
                    + '<td>' + UI.escapeHtml(t.assignee || '未指派') + '</td>'
                    + '<td class="cell-sub">' + UI.fmtDateTime(t.createdAt) + '</td>'
                    + '<td><div class="row-actions">' + actions.join('') + '</div></td>'
                    + '</tr>';
            }).join('');
        },

        renderPager() {
            const pager = document.getElementById('ticketPager');
            pager.innerHTML = '共 ' + this.state.total + ' 条 · 第 ' + this.state.pageNum + ' / ' + Math.max(this.state.pages, 1) + ' 页'
                + '<button class="btn-ghost" id="prevPage"' + (this.state.pageNum <= 1 ? ' disabled' : '') + '>上一页</button>'
                + '<button class="btn-ghost" id="nextPage"' + (this.state.pageNum >= this.state.pages ? ' disabled' : '') + '>下一页</button>';

            const prev = document.getElementById('prevPage');
            const next = document.getElementById('nextPage');
            prev.addEventListener('click', () => {
                if (this.state.pageNum > 1) {
                    this.state.pageNum -= 1;
                    this.load();
                }
            });
            next.addEventListener('click', () => {
                if (this.state.pageNum < this.state.pages) {
                    this.state.pageNum += 1;
                    this.load();
                }
            });
        },

        async changeStatus(id, status) {
            try {
                await Api.updateTicketStatus(id, status);
                UI.toast('状态已更新', 'success');
                this.load();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        /* ---------------- 新建 ---------------- */
        openCreate() {
            const html = ''
                + '<div class="form-grid">'
                + '  <div class="form-row"><label>客户</label><select id="tfCustomer" class="select">'
                + Store.customers.map((c) => '<option value="' + c.id + '">' + c.name + '（' + UI.label('customerLevel', c.level) + '）</option>').join('')
                + '  </select></div>'
                + '  <div class="form-row"><label>分类</label><select id="tfCategory" class="select">'
                + UI.dictOptions('ticketCategory') + '</select></div>'
                + '</div>'
                + '<div class="form-row"><label>标题</label>'
                + '  <input id="tfTitle" class="input" maxlength="120" placeholder="一句话概括客户诉求"></div>'
                + '<div class="form-row"><label>问题描述</label>'
                + '  <textarea id="tfContent" placeholder="粘贴客户原话，尽量包含订单号、已尝试的处理"></textarea>'
                + '  <div style="display:flex;align-items:center;justify-content:space-between;gap:10px;margin-top:6px">'
                + '    <span class="form-hint">写完描述可以让 AI 自动定分类和优先级</span>'
                + '    <button class="btn-ghost" id="tfAnalyze" type="button">✨ AI 智能归类</button>'
                + '  </div>'
                + '</div>'
                + '<div class="form-grid">'
                + '  <div class="form-row"><label>优先级</label><select id="tfPriority" class="select">'
                + UI.dictOptions('ticketPriority') + '</select></div>'
                + '  <div class="form-row"><label>处理人</label>'
                + '  <input id="tfAssignee" class="input" maxlength="50" placeholder="可留空"></div>'
                + '</div>'
                + '<div id="tfAiBox"></div>';

            UI.Modal.open({
                title: '新建工单',
                html,
                buttons: [
                    { label: '取消' },
                    {
                        label: '创建',
                        primary: true,
                        onClick: () => this.submitCreate()
                    }
                ],
                mount: () => {
                    document.getElementById('tfCategory').value = 'OTHER';
                    document.getElementById('tfPriority').value = 'MEDIUM';
                    if (Store.customerId) {
                        document.getElementById('tfCustomer').value = String(Store.customerId);
                    }
                    document.getElementById('tfAnalyze').addEventListener('click', () => this.runAnalyze());
                }
            });
        },

        async runAnalyze() {
            const content = document.getElementById('tfContent').value.trim();
            if (!content) {
                UI.toast('先写点问题描述，AI 才有素材', 'error');
                return;
            }
            const btn = document.getElementById('tfAnalyze');
            btn.disabled = true;
            btn.textContent = '分析中…';
            try {
                const result = await Api.aiAnalyze(content);
                document.getElementById('tfCategory').value = result.category || 'OTHER';
                document.getElementById('tfPriority').value = result.priority || 'MEDIUM';
                if (result.title) document.getElementById('tfTitle').value = result.title;
                document.getElementById('tfAiBox').innerHTML = '<div class="ai-box">'
                    + '<b>AI 归类结果</b>：' + UI.label('ticketCategory', result.category)
                    + ' · ' + UI.label('ticketPriority', result.priority) + '<br>'
                    + '摘要：' + UI.escapeHtml(result.summary || '—') + '</div>';
            } catch (e) {
                UI.toast(e.message, 'error');
            } finally {
                btn.disabled = false;
                btn.textContent = '✨ AI 智能归类';
            }
        },

        async submitCreate() {
            const body = {
                customerId: Number(document.getElementById('tfCustomer').value),
                title: document.getElementById('tfTitle').value.trim(),
                content: document.getElementById('tfContent').value.trim(),
                category: document.getElementById('tfCategory').value,
                priority: document.getElementById('tfPriority').value,
                assignee: document.getElementById('tfAssignee').value.trim() || null
            };

            if (!body.title || !body.content) {
                UI.toast('标题和描述都要填', 'error');
                return true;
            }

            try {
                await Api.createTicket(body);
                UI.toast('工单已创建', 'success');
                this.state.pageNum = 1;
                this.load();
                return false;
            } catch (e) {
                UI.toast(e.message, 'error');
                return true;
            }
        },

        /* ---------------- 详情 ---------------- */
        async openDetail(id) {
            let t;
            try {
                t = await Api.ticket(id);
            } catch (e) {
                UI.toast(e.message, 'error');
                return;
            }

            const html = ''
                + '<dl class="detail-grid">'
                + '  <dt>工单号</dt><dd class="cell-mono">' + UI.escapeHtml(t.ticketNo) + '</dd>'
                + '  <dt>状态</dt><dd>' + UI.statusTag(t.status) + '</dd>'
                + '  <dt>标题</dt><dd>' + UI.escapeHtml(t.title) + '</dd>'
                + '  <dt>客户</dt><dd>' + UI.escapeHtml(t.customerName) + '（ID ' + t.customerId + '）</dd>'
                + '  <dt>分类</dt><dd>' + UI.label('ticketCategory', t.category) + '</dd>'
                + '  <dt>优先级</dt><dd>' + UI.priorityTag(t.priority) + '</dd>'
                + '  <dt>处理人</dt><dd>' + UI.escapeHtml(t.assignee || '未指派') + '</dd>'
                + '  <dt>来源会话</dt><dd class="cell-mono">' + UI.escapeHtml(t.conversationId || '—') + '</dd>'
                + '  <dt>创建时间</dt><dd>' + UI.fmtDateTime(t.createdAt) + '</dd>'
                + '  <dt>关闭时间</dt><dd>' + UI.fmtDateTime(t.closedAt) + '</dd>'
                + '</dl>'
                + '<div class="form-row"><label>问题描述</label>'
                + '  <div class="ai-box" style="white-space:pre-wrap">' + UI.escapeHtml(t.content) + '</div></div>'
                + (t.aiSummary ? '<div class="form-row"><label>AI 摘要</label><div class="ai-box">' + UI.escapeHtml(t.aiSummary) + '</div></div>' : '')
                + (t.status !== 'CLOSED'
                    ? '<div class="form-row"><label>指派处理人</label>'
                    + '<div style="display:flex;gap:8px"><input id="dtAssignee" class="input" style="flex:1" '
                    + 'placeholder="输入姓名" value="' + UI.escapeHtml(t.assignee || '') + '">'
                    + '<button class="btn-ghost" id="dtAssignBtn">指派</button></div></div>'
                    : '');

            const buttons = [{ label: '关闭窗口' }];
            const flow = { PENDING: 'PROCESSING', PROCESSING: 'RESOLVED', RESOLVED: 'CLOSED' };
            if (flow[t.status]) {
                buttons.push({
                    label: '流转为「' + UI.label('ticketStatus', flow[t.status]) + '」',
                    primary: true,
                    onClick: async () => {
                        await this.changeStatus(id, flow[t.status]);
                        return false;
                    }
                });
            }

            UI.Modal.open({
                title: '工单详情',
                html,
                buttons,
                mount: () => {
                    const btn = document.getElementById('dtAssignBtn');
                    if (!btn) return;
                    btn.addEventListener('click', async () => {
                        const name = document.getElementById('dtAssignee').value.trim();
                        if (!name) {
                            UI.toast('输入处理人姓名', 'error');
                            return;
                        }
                        try {
                            await Api.assignTicket(id, name);
                            UI.toast('指派成功', 'success');
                            UI.Modal.close();
                            this.load();
                        } catch (e) {
                            UI.toast(e.message, 'error');
                        }
                    });
                }
            });
        }
    };

    window.Tickets = Tickets;
})();
