/**
 * 登录日志：登录 / 退出审计（只读）。
 *
 * 与「操作日志」分开成两页：一个回答「登录之后改了什么」，一个回答
 * 「谁在什么时候从哪里登进来、失败了几次、为什么失败」。
 * 写入由后端 AuthController 完成，本页没有新增/删除入口。
 *
 * 筛选维度：动作（登录/退出） / 结果 / 关键词（账号、姓名、IP、失败原因） / 日期范围。
 */
(function () {
    const LoginLog = {
        cache: [],

        state: {
            pageNum: 1,
            pageSize: 20,
            action: '',
            success: '',
            keyword: '',
            from: '',
            to: '',
            total: 0,
            pages: 0
        },

        init() {
            // 选项来自 /api/dicts 的 loginAction，与后端字典编码一致
            document.getElementById('loginAction').innerHTML = UI.dictOptions('loginAction', '全部动作');
            document.getElementById('loginRefreshBtn').addEventListener('click', () => this.load());

            const bind = (id, key) => {
                document.getElementById(id).addEventListener('change', (e) => {
                    this.state[key] = e.target.value;
                    this.state.pageNum = 1;
                    this.load();
                });
            };
            bind('loginAction', 'action');
            bind('loginResult', 'success');
            bind('loginFrom', 'from');
            bind('loginTo', 'to');

            let timer = null;
            document.getElementById('loginKeyword').addEventListener('input', (e) => {
                clearTimeout(timer);
                timer = setTimeout(() => {
                    this.state.keyword = e.target.value.trim();
                    this.state.pageNum = 1;
                    this.load();
                }, 320);
            });

            document.getElementById('loginPager').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-page]');
                if (!btn) return;
                if (btn.dataset.page === 'prev' && this.state.pageNum > 1) this.state.pageNum -= 1;
                if (btn.dataset.page === 'next' && this.state.pageNum < this.state.pages) this.state.pageNum += 1;
                this.load();
            });

            document.getElementById('loginTbody').addEventListener('click', (e) => {
                const tr = e.target.closest('tr[data-id]');
                if (!tr) return;
                const row = this.cache.find((r) => Number(r.id) === Number(tr.dataset.id));
                if (row) this.openDetail(row);
            });
        },

        async load() {
            try {
                const res = await Api.loginLogs(this.state);
                this.cache = res.list || [];
                this.state.total = Number(res.total || 0);
                this.state.pages = Number(res.pages || 0);
                this.renderTable(this.cache);
                document.getElementById('loginTotal').textContent = '共 ' + this.state.total + ' 条';
                this.renderPager();
                this.loadStats();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        async loadStats() {
            try {
                const s = await Api.loginLogStats();
                const cards = [
                    { label: '日志总量', value: s.total, cls: '' },
                    { label: '今日记录', value: s.today, cls: '' },
                    { label: '今日失败', value: s.failedToday, cls: s.failedToday ? 'danger' : '' },
                    { label: '今日登录人数', value: s.loginUsers, cls: 'success' }
                ];
                document.getElementById('loginStatsRow').innerHTML = cards.map((c) =>
                    '<div class="stat-card ' + c.cls + '"><span>' + c.label + '</span><b>' + c.value + '</b></div>'
                ).join('');
            } catch (e) {
                /* 统计是旁路信息，失败不影响列表 */
            }
        },

        renderTable(list) {
            const tbody = document.getElementById('loginTbody');
            if (!list.length) {
                tbody.innerHTML = '<tr><td colspan="7" class="cell-empty">没有符合条件的登录记录</td></tr>';
                return;
            }

            tbody.innerHTML = list.map((row) => {
                const ok = Number(row.success) === 1;
                const who = row.customerName
                    ? '<div class="cell-strong">' + UI.escapeHtml(row.customerName) + '</div>'
                    + '<div class="cell-sub">' + (row.customerLevel ? UI.levelTag(row.customerLevel) : '—') + '</div>'
                    : '<div class="cell-sub">未匹配到账号</div>';

                const reason = ok
                    ? '<span class="cell-sub">—</span>'
                    : '<div>' + UI.escapeHtml(UI.label('loginFailReason', row.reasonCode)) + '</div>'
                    + '<div class="cell-sub">' + UI.escapeHtml(row.reason || '') + '</div>';

                return '<tr data-id="' + row.id + '" title="点击查看详情">'
                    + '<td class="cell-mono">' + UI.fmtTime(row.createdAt) + '</td>'
                    + '<td><div class="cell-mono">' + UI.escapeHtml(row.account || '—') + '</div>' + who + '</td>'
                    + '<td>' + UI.escapeHtml(UI.label('loginAction', row.action)) + '</td>'
                    + '<td><span class="tag ' + (ok ? 'tag-resolved' : 'tag-urgent') + '">'
                    + (ok ? '成功' : '失败') + '</span></td>'
                    + '<td>' + reason + '</td>'
                    + '<td class="cell-mono">' + UI.escapeHtml(row.ip || '—') + '</td>'
                    + '<td class="cell-mono">' + (row.costMs == null ? '—' : row.costMs + ' ms') + '</td>'
                    + '</tr>';
            }).join('');
        },

        renderPager() {
            document.getElementById('loginPager').innerHTML = '共 ' + this.state.total + ' 条 · 第 '
                + this.state.pageNum + ' / ' + Math.max(this.state.pages, 1) + ' 页'
                + '<button class="btn-ghost" data-page="prev"' + (this.state.pageNum <= 1 ? ' disabled' : '') + '>上一页</button>'
                + '<button class="btn-ghost" data-page="next"'
                + (this.state.pageNum >= this.state.pages ? ' disabled' : '') + '>下一页</button>';
        },

        openDetail(row) {
            const ok = Number(row.success) === 1;
            const html = ''
                + '<div class="form-row"><label>动作</label><div>'
                + UI.escapeHtml(UI.label('loginAction', row.action))
                + ' · <span class="tag ' + (ok ? 'tag-resolved' : 'tag-urgent') + '">'
                + (ok ? '成功' : '失败') + '</span></div></div>'
                + '<div class="form-row"><label>输入账号</label><div class="cell-mono">'
                + UI.escapeHtml(row.account || '—') + '</div></div>'
                + '<div class="form-row"><label>匹配用户</label><div>'
                + (row.customerName
                    ? UI.escapeHtml(row.customerName) + (row.customerId ? '（#' + row.customerId + '）' : '')
                    : '未匹配到账号（输入值查无此人）')
                + '</div></div>'
                + '<div class="form-row"><label>登录方式</label><div>'
                + UI.escapeHtml(row.loginType || '—') + '</div></div>'
                + (row.reasonCode
                    ? '<div class="form-row"><label>失败分类</label><div>'
                    + UI.escapeHtml(UI.label('loginFailReason', row.reasonCode)) + '</div></div>'
                    : '')
                + (row.reason
                    ? '<div class="form-row"><label>失败原因</label><div>'
                    + UI.escapeHtml(row.reason) + '</div></div>'
                    : '')
                + '<div class="form-row"><label>来源</label><div class="cell-mono">'
                + UI.escapeHtml((row.ip || '—') + ' · ' + (row.costMs == null ? '—' : row.costMs + ' ms'))
                + '</div></div>'
                + (row.userAgent
                    ? '<div class="form-row"><label>User-Agent</label><div class="cell-sub">'
                    + UI.escapeHtml(row.userAgent) + '</div></div>'
                    : '');

            UI.Modal.open({
                title: '登录详情 · ' + UI.escapeHtml(UI.fmtDateTime(row.createdAt)),
                html,
                buttons: [{ label: '关闭' }]
            });
        }
    };

    window.LoginLog = LoginLog;
})();
