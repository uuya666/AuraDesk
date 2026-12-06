/**
 * 操作日志：客服操作监控列表（只读）。
 *
 * 数据由后端 OpLogAspect 在业务方法执行时自动写入，本页没有新增/编辑/删除入口——
 * 审计记录不该由业务端抹掉，所以接口层也不提供写接口。
 *
 * 筛选维度：模块 / 动作 / 结果 / 日期范围 / 关键词（操作人、参数摘要、路径、IP）。
 * 列表点一行看完整参数与失败原因，用于回答「这张单调成什么了、为什么失败」。
 */
(function () {
    const OpLog = {
        cache: [],

        state: {
            pageNum: 1,
            pageSize: 20,
            module: '',
            action: '',
            success: '',
            keyword: '',
            from: '',
            to: '',
            total: 0,
            pages: 0
        },

        init() {
            // 选项来自 /api/dicts 的 opLogModule / opLogAction，与后端注解里写的编码一致
            document.getElementById('oplogModule').innerHTML = UI.dictOptions('opLogModule', '全部模块');
            document.getElementById('oplogAction').innerHTML = UI.dictOptions('opLogAction', '全部动作');

            document.getElementById('oplogRefreshBtn').addEventListener('click', () => this.load());

            const bind = (id, key) => {
                document.getElementById(id).addEventListener('change', (e) => {
                    this.state[key] = e.target.value;
                    this.state.pageNum = 1;
                    this.load();
                });
            };
            bind('oplogModule', 'module');
            bind('oplogAction', 'action');
            bind('oplogResult', 'success');
            bind('oplogFrom', 'from');
            bind('oplogTo', 'to');

            let timer = null;
            document.getElementById('oplogKeyword').addEventListener('input', (e) => {
                clearTimeout(timer);
                timer = setTimeout(() => {
                    this.state.keyword = e.target.value.trim();
                    this.state.pageNum = 1;
                    this.load();
                }, 320);
            });

            document.getElementById('oplogPager').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-page]');
                if (!btn) return;
                if (btn.dataset.page === 'prev' && this.state.pageNum > 1) this.state.pageNum -= 1;
                if (btn.dataset.page === 'next' && this.state.pageNum < this.state.pages) this.state.pageNum += 1;
                this.load();
            });

            document.getElementById('oplogTbody').addEventListener('click', (e) => {
                const tr = e.target.closest('tr[data-id]');
                if (!tr) return;
                const row = this.cache.find((r) => Number(r.id) === Number(tr.dataset.id));
                if (row) this.openDetail(row);
            });
        },

        async load() {
            try {
                const res = await Api.operationLogs(this.state);
                this.cache = res.list || [];
                this.state.total = Number(res.total || 0);
                this.state.pages = Number(res.pages || 0);
                this.renderTable(this.cache);
                document.getElementById('oplogTotal').textContent = '共 ' + this.state.total + ' 条';
                this.renderPager();
                this.loadStats();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        async loadStats() {
            try {
                const s = await Api.operationLogStats();
                const cards = [
                    { label: '日志总量', value: s.total, cls: '' },
                    { label: '今日操作', value: s.today, cls: 'success' },
                    { label: '失败记录', value: s.failed, cls: s.failed ? 'danger' : '' },
                    { label: '今日操作人', value: s.operators, cls: '' }
                ];
                document.getElementById('oplogStatsRow').innerHTML = cards.map((c) =>
                    '<div class="stat-card ' + c.cls + '"><span>' + c.label + '</span><b>' + c.value + '</b></div>'
                ).join('');
            } catch (e) {
                /* 统计是旁路信息，失败不影响列表 */
            }
        },

        renderTable(list) {
            const tbody = document.getElementById('oplogTbody');
            if (!list.length) {
                tbody.innerHTML = '<tr><td colspan="7" class="cell-empty">没有符合条件的操作记录</td></tr>';
                return;
            }

            tbody.innerHTML = list.map((row) => {
                const ok = Number(row.success) === 1;
                const operator = row.operatorName
                    ? '<div class="cell-strong">' + UI.escapeHtml(row.operatorName) + '</div>'
                    + '<div class="cell-sub">' + (row.operatorLevel ? UI.levelTag(row.operatorLevel) : '—') + '</div>'
                    : '<span class="cell-sub">未登录 / 系统</span>';

                const summary = this.summary(row);
                const full = String(row.detail || row.errorMsg || '');
                const shown = summary.length > 70 ? summary.slice(0, 70) + '…' : summary;

                return '<tr data-id="' + row.id + '" title="点击查看完整参数">'
                    + '<td class="cell-mono">' + UI.fmtTime(row.createdAt) + '</td>'
                    + '<td>' + operator + '</td>'
                    + '<td>' + UI.escapeHtml(UI.label('opLogModule', row.module))
                    + '<span class="cell-sub"> · ' + UI.escapeHtml(UI.label('opLogAction', row.action)) + '</span></td>'
                    + '<td><span class="cell-sub">' + UI.escapeHtml(row.httpMethod || '') + ' '
                    + UI.escapeHtml(row.uri || '') + '</span>'
                    + '<div class="cell-sub"' + (full ? ' title="' + UI.escapeHtml(full) + '"' : '') + '>'
                    + UI.escapeHtml(shown) + '</div></td>'
                    + '<td><span class="tag ' + (ok ? 'tag-resolved' : 'tag-urgent') + '">'
                    + (ok ? '成功' : '失败') + '</span></td>'
                    + '<td class="cell-mono">' + (row.costMs == null ? '—' : row.costMs + ' ms') + '</td>'
                    + '<td class="cell-mono">' + UI.escapeHtml(row.ip || '—') + '</td>'
                    + '</tr>';
            }).join('');
        },

        renderPager() {
            document.getElementById('oplogPager').innerHTML = '共 ' + this.state.total + ' 条 · 第 '
                + this.state.pageNum + ' / ' + Math.max(this.state.pages, 1) + ' 页'
                + '<button class="btn-ghost" data-page="prev"' + (this.state.pageNum <= 1 ? ' disabled' : '') + '>上一页</button>'
                + '<button class="btn-ghost" data-page="next"'
                + (this.state.pageNum >= this.state.pages ? ' disabled' : '') + '>下一页</button>';
        },

        /** 详情列摘要：失败先看原因，成功才展示参数（参数是 JSON，拍平成 k=v 更好扫） */
        summary(row) {
            if (Number(row.success) !== 1) {
                return row.errorMsg || '执行失败（无错误信息）';
            }
            const raw = row.detail || '';
            if (!raw) {
                return row.uri || '—';
            }
            try {
                return this.flatten(JSON.parse(raw), 0);
            } catch (e) {
                return raw;
            }
        },

        /** 拍平：只展开两层，再深就直接给 JSON 片段，避免表格里出现一屏花括号 */
        flatten(value, depth) {
            if (value == null) return '—';
            if (typeof value !== 'object') return String(value);
            if (depth >= 2) return JSON.stringify(value);
            if (Array.isArray(value)) return value.map((v) => this.flatten(v, depth + 1)).join(', ');
            return Object.keys(value).map((k) => k + '=' + this.flatten(value[k], depth + 1)).join(', ');
        },

        openDetail(row) {
            const pretty = (() => {
                if (!row.detail) return '（本次操作没有记录参数）';
                try {
                    return JSON.stringify(JSON.parse(row.detail), null, 2);
                } catch (e) {
                    return row.detail;
                }
            })();

            const html = ''
                + '<div class="form-row"><label>操作</label>'
                + '<div>' + UI.escapeHtml(UI.label('opLogModule', row.module)) + ' · '
                + UI.escapeHtml(UI.label('opLogAction', row.action)) + '</div></div>'
                + '<div class="form-row"><label>请求</label><div class="cell-mono">'
                + UI.escapeHtml((row.httpMethod || '') + ' ' + (row.uri || '')) + '</div></div>'
                + '<div class="form-row"><label>操作人</label><div>'
                + UI.escapeHtml(row.operatorName || '未登录 / 系统')
                + (row.operatorId ? '（#' + row.operatorId + '）' : '') + '</div></div>'
                + '<div class="form-row"><label>来源</label><div class="cell-mono">'
                + UI.escapeHtml((row.ip || '—') + ' · ' + (row.costMs == null ? '—' : row.costMs + ' ms')) + '</div></div>'
                + (row.errorMsg
                    ? '<div class="form-row"><label>失败原因</label><div>' + UI.escapeHtml(row.errorMsg) + '</div></div>'
                    : '')
                + '<div class="form-row"><label>参数</label><pre style="white-space:pre-wrap;word-break:break-all;'
                + 'margin:0;font-size:12px">' + UI.escapeHtml(pretty) + '</pre></div>'
                + (row.userAgent
                    ? '<div class="form-row"><label>User-Agent</label><div class="cell-sub">'
                    + UI.escapeHtml(row.userAgent) + '</div></div>'
                    : '');

            UI.Modal.open({
                title: '操作详情 · ' + UI.escapeHtml(UI.fmtDateTime(row.createdAt)),
                html,
                buttons: [{ label: '关闭' }]
            });
        }
    };

    window.OpLog = OpLog;
})();
