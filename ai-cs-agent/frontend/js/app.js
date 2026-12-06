/**
 * 应用入口：加载字典/客户、按订单号或 ID 定位当前用户、切换视图、检测模型连通性
 */
(function () {
    // 视图标题写在各自的页面里（对话页的标题是「当前会话主题」，由 chat.js 维护），
    // 这里只保留一份合法视图名，用于 #tickets 这类深链校验。
    const VIEWS = ['chat', 'tickets', 'staff', 'admins', 'knowledge', 'prompts', 'orders', 'sales', 'products', 'categories', 'users', 'settings', 'theme', 'feedback', 'feedback-admin', 'oplogs', 'loginlogs'];

    // 智能导购已并入首页 AI，旧的 #advisor 深链直接落到对话页，不让书签变成死链
    const LEGACY_VIEWS = { advisor: 'chat' };

    async function boot() {
        // 0. 登录表单先绑好，未登录时 guard 会停在登录层等提交
        Auth.init();

        // 1. 登录守卫：没有会话就直接停在登录层，后面的接口全都需要身份
        let loginUser;
        try {
            loginUser = await Auth.guard();
        } catch (e) {
            UI.toast('登录状态检查失败：' + e.message, 'error');
            return;
        }
        if (!loginUser) return;

        bindModal();

        // 2. 基础数据：字典和客户必须最先就绪，后面所有渲染都依赖它们
        try {
            Store.dicts = await Api.dicts();
        } catch (e) {
            UI.toast('字典加载失败，请检查后端是否启动：' + e.message, 'error');
        }

        try {
            Store.customers = await Api.customers();
        } catch (e) {
            UI.toast('客户列表加载失败：' + e.message, 'error');
            Store.customers = [];
        }

        // 客服账户：工单指派下拉与工作台都依赖，先于各页面初始化载入
        try {
            const staff = await Promise.all([Api.staffList({}), Api.staffOptions()]);
            Store.staff = staff[0] || [];
            Store.staffOptions = staff[1] || [];
        } catch (e) {
            Store.staff = [];
            Store.staffOptions = [];
        }

        renderCurrentCustomer();
        Tickets.fillFilters();
        Knowledge.fillFilters();
        Orders.fillFilters();
        Products.fillFilters();
        Users.fillFilters();

        // 3. 各模块初始化
        Chat.init();
        ChatMetrics.init();
        Tickets.init();
        Staff.init();
        Admin.init();
        Knowledge.init();
        Prompts.init();
        Orders.init();
        Sales.init();
        Products.init();
        Categories.init();
        Users.init();
        Settings.init();
        Theme.init();
        FeedbackPage.init();
        FeedbackAdmin.init();
        OpLog.init();
        LoginLog.init();
        bindNav();

        // 4. 当前用户 = 登录人，不再由前端挑一个「第一个启用用户」当上下文
        applyCustomer(loginUser);

        // 5. 旁路信息，失败不影响主流程
        loadAiStatus();
        Tickets.loadStats();

        document.getElementById('messageInput').focus();
    }

    /* ---------------- 当前用户 ----------------
       顶栏展示的就是登录人：姓名 + 等级，头像截姓名首字。
       资料来自 /api/auth/me（登录接口同一份 VO），前端不再自己挑「第一个启用用户」。 */

    /** 把 Store 里的客户对象同步到 Store.customers（登录人可能不在初始快照里） */
    function rememberCustomer(customer) {
        const store = Store.customers || (Store.customers = []);
        const index = store.findIndex((c) => Number(c.id) === Number(customer.id));
        if (index > -1) {
            store[index] = Object.assign({}, store[index], customer);
        } else {
            store.push(customer);
        }
    }

    /** 把登录人设为当前上下文：更新顶栏、聊天上下文，并把订单数等数据留给各自页面 */
    function applyCustomer(customer) {
        rememberCustomer(customer);
        Store.customerId = customer.id;
        renderCurrentCustomer();
        Chat.setCustomer(customer.id);
    }

    /** 顶栏展示：姓名 + 等级；手机号、订单量放在悬停提示里，不占横向空间 */
    function renderCurrentCustomer() {
        const value = document.getElementById('customerValue');
        if (!value) return;
        const customer = (Store.customers || []).find((c) => Number(c.id) === Number(Store.customerId));
        if (!customer) {
            value.textContent = '未选择';
            return;
        }
        value.innerHTML = UI.escapeHtml(customer.name)
            + '<em>' + UI.escapeHtml(UI.label('customerLevel', customer.level)) + '</em>'
            + (Number(customer.enabled) === 0 ? '<em class="is-off">已停用</em>' : '');

        const avatar = document.getElementById('avatarBtn');
        if (avatar) {
            // 有头像显示图片，没有就用姓氏首字当默认头像
            UI.paintAvatar(avatar, customer, '?');
        }
        // 右侧「实时上下文」的客户卡也保持一致
        UI.paintAvatar(document.getElementById('customerAvatar'), customer, '客');

        const picker = document.getElementById('customerPicker');
        if (picker) {
            const parts = ['用户 #' + customer.id, customer.phone || '—'];
            if (customer.orderCount != null) {
                parts.push(customer.orderCount + ' 笔订单 / ' + UI.money(customer.totalAmount || 0));
            }
            if (customer.lastLoginAt) parts.push('上次登录 ' + customer.lastLoginAt);
            picker.title = parts.join(' · ');
        }
    }

    /* ---------------- 左侧导航 ----------------
       一级入口（AI / 管理）点击展开右侧子菜单，对话页不做收纳。
       用 click 而不是 hover：鼠标路过就弹层在窄栏里很难受。 */
    function bindNav() {
        document.querySelectorAll('.rail [data-view]').forEach((btn) => {
            btn.addEventListener('click', () => {
                closeSubmenus();
                activate(btn.dataset.view);
            });
        });

        document.querySelectorAll('.nav-parent').forEach((parent) => {
            parent.addEventListener('click', (e) => {
                e.stopPropagation();
                // detail === 0 说明是键盘（Enter/Space）触发，这时才把焦点送进菜单；
                // 鼠标点开不抢焦点，免得第一项一直挂着焦点框
                toggleSubmenu(parent.dataset.group, e.detail === 0);
            });
        });

        // 点导航以外的任何地方收起；Esc 收起并把焦点还给父项
        document.addEventListener('click', (e) => {
            if (!e.target.closest('.nav-group')) closeSubmenus();
        });
        document.addEventListener('keydown', (e) => {
            if (e.key !== 'Escape') return;
            const open = document.querySelector('.nav-group.open');
            if (!open) return;
            closeSubmenus();
            open.querySelector('.nav-parent').focus();
        });

        // 支持 http://localhost:5173/#tickets 这样的深链，方便演示和排查
        const hash = (location.hash || '').replace('#', '');
        const initial = LEGACY_VIEWS[hash] || hash;
        if (initial && VIEWS.indexOf(initial) > -1) activate(initial);
    }

    function toggleSubmenu(group, moveFocus) {
        const target = document.querySelector('.nav-group[data-group="' + group + '"]');
        const wasOpen = target.classList.contains('open');
        closeSubmenus();
        if (wasOpen) return;

        target.classList.add('open');
        target.querySelector('.nav-parent').setAttribute('aria-expanded', 'true');
        if (!moveFocus) return;
        const first = target.querySelector('.nav-link');
        if (first) first.focus({ preventScroll: true });
    }

    function closeSubmenus() {
        document.querySelectorAll('.nav-group.open').forEach((group) => {
            group.classList.remove('open');
            group.querySelector('.nav-parent').setAttribute('aria-expanded', 'false');
        });
    }

    function activate(view) {
        document.querySelectorAll('.rail [data-view]').forEach((b) => {
            b.classList.toggle('active', b.dataset.view === view);
        });
        // 子项高亮时父入口一起点亮，收起菜单也知道自己在哪一栏
        document.querySelectorAll('.nav-group').forEach((group) => {
            const hit = !!group.querySelector('[data-view="' + view + '"]');
            group.querySelector('.nav-parent').classList.toggle('active', hit);
        });
        document.querySelectorAll('.view').forEach((v) => {
            v.classList.toggle('active', v.id === 'view-' + view);
        });

        if (view === 'tickets') Tickets.load();
        if (view === 'staff') Staff.load();
        if (view === 'admins') Admin.load();
        if (view === 'knowledge') Knowledge.load();
        if (view === 'prompts') Prompts.loadScenes().then(() => Prompts.load());
        if (view === 'orders') Orders.load();
        if (view === 'sales') Sales.load();
        if (view === 'products') Products.load();
        if (view === 'categories') Categories.load();
        if (view === 'users') Users.load();
        if (view === 'settings') Settings.load();
        if (view === 'theme') Theme.load();
        if (view === 'feedback') FeedbackPage.loadMine();
        if (view === 'feedback-admin') FeedbackAdmin.load();
        if (view === 'oplogs') OpLog.load();
        if (view === 'loginlogs') LoginLog.load();
        if (view === 'chat') document.getElementById('messageInput').focus();
    }

    async function loadAiStatus() {
        const dot = document.getElementById('aiDot');
        const note = document.getElementById('aiNote');
        const model = document.getElementById('aiModel');
        const latency = document.getElementById('aiLatency');
        const sysText = document.getElementById('sysText');

        try {
            const health = await Api.aiHealth();
            const up = health.status === 'UP';
            dot.className = 'dot ' + (up ? 'up' : 'down');
            model.textContent = health.model || '—';
            latency.textContent = health.latencyMs + ' ms';
            note.textContent = up ? '模型连通正常，可以开始提问' : friendlyError(health.message);
            note.title = health.message || '';
            if (sysText) sysText.textContent = up ? 'SYSTEM ONLINE' : 'SYSTEM DEGRADED';
        } catch (e) {
            dot.className = 'dot down';
            note.textContent = '无法连接后端，请确认服务已启动（默认端口 8082）';
            note.title = e.message;
            if (sysText) sysText.textContent = 'SYSTEM OFFLINE';
        }
    }

    /** 把后端原始报错翻译成一句人话，避免把 401 的 JSON 全部糊在侧边栏 */
    function friendlyError(message) {
        const text = message || '';
        if (text.indexOf('401') > -1 || text.indexOf('Authentication') > -1) {
            return 'API Key 无效或未配置（401），去 application.yml 填 AI_API_KEY';
        }
        if (text.indexOf('403') > -1) {
            return 'API Key 无权限（403），检查账号是否开通该模型';
        }
        if (text.indexOf('404') > -1) {
            return '模型名或 base-url 不正确（404）';
        }
        if (text.indexOf('timeout') > -1 || text.indexOf('timed out') > -1) {
            return '调用超时，检查网络或代理';
        }
        return text.length > 60 ? text.slice(0, 60) + '…' : text;
    }

    function bindModal() {
        document.getElementById('modalClose').addEventListener('click', () => UI.Modal.close());
        document.getElementById('modalMask').addEventListener('click', (e) => {
            if (e.target.id === 'modalMask') UI.Modal.close();
        });
        document.addEventListener('keydown', (e) => {
            if (e.key === 'Escape') UI.Modal.close();
        });
    }

    /**
     * 用户管理里新增 / 停用 / 删除用户后，刷新顶栏当前用户与订单页的客户筛选。
     * 当前用户被停用或删除时，自动退到第一个启用用户。
     */
    async function reloadCustomers() {
        try {
            Store.customers = await Api.customers();
        } catch (e) {
            return;
        }
        Orders.fillFilters();

        const current = Store.customers.find((c) => Number(c.id) === Number(Store.customerId));
        const usable = Store.customers.filter((c) => Number(c.enabled) !== 0);
        if ((!current || Number(current.enabled) === 0) && usable.length) {
            applyCustomer(usable[0]);
        } else {
            renderCurrentCustomer();
        }
    }

    /**
     * 个人资料保存 / 头像上传后刷新顶栏。
     * 不走 applyCustomer：那里会重置聊天上下文，改个名字不该把当前会话清掉。
     */
    function refreshCurrentUser(user) {
        if (!user) return;
        rememberCustomer(user);
        Store.customerId = user.id;
        renderCurrentCustomer();
    }

    window.App = { reloadCustomers, refreshCurrentUser, go: activate };

    document.addEventListener('DOMContentLoaded', boot);
})();
