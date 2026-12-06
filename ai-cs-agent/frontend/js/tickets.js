/**
 * 工单中心：统计、筛选、分页、状态流转、新建（含 AI 智能归类）
 */
(function () {
    const Tickets = {
        state: { pageNum: 1, pageSize: 10, status: '', priority: '', assignee: '', keyword: '', total: 0, pages: 0 },
        cache: [],

        /** 指派下拉的选项：在岗客服 + 当前处理人（可能已停用），保留历史归属可读 */
        assignOptions(selectedId, placeholder) {
            const selected = selectedId == null ? '' : String(selectedId);
            const options = ['<option value="">' + (placeholder || '选择客服') + '</option>'];
            let hit = false;
            (Store.staffOptions || []).forEach((s) => {
                if (String(s.id) === selected) hit = true;
                options.push('<option value="' + s.id + '">' + UI.escapeHtml(s.displayName)
                    + '（在办 ' + (s.pendingTickets + s.processingTickets) + '）</option>');
            });
            if (selected && !hit) {
                const off = (Store.staff || []).find((s) => String(s.id) === selected);
                options.push('<option value="' + UI.escapeHtml(selected) + '">'
                    + UI.escapeHtml(off ? off.displayName : '已停用客服') + '（已停用）</option>');
            }
            return options.join('');
        },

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

            // 处理人筛选：空 / 未指派 / 具体客服（值是 cs_staff.id）
            document.getElementById('filterAssignee').addEventListener('change', (e) => {
                this.state.assignee = e.target.value;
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
                if (act === 'assign') this.openAssign(id);
                if (act === 'process') this.changeStatus(id, 'PROCESSING');
                if (act === 'resolve') this.changeStatus(id, 'RESOLVED');
                if (act === 'close') this.changeStatus(id, 'CLOSED');
            });
        },

        fillFilters() {
            document.getElementById('filterStatus').innerHTML = UI.dictOptions('ticketStatus', '全部状态');
            document.getElementById('filterPriority').innerHTML = UI.dictOptions('ticketPriority', '全部优先级');
            this.fillAssigneeFilter();
        },

        /** 处理人下拉：未指派 + 在岗客服；停用客服的历史工单仍可按「全部处理人」查到 */
        fillAssigneeFilter() {
            const select = document.getElementById('filterAssignee');
            if (!select) return;
            const keep = this.state.assignee;
            select.innerHTML = '<option value="">全部处理人</option>'
                + '<option value="none">未指派</option>'
                + (Store.staff || []).map((s) =>
                    '<option value="' + s.id + '">' + UI.escapeHtml(s.displayName)
                    + '（' + (s.pendingTickets + s.processingTickets) + '）</option>').join('');
            // 客服账户被删/停用后重填，保留用户原来选的那个（不存在就回到全部）
            select.value = keep;
            if (select.value !== keep) this.state.assignee = '';
            UI.syncSelects();
        },

        async load() {
            try {
                const unassigned = this.state.assignee === 'none';
                const data = await Api.tickets({
                    pageNum: this.state.pageNum,
                    pageSize: this.state.pageSize,
                    status: this.state.status,
                    priority: this.state.priority,
                    keyword: this.state.keyword,
                    assigneeId: unassigned || !this.state.assignee ? '' : this.state.assignee,
                    unassigned: unassigned ? 'true' : ''
                });
                this.state.total = data.total;
                this.state.pages = data.pages;
                this.cache = data.list || [];
                this.renderTable(this.cache);
                this.renderPager();
                this.loadStats();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        async loadStats() {
            try {
                const s = await Api.ticketStats();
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
                if (t.status !== 'CLOSED') {
                    actions.push('<button class="link-btn" data-act="assign" data-id="' + t.id + '">指派</button>');
                }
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
                    + '<td>' + (t.assignee
                        ? '<span class="assignee-chip">' + UI.escapeHtml(t.assignee) + '</span>'
                        : '<span class="cell-sub">未指派</span>') + '</td>'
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

        /** 从客服账户页跳过来：只看某个客服的工单 */
        filterByAssignee(staffId) {
            this.state.assignee = staffId == null ? '' : String(staffId);
            this.state.pageNum = 1;
            this.fillAssigneeFilter();
            if (window.App) {
                App.go('tickets');
            } else {
                this.load();
            }
        },

        /* ---------------- 行内指派：列表里点「指派」弹小窗 ---------------- */
        openAssign(id) {
            const t = (this.cache || []).find((x) => Number(x.id) === Number(id));
            if (!t) {
                this.openDetail(id);
                return;
            }
            if (t.status === 'CLOSED') {
                UI.toast('已关闭的工单不能指派', 'error');
                return;
            }

            const html = ''
                + '<div class="form-row"><label>指派处理人</label>'
                + '<div class="assign-row"><select id="rowAssignee" class="select">'
                + this.assignOptions(t.assigneeId, '选择客服') + '</select>'
                + '<button class="btn-ghost" id="rowAssignBtn">指派</button></div>'
                + '<span class="form-hint">工单 ' + UI.escapeHtml(t.ticketNo) + ' · 当前 '
                + UI.escapeHtml(t.assignee || '未指派') + '；指派后待处理自动进入处理中</span></div>';

            UI.Modal.open({
                title: '指派工单',
                html,
                buttons: [{ label: '关闭窗口' }],
                mount: () => {
                    const select = document.getElementById('rowAssignee');
                    select.value = t.assigneeId == null ? '' : String(t.assigneeId);
                    UI.syncSelects();
                    document.getElementById('rowAssignBtn').addEventListener('click', async () => {
                        const staffId = select.value;
                        if (!staffId) {
                            UI.toast('请先选择客服', 'error');
                            return;
                        }
                        try {
                            await Api.assignTicket(id, Number(staffId));
                            UI.toast('已指派给 ' + select.options[select.selectedIndex].textContent, 'success');
                            UI.Modal.close();
                            this.load();
                        } catch (e) {
                            UI.toast(e.message, 'error');
                        }
                    });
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
                + '  <input id="tfTitle" class="input" maxlength="120"></div>'
                + '<div class="form-row"><label>问题描述</label>'
                + '  <textarea id="tfContent"></textarea>'
                + '  <div style="display:flex;align-items:center;justify-content:flex-end;gap:10px;margin-top:6px">'
                + '    <button class="btn-ghost" id="tfAnalyze" type="button">✨ AI 智能归类</button>'
                + '  </div>'
                + '</div>'
                + '<div class="form-grid">'
                + '  <div class="form-row"><label>优先级</label><select id="tfPriority" class="select">'
                + UI.dictOptions('ticketPriority') + '</select></div>'
                + '  <div class="form-row"><label>处理人</label><select id="tfAssignee" class="select">'
                + this.assignOptions(null, '暂不指派，进待处理池') + '</select></div>'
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
                UI.toast('已根据描述填好分类、优先级和标题', 'success');
            } catch (e) {
                UI.toast(e.message, 'error');
            } finally {
                btn.disabled = false;
                btn.textContent = '✨ AI 智能归类';
            }
        },

        async submitCreate() {
            const assigneeId = document.getElementById('tfAssignee').value;
            const body = {
                customerId: Number(document.getElementById('tfCustomer').value),
                title: document.getElementById('tfTitle').value.trim(),
                content: document.getElementById('tfContent').value.trim(),
                category: document.getElementById('tfCategory').value,
                priority: document.getElementById('tfPriority').value,
                assigneeId: assigneeId ? Number(assigneeId) : null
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
                    + '<div class="assign-row"><select id="dtAssignee" class="select">'
                    + this.assignOptions(t.assigneeId, '选择客服')
                    + '</select><button class="btn-ghost" id="dtAssignBtn">指派</button></div></div>'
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
                    const select = document.getElementById('dtAssignee');
                    if (select) select.value = t.assigneeId == null ? '' : String(t.assigneeId);
                    UI.syncSelects();
                    const btn = document.getElementById('dtAssignBtn');
                    if (!btn) return;
                    btn.addEventListener('click', async () => {
                        const staffId = select.value;
                        if (!staffId) {
                            UI.toast('请先在下拉里选择客服', 'error');
                            return;
                        }
                        try {
                            await Api.assignTicket(id, Number(staffId));
                            UI.toast('已指派给 ' + select.options[select.selectedIndex].textContent, 'success');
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
