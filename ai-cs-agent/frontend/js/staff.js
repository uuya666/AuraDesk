/**
 * 客服账户：增删改查、启停用、在办工单概览。
 *
 * 客服账户是工单指派的数据源，也是客服工作台「当前客服」的名单。
 * 它不参与登录（登录仍是用户管理里的账号），只回答「指派给谁 / 谁在办几张」。
 *
 * 增改之后要同步两处全局缓存：
 *   Store.staff        全量（含停用），给工单列表的「处理人」筛选与工作台选择用
 *   Store.staffOptions 只有在岗，给指派下拉用（按在办数升序）
 */
(function () {
    /** 手机号选填，填了就要合规；与用户管理、注册页同一套提示词 */
    function phoneProblem(raw) {
        const value = (raw || '').trim();
        if (!value) return null;
        if (/[^\d]/.test(value)) return '手机号只能包含数字，请去掉空格、字母或符号';
        if (value.length !== 11) return '手机号应为 11 位数字，当前输入了 ' + value.length + ' 位';
        if (value.charAt(0) !== '1') return '手机号应以 1 开头（大陆手机号不带区号）';
        if (!/[3-9]/.test(value.charAt(1))) return '手机号第二位应为 3~9，请检查号码是否正确';
        return null;
    }

    const Staff = {
        state: { keyword: '', enabled: '' },
        cache: [],

        init() {
            document.getElementById('refreshStaffBtn').addEventListener('click', () => this.load());
            document.getElementById('createStaffBtn').addEventListener('click', () => this.openForm(null));

            document.getElementById('staffEnabledFilter').addEventListener('change', (e) => {
                this.state.enabled = e.target.value;
                this.load();
            });

            let timer = null;
            document.getElementById('staffKeyword').addEventListener('input', (e) => {
                clearTimeout(timer);
                timer = setTimeout(() => {
                    this.state.keyword = e.target.value.trim();
                    this.load();
                }, 320);
            });

            document.getElementById('staffTbody').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-act]');
                if (!btn) return;
                const id = Number(btn.dataset.id);
                const item = this.cache.find((s) => Number(s.id) === id);
                if (btn.dataset.act === 'edit') this.openForm(item);
                if (btn.dataset.act === 'toggle') this.toggleStatus(item);
                if (btn.dataset.act === 'delete') this.remove(item);
                if (btn.dataset.act === 'tickets') this.showTickets(item);
            });
        },

        async load() {
            try {
                this.cache = await Api.staffList({ keyword: this.state.keyword, enabled: this.state.enabled });
                this.renderTable(this.cache);
                document.getElementById('staffTotal').textContent = '共 ' + this.cache.length + ' 人';
                await this.loadStats();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        async loadStats() {
            try {
                const s = await Api.staffStats();
                const cards = [
                    { label: '客服总数', value: s.total, cls: '' },
                    { label: '在岗', value: s.enabled, cls: 'success' },
                    { label: '停用', value: s.disabled, cls: s.disabled ? 'danger' : '' },
                    { label: '在办工单（未指派 ' + s.unassignedTickets + '）', value: s.openTickets, cls: s.unassignedTickets ? 'warn' : '' }
                ];
                document.getElementById('staffStatsRow').innerHTML = cards.map((c) =>
                    '<div class="stat-card ' + c.cls + '"><span>' + c.label + '</span><b>' + c.value + '</b></div>'
                ).join('');
            } catch (e) {
                /* 统计是旁路信息，失败不打断列表 */
            }
        },

        renderTable(list) {
            const tbody = document.getElementById('staffTbody');
            if (!list.length) {
                tbody.innerHTML = '<tr><td colspan="8" class="cell-empty">没有符合条件的客服</td></tr>';
                return;
            }

            tbody.innerHTML = list.map((s) => {
                const enabled = Number(s.enabled) === 1;
                const open = Number(s.pendingTickets || 0) + Number(s.processingTickets || 0);
                const roleTag = s.role === 'LEAD'
                    ? '<span class="tag tag-high">' + UI.label('staffRole', s.role) + '</span>'
                    : '<span class="tag tag-closed">' + UI.label('staffRole', s.role) + '</span>';

                return '<tr>'
                    + '<td><div class="staff-cell"><span class="staff-avatar">' + UI.escapeHtml(s.name.slice(0, 1)) + '</span>'
                    + '<div><div class="cell-title cell-strong">' + UI.escapeHtml(s.displayName) + '</div>'
                    + '<div class="cell-sub">' + UI.escapeHtml(s.remark || '—') + '</div></div></div></td>'
                    + '<td class="cell-mono">' + UI.escapeHtml(s.staffNo) + '</td>'
                    + '<td>' + roleTag + '</td>'
                    + '<td class="cell-mono">' + UI.escapeHtml(s.phone || '—') + '</td>'
                    + '<td><span class="cell-mono">' + open + '</span>'
                    + '<div class="cell-sub">待 ' + s.pendingTickets + ' · 办 ' + s.processingTickets + '</div></td>'
                    + '<td>' + UI.enabledTag(s.enabled) + '</td>'
                    + '<td class="cell-sub">' + UI.fmtDateTime(s.createdAt) + '</td>'
                    + '<td><div class="row-actions">'
                    + '<button class="link-btn" data-act="tickets" data-id="' + s.id + '">工单</button>'
                    + '<button class="link-btn" data-act="edit" data-id="' + s.id + '">编辑</button>'
                    + '<button class="link-btn" data-act="toggle" data-id="' + s.id + '">' + (enabled ? '停用' : '启用') + '</button>'
                    + '<button class="link-btn muted" data-act="delete" data-id="' + s.id + '">删除</button>'
                    + '</div></td>'
                    + '</tr>';
            }).join('');
        },

        /* ---------------- 新增 / 编辑 ---------------- */
        openForm(item) {
            const isEdit = !!item;
            const html = ''
                + '<div class="form-grid">'
                + '  <div class="form-row"><label>姓名</label>'
                + '    <input id="sfName" class="input" maxlength="50" value="'
                + UI.escapeHtml(isEdit ? item.name : '') + '"></div>'
                + '  <div class="form-row"><label>工号</label>'
                + '    <input id="sfNo" class="input" maxlength="20" value="'
                + UI.escapeHtml(isEdit ? item.staffNo : '') + '"></div>'
                + '</div>'
                + '<div class="form-grid">'
                + '  <div class="form-row"><label>角色</label><select id="sfRole" class="select">'
                + UI.dictOptions('staffRole') + '</select></div>'
                + '  <div class="form-row"><label>状态</label><select id="sfEnabled" class="select">'
                + '<option value="1">在岗</option><option value="0">停用</option></select></div>'
                + '</div>'
                + '<div class="form-row"><label>手机号</label>'
                + '  <input id="sfPhone" class="input" maxlength="11" value="'
                + UI.escapeHtml(isEdit ? (item.phone || '') : '') + '"></div>'
                + '<div class="form-row"><label>备注</label>'
                + '  <input id="sfRemark" class="input" maxlength="255" value="'
                + UI.escapeHtml(isEdit ? (item.remark || '') : '') + '"></div>';

            UI.Modal.open({
                title: isEdit ? '编辑客服 · ' + item.displayName : '新增客服',
                html,
                buttons: [
                    { label: '取消' },
                    { label: '保存', primary: true, onClick: () => this.submit(item) }
                ],
                mount: () => {
                    document.getElementById('sfRole').value = isEdit ? (item.role || 'AGENT') : 'AGENT';
                    document.getElementById('sfEnabled').value = isEdit ? String(Number(item.enabled) === 1 ? 1 : 0) : '1';
                    // 值由代码直接赋，触发不到 change，手动同步自绘下拉的文案
                    UI.syncSelects();
                }
            });
        },

        async submit(item) {
            const body = {
                name: document.getElementById('sfName').value.trim(),
                staffNo: document.getElementById('sfNo').value.trim(),
                role: document.getElementById('sfRole').value,
                enabled: Number(document.getElementById('sfEnabled').value),
                phone: document.getElementById('sfPhone').value.trim(),
                remark: document.getElementById('sfRemark').value.trim()
            };

            if (!body.name) {
                UI.toast('请先填写客服姓名', 'error');
                return true;
            }
            const phoneIssue = phoneProblem(body.phone);
            if (phoneIssue) {
                UI.toast(phoneIssue, 'error');
                return true;
            }

            try {
                if (item) {
                    await Api.updateStaff(item.id, body);
                } else {
                    await Api.createStaff(body);
                }
                UI.toast('已保存', 'success');
                await this.afterChange();
                return false;
            } catch (e) {
                UI.toast(e.message, 'error');
                return true;
            }
        },

        async toggleStatus(item) {
            if (!item) return;
            const target = Number(item.enabled) === 1 ? 0 : 1;
            const open = Number(item.pendingTickets || 0) + Number(item.processingTickets || 0);
            if (target === 0 && open > 0) {
                const ok = await UI.confirmDialog('停用客服',
                    '「' + item.displayName + '」名下还有 ' + open + ' 张在办工单。停用后不能再被指派，已指派的工单仍留在该客服名下，建议先转派。',
                    '仍然停用');
                if (!ok) return;
            }
            try {
                await Api.updateStaffStatus(item.id, target);
                UI.toast(target === 1 ? '已恢复在岗' : '已停用', 'success');
                await this.afterChange();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        async remove(item) {
            const ok = await UI.confirmDialog('删除客服',
                '删除后无法恢复。只要这个客服处理过工单（含历史工单），系统会拒绝删除并建议改为停用。', '删除');
            if (!ok) return;
            try {
                await Api.deleteStaff(item.id);
                UI.toast('已删除', 'success');
                await this.afterChange();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        /** 跳到工单中心并只看这个人的工单 */
        showTickets(item) {
            if (!item) return;
            if (window.Tickets) Tickets.filterByAssignee(item.id);
        },

        /* ---------------- 全局缓存同步 ---------------- */
        async afterChange() {
            await this.load();
            await this.reloadStores();
        },

        async reloadStores() {
            try {
                const results = await Promise.all([Api.staffList({}), Api.staffOptions()]);
                Store.staff = results[0] || [];
                Store.staffOptions = results[1] || [];
            } catch (e) {
                return;
            }
            if (window.Tickets) Tickets.fillAssigneeFilter();
        }
    };

    window.Staff = Staff;
})();
