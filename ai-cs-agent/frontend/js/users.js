/**
 * 用户管理：分页列表、等级/状态筛选、统计卡、增删改、启停用。
 *
 * 删除的拦截逻辑在后端（有订单/会话/工单就 409），这里只把原因原样弹给用户。
 */
(function () {
    /**
     * 手机号逐项校验，返回具体问题；合规返回 null。
     * 与登录 / 注册页同一套规则，省得同一个字段在两处给出不同结论。
     */
    function phoneProblem(raw) {
        const value = (raw || '').trim();
        if (!value) return '请填写手机号';
        if (/[^\d]/.test(value)) return '手机号只能包含数字，请去掉空格、字母或符号';
        if (value.length !== 11) return '手机号应为 11 位数字，当前输入了 ' + value.length + ' 位';
        if (value.charAt(0) !== '1') return '手机号应以 1 开头（大陆手机号不带区号）';
        if (!/[3-9]/.test(value.charAt(1))) return '手机号第二位应为 3~9，请检查号码是否正确';
        return null;
    }

    /** 账号（选填）逐项校验，返回具体问题；空值视为不填，合规返回 null */
    function accountProblem(raw) {
        const value = (raw || '').trim();
        if (!value) return null;
        if (!/^[A-Za-z]/.test(value)) return '账号需以字母开头';
        if (value.length < 4) return '账号至少 4 位，当前 ' + value.length + ' 位';
        if (value.length > 20) return '账号最多 20 位';
        if (!/^[A-Za-z0-9_]+$/.test(value)) return '账号只能包含字母、数字或下划线，不能有空格或中文';
        return null;
    }

    const Users = {
        state: { pageNum: 1, pageSize: 10, level: '', enabled: '', keyword: '', total: 0, pages: 0 },
        cache: [],

        init() {
            document.getElementById('userLevelFilter').addEventListener('change', (e) => {
                this.state.level = e.target.value;
                this.state.pageNum = 1;
                this.load();
            });
            document.getElementById('userStatusFilter').addEventListener('change', (e) => {
                this.state.enabled = e.target.value;
                this.state.pageNum = 1;
                this.load();
            });

            let timer = null;
            document.getElementById('userKeyword').addEventListener('input', (e) => {
                clearTimeout(timer);
                timer = setTimeout(() => {
                    this.state.keyword = e.target.value.trim();
                    this.state.pageNum = 1;
                    this.load();
                }, 320);
            });

            document.getElementById('refreshUsersBtn').addEventListener('click', () => this.load());
            document.getElementById('createUserBtn').addEventListener('click', () => this.openForm(null));

            document.getElementById('userTbody').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-act]');
                if (!btn) return;
                const id = Number(btn.dataset.id);
                const item = this.cache.find((u) => Number(u.id) === id);
                if (btn.dataset.act === 'edit') this.openForm(item);
                if (btn.dataset.act === 'toggle') this.toggleStatus(item);
                if (btn.dataset.act === 'delete') this.remove(id);
            });

            document.getElementById('userPager').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-page]');
                if (!btn || btn.disabled) return;
                if (btn.dataset.page === 'prev' && this.state.pageNum > 1) this.state.pageNum -= 1;
                if (btn.dataset.page === 'next' && this.state.pageNum < this.state.pages) this.state.pageNum += 1;
                this.load();
            });
        },

        fillFilters() {
            document.getElementById('userLevelFilter').innerHTML =
                UI.dictOptions('customerLevel', '全部等级');
        },

        async load() {
            try {
                const data = await Api.usersPage({
                    pageNum: this.state.pageNum,
                    pageSize: this.state.pageSize,
                    level: this.state.level,
                    enabled: this.state.enabled,
                    keyword: this.state.keyword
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
                this.renderStats(await Api.userStats());
            } catch (e) {
                /* 统计是旁路信息，失败不打断列表 */
            }
        },

        renderStats(s) {
            const cards = [
                { label: '用户总数', value: s.total, cls: '' },
                { label: 'VIP 会员', value: s.vip, cls: 'warn' },
                { label: '普通用户', value: s.normal, cls: '' },
                { label: '已停用', value: s.disabled, cls: s.disabled ? 'danger' : '' }
            ];
            document.getElementById('userStatsRow').innerHTML = cards.map((c) =>
                '<div class="stat-card ' + c.cls + '"><span>' + c.label + '</span><b>' + c.value + '</b></div>'
            ).join('');
        },

        renderTable(list) {
            const tbody = document.getElementById('userTbody');
            if (!list.length) {
                tbody.innerHTML = '<tr><td colspan="8" style="text-align:center;color:#8d95a8;padding:40px">没有符合条件的用户</td></tr>';
                return;
            }

            tbody.innerHTML = list.map((u) => {
                const enabled = Number(u.enabled) === 1;
                const actions = [
                    '<button class="link-btn" data-act="edit" data-id="' + u.id + '">编辑</button>',
                    '<button class="link-btn" data-act="toggle" data-id="' + u.id + '">' + (enabled ? '停用' : '启用') + '</button>',
                    '<button class="link-btn muted" data-act="delete" data-id="' + u.id + '">删除</button>'
                ];
                const remark = u.remark
                    ? '<div class="cell-sub">' + UI.escapeHtml(u.remark) + '</div>'
                    : '<div class="cell-sub">用户 #' + u.id + '</div>';

                return '<tr>'
                    + '<td><div class="cell-title cell-strong">' + UI.escapeHtml(u.name) + '</div>' + remark + '</td>'
                    + '<td><div class="cell-mono">' + UI.escapeHtml(u.phone) + '</div>'
                    + (u.account ? '<div class="cell-sub cell-mono">' + UI.escapeHtml(u.account) + '</div>' : '')
                    + '</td>'
                    + '<td>' + UI.levelTag(u.level) + '</td>'
                    + '<td>' + UI.enabledTag(u.enabled) + '</td>'
                    + '<td class="cell-mono">' + u.orderCount + '</td>'
                    + '<td class="cell-mono">' + UI.money(u.totalAmount) + '</td>'
                    + '<td class="cell-sub">' + UI.fmtDateTime(u.createdAt) + '</td>'
                    + '<td><div class="row-actions">' + actions.join('') + '</div></td>'
                    + '</tr>';
            }).join('');
        },

        renderPager() {
            const pager = document.getElementById('userPager');
            pager.innerHTML = '共 ' + this.state.total + ' 条 · 第 ' + this.state.pageNum
                + ' / ' + Math.max(this.state.pages, 1) + ' 页'
                + '<button class="btn-ghost" data-page="prev"' + (this.state.pageNum <= 1 ? ' disabled' : '') + '>上一页</button>'
                + '<button class="btn-ghost" data-page="next"' + (this.state.pageNum >= this.state.pages ? ' disabled' : '') + '>下一页</button>';
        },

        /* ---------------- 新增 / 编辑 ---------------- */
        openForm(item) {
            const isEdit = !!item;
            const html = ''
                + '<div class="form-grid">'
                + '  <div class="form-row"><label>姓名</label>'
                + '    <input id="ufName" class="input" maxlength="50" placeholder="例如 张伟" value="'
                + UI.escapeHtml(isEdit ? item.name : '') + '"></div>'
                + '  <div class="form-row"><label>手机号</label>'
                + '    <input id="ufPhone" class="input" maxlength="11" placeholder="11 位手机号" value="'
                + UI.escapeHtml(isEdit ? item.phone : '') + '"></div>'
                + '</div>'
                + '<div class="form-row"><label>账号（选填）</label>'
                + '  <input id="ufAccount" class="input" maxlength="20" placeholder="4~20 位，字母开头，可用来登录；留空则只能用手机号登录" value="'
                + UI.escapeHtml(isEdit ? (item.account || '') : '') + '"></div>'
                + '<div class="form-grid">'
                + '  <div class="form-row"><label>等级</label><select id="ufLevel" class="select">'
                + UI.dictOptions('customerLevel') + '</select></div>'
                + '  <div class="form-row"><label>状态</label><select id="ufEnabled" class="select">'
                + '<option value="1">启用</option><option value="0">停用</option></select></div>'
                + '</div>'
                + '<div class="form-row"><label>备注</label>'
                + '  <textarea id="ufRemark" maxlength="255" style="min-height:80px" placeholder="关注点、历史问题，客服对话时会参考">'
                + UI.escapeHtml(isEdit ? (item.remark || '') : '') + '</textarea></div>';

            UI.Modal.open({
                title: isEdit ? '编辑用户 · #' + item.id : '新增用户',
                html,
                buttons: [
                    { label: '取消' },
                    { label: '保存', primary: true, onClick: () => this.submit(item) }
                ],
                mount: () => {
                    document.getElementById('ufLevel').value = isEdit ? (item.level || 'NORMAL') : 'NORMAL';
                    document.getElementById('ufEnabled').value = isEdit ? String(Number(item.enabled) === 1 ? 1 : 0) : '1';
                    // 值是用代码直接赋的，触发不到 change，手动把自绘下拉的文案同步过来
                    UI.syncSelects();
                }
            });
        },

        async submit(item) {
            const body = {
                name: document.getElementById('ufName').value.trim(),
                phone: document.getElementById('ufPhone').value.trim(),
                account: document.getElementById('ufAccount').value.trim(),
                level: document.getElementById('ufLevel').value,
                remark: document.getElementById('ufRemark').value.trim(),
                enabled: Number(document.getElementById('ufEnabled').value)
            };

            if (!body.name) {
                UI.toast('请先填写姓名', 'error');
                return true;
            }
            const phoneIssue = phoneProblem(body.phone);
            if (phoneIssue) {
                UI.toast(phoneIssue, 'error');
                return true;
            }
            const accountIssue = accountProblem(body.account);
            if (accountIssue) {
                UI.toast(accountIssue, 'error');
                return true;
            }

            try {
                if (item) {
                    await Api.updateUser(item.id, body);
                } else {
                    await Api.createUser(body);
                }
                UI.toast('已保存', 'success');
                this.load();
                if (window.App) App.reloadCustomers();
                return false;
            } catch (e) {
                UI.toast(e.message, 'error');
                return true;
            }
        },

        async toggleStatus(item) {
            if (!item) return;
            const target = Number(item.enabled) === 1 ? 0 : 1;
            try {
                await Api.updateUserStatus(item.id, target);
                UI.toast(target === 1 ? '已启用' : '已停用', 'success');
                this.load();
                if (window.App) App.reloadCustomers();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        async remove(id) {
            const ok = await UI.confirmDialog('删除用户',
                '删除后无法恢复。如果这个用户还有订单、会话或工单，系统会拒绝删除并建议改为停用。', '删除');
            if (!ok) return;
            try {
                await Api.deleteUser(id);
                UI.toast('已删除', 'success');
                this.load();
                if (window.App) App.reloadCustomers();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        }
    };

    window.Users = Users;
})();
