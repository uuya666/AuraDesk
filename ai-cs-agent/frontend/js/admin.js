/**
 * 管理员账户：后台权限名单的增删改查与启停用。
 *
 * 管理员与客服共用 cs_staff 表，用 role=ADMIN 区分：本页只读写管理员，
 * 客服账户页只读写 AGENT / LEAD，两边的统计口径也各自独立。
 * 管理员不接工单，因此没有「在办工单」这一列，也不会出现在指派下拉里。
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

    /** 本页所有请求都带这个角色，避免把客服混进来 */
    const ROLE = 'ADMIN';

    const Admin = {
        state: { keyword: '', enabled: '' },
        cache: [],

        init() {
            document.getElementById('refreshAdminsBtn').addEventListener('click', () => this.load());
            document.getElementById('createAdminBtn').addEventListener('click', () => this.openForm(null));

            document.getElementById('adminEnabledFilter').addEventListener('change', (e) => {
                this.state.enabled = e.target.value;
                this.load();
            });

            let timer = null;
            document.getElementById('adminKeyword').addEventListener('input', (e) => {
                clearTimeout(timer);
                timer = setTimeout(() => {
                    this.state.keyword = e.target.value.trim();
                    this.load();
                }, 320);
            });

            document.getElementById('adminTbody').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-act]');
                if (!btn) return;
                const id = Number(btn.dataset.id);
                const item = this.cache.find((s) => Number(s.id) === id);
                if (btn.dataset.act === 'edit') this.openForm(item);
                if (btn.dataset.act === 'toggle') this.toggleStatus(item);
                if (btn.dataset.act === 'delete') this.remove(item);
            });
        },

        async load() {
            try {
                this.cache = await Api.staffList({
                    keyword: this.state.keyword,
                    enabled: this.state.enabled,
                    role: ROLE
                });
                this.renderTable(this.cache);
                document.getElementById('adminTotal').textContent = '共 ' + this.cache.length + ' 人';
                await this.loadStats();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        async loadStats() {
            try {
                const s = await Api.staffStats(ROLE);
                const cards = [
                    { label: '管理员总数', value: s.total, cls: '' },
                    { label: '启用', value: s.enabled, cls: 'success' },
                    { label: '停用', value: s.disabled, cls: s.disabled ? 'danger' : '' }
                ];
                document.getElementById('adminStatsRow').innerHTML = cards.map((c) =>
                    '<div class="stat-card ' + c.cls + '"><span>' + c.label + '</span><b>' + c.value + '</b></div>'
                ).join('');
            } catch (e) {
                /* 统计是旁路信息，失败不打断列表 */
            }
        },

        renderTable(list) {
            const tbody = document.getElementById('adminTbody');
            if (!list.length) {
                tbody.innerHTML = '<tr><td colspan="7" class="cell-empty">还没有管理员账户，点右上角「新增管理员」添加</td></tr>';
                return;
            }

            tbody.innerHTML = list.map((s) => {
                const enabled = Number(s.enabled) === 1;
                // 内置账户是后台的兜底账号：能改名，但不能停用 / 删除，按钮置灰而不是隐藏，
                // 免得用户以为是页面出错，hover 有说明
                const builtIn = Number(s.builtIn) === 1;
                const lockTitle = '系统内置的兜底账户，不能停用或删除';
                return '<tr>'
                    + '<td><div class="staff-cell"><span class="staff-avatar">' + UI.escapeHtml(s.name.slice(0, 1)) + '</span>'
                    + '<div><div class="cell-title cell-strong">' + UI.escapeHtml(s.displayName)
                    + (builtIn ? '<span class="tag tag-builtin">内置</span>' : '') + '</div>'
                    + '<div class="cell-sub">' + UI.escapeHtml(UI.label('adminRole', s.role)) + '</div></div></div></td>'
                    + '<td class="cell-mono">' + UI.escapeHtml(s.staffNo) + '</td>'
                    + '<td class="cell-mono">' + UI.escapeHtml(s.phone || '—') + '</td>'
                    + '<td>' + UI.enabledTag(s.enabled) + '</td>'
                    + '<td class="cell-sub">' + UI.escapeHtml(s.remark || '—') + '</td>'
                    + '<td class="cell-sub">' + UI.fmtDateTime(s.createdAt) + '</td>'
                    + '<td><div class="row-actions">'
                    + '<button class="link-btn" data-act="edit" data-id="' + s.id + '">编辑</button>'
                    + (builtIn
                        ? '<button class="link-btn" type="button" disabled title="' + lockTitle + '">停用</button>'
                          + '<button class="link-btn muted" type="button" disabled title="' + lockTitle + '">删除</button>'
                        : '<button class="link-btn" data-act="toggle" data-id="' + s.id + '">' + (enabled ? '停用' : '启用') + '</button>'
                          + '<button class="link-btn muted" data-act="delete" data-id="' + s.id + '">删除</button>')
                    + '</div></td>'
                    + '</tr>';
            }).join('');
        },

        /* ---------------- 新增 / 编辑 ---------------- */
        openForm(item) {
            const isEdit = !!item;
            const builtIn = isEdit && Number(item.builtIn) === 1;
            // 内置账户不给「停用」选项，用只读展示代替下拉，从源头上少一条歧路
            const statusField = builtIn
                ? '  <div class="form-row"><label>状态</label><div class="locked-state">'
                    + '<input type="hidden" id="afEnabled" value="1">'
                    + '<span class="locked-pill">启用</span><em>系统内置，不可停用</em></div></div>'
                : '  <div class="form-row"><label>状态</label><select id="afEnabled" class="select">'
                    + '<option value="1">启用</option><option value="0">停用</option></select></div>';
            const html = ''
                + '<div class="form-grid">'
                + '  <div class="form-row"><label>姓名</label>'
                + '    <input id="afName" class="input" maxlength="50" value="'
                + UI.escapeHtml(isEdit ? item.name : '') + '"></div>'
                + '  <div class="form-row"><label>工号</label>'
                + '    <input id="afNo" class="input" maxlength="20" value="'
                + UI.escapeHtml(isEdit ? item.staffNo : '') + '"></div>'
                + '</div>'
                + '<div class="form-grid">'
                + '  <div class="form-row"><label>手机号</label>'
                + '    <input id="afPhone" class="input" maxlength="11" value="'
                + UI.escapeHtml(isEdit ? (item.phone || '') : '') + '"></div>'
                + statusField
                + '</div>'
                + '<div class="form-row"><label>备注</label>'
                + '  <input id="afRemark" class="input" maxlength="255" value="'
                + UI.escapeHtml(isEdit ? (item.remark || '') : '') + '"></div>';

            UI.Modal.open({
                title: isEdit ? '编辑管理员 · ' + item.displayName : '新增管理员',
                html,
                buttons: [
                    { label: '取消' },
                    { label: '保存', primary: true, onClick: () => this.submit(item) }
                ],
                mount: () => {
                    // 内置账户的状态恒为启用，直接写死，不依赖回填
                    document.getElementById('afEnabled').value = builtIn
                        ? '1'
                        : (isEdit ? String(Number(item.enabled) === 1 ? 1 : 0) : '1');
                    // 值由代码直接赋，触发不到 change，手动同步自绘下拉的文案
                    UI.syncSelects();
                }
            });
        },

        async submit(item) {
            const body = {
                name: document.getElementById('afName').value.trim(),
                staffNo: document.getElementById('afNo').value.trim(),
                role: ROLE,
                enabled: Number(document.getElementById('afEnabled').value),
                phone: document.getElementById('afPhone').value.trim(),
                remark: document.getElementById('afRemark').value.trim()
            };

            if (!body.name) {
                UI.toast('请先填写管理员姓名', 'error');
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
                await this.load();
                return false;
            } catch (e) {
                UI.toast(e.message, 'error');
                return true;
            }
        },

        async toggleStatus(item) {
            if (!item) return;
            if (Number(item.builtIn) === 1) {
                UI.toast('系统内置账户不能停用', 'error');
                return;
            }
            const target = Number(item.enabled) === 1 ? 0 : 1;
            try {
                await Api.updateStaffStatus(item.id, target);
                UI.toast(target === 1 ? '已启用' : '已停用', 'success');
                await this.load();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        async remove(item) {
            if (!item) return;
            if (Number(item.builtIn) === 1) {
                UI.toast('系统内置账户不能删除', 'error');
                return;
            }
            const ok = await UI.confirmDialog('删除管理员',
                '删除后无法恢复。如果这个账户还需要保留权限记录，建议改为停用。', '删除');
            if (!ok) return;
            try {
                await Api.deleteStaff(item.id);
                UI.toast('已删除', 'success');
                await this.load();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        }
    };

    window.Admin = Admin;
})();
