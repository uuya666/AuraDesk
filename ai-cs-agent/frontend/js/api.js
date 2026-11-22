/**
 * 接口层：所有网络请求集中在这里，页面代码不直接 fetch。
 * 统一处理 {code, message, data} 结构与非 200 情况。
 */
(function () {
    const BASE = (window.APP_CONFIG && window.APP_CONFIG.API_BASE) || '';

    async function request(path, options) {
        const opts = options || {};
        // 会话身份在 cookie 里：跨端口调试（Live Server / file://）也要带上
        const init = { method: opts.method || 'GET', credentials: 'include' };
        if (opts.form !== undefined) {
            // FormData 不能手动设 Content-Type，浏览器要自己补 boundary
            init.body = opts.form;
        } else if (opts.body !== undefined) {
            init.headers = { 'Content-Type': 'application/json' };
            init.body = JSON.stringify(opts.body);
        }

        const res = await fetch(BASE + path, init);
        let payload = null;
        try {
            payload = await res.json();
        } catch (e) {
            payload = null;
        }

        if (!res.ok) {
            const error = new Error((payload && payload.message) || ('请求失败 (' + res.status + ')'));
            // 带上状态码：401 需要弹登录层（见 notifyUnauthorized），其它错误页面自己提示
            error.status = res.status;
            error.payload = payload;
            if (res.status === 401) {
                notifyUnauthorized(path);
            }
            throw error;
        }
        return payload ? payload.data : null;
    }

    /** 会话失效时通知登录模块；路径带上，登录接口自身的 401 不算失效 */
    function notifyUnauthorized(path) {
        if (window.Auth && window.Auth.onUnauthorized) {
            window.Auth.onUnauthorized(path);
        }
    }

    window.Api = {
        base: BASE,

        get: (path) => request(path),
        post: (path, body) => request(path, { method: 'POST', body }),
        put: (path, body) => request(path, { method: 'PUT', body }),
        del: (path) => request(path, { method: 'DELETE' }),

        /* ---------------- 登录 / 注册 ---------------- */
        login: (account, password, loginType) =>
            request('/api/auth/login', { method: 'POST', body: { account, password, loginType } }),
        register: (payload) => request('/api/auth/register', { method: 'POST', body: payload }),
        logout: () => request('/api/auth/logout', { method: 'POST' }),
        authMe: () => request('/api/auth/me'),
        updateProfile: (payload) => request('/api/auth/profile', { method: 'PUT', body: payload }),
        uploadAvatar: (file) => {
            const form = new FormData();
            form.append('file', file);
            return request('/api/auth/avatar', { method: 'POST', form });
        },

        /* ---------------- 业务接口 ---------------- */
        customers: () => request('/api/customers'),
        dicts: () => request('/api/dicts'),
        orders: (customerId) => request('/api/orders?customerId=' + encodeURIComponent(customerId)),

        /* 订单管理（后台页）：分页、统计、详情、状态流转、物流维护 */
        ordersPage: (query) => request('/api/orders/page?' + new URLSearchParams(query).toString()),
        orderStats: () => request('/api/orders/stats'),
        orderDetail: (orderNo) => request('/api/orders/' + encodeURIComponent(orderNo)),
        updateOrderStatus: (orderNo, status) =>
            request('/api/orders/' + encodeURIComponent(orderNo) + '/status', { method: 'PUT', body: { status } }),
        updateOrderLogistics: (orderNo, body) =>
            request('/api/orders/' + encodeURIComponent(orderNo) + '/logistics', { method: 'PUT', body }),

        /* 售货报表 */
        salesDaily: (startDate, endDate, granularity) =>
            request('/api/reports/sales/daily?' + new URLSearchParams({ startDate, endDate, granularity: granularity || 'day' }).toString()),
        salesDetails: (date, startDate, endDate) => {
            const p = new URLSearchParams();
            if (date) p.set('date', date);
            if (startDate) p.set('startDate', startDate);
            if (endDate) p.set('endDate', endDate);
            return request('/api/reports/sales/details?' + p.toString());
        },
        /** 导出是二进制流，不走 request（它会尝试 JSON.parse），页面自己 fetch */
        salesExportUrl: (startDate, endDate) =>
            BASE + '/api/reports/sales/export?' + new URLSearchParams({ startDate, endDate }).toString(),

        /* 智能导购：自然语言需求 → 推荐列表；health 用于自查向量索引 */
        productRecommend: (payload) => request('/api/products/recommend', { method: 'POST', body: payload }),
        advisorHealth: () => request('/api/products/recommend/health'),

        conversations: (customerId) => request('/api/chat/conversations?customerId=' + encodeURIComponent(customerId)),
        messages: (conversationId) => request('/api/chat/conversations/' + encodeURIComponent(conversationId) + '/messages'),
        deleteConversation: (conversationId) => request('/api/chat/conversations/' + encodeURIComponent(conversationId), { method: 'DELETE' }),
        clearConversations: (customerId) => request('/api/chat/conversations?customerId=' + encodeURIComponent(customerId), { method: 'DELETE' }),
        chatMetricsDaily: (startDate, endDate) =>
            request('/api/chat/metrics/daily?' + new URLSearchParams({ startDate, endDate }).toString()),

        aiHealth: () => request('/api/ai/health'),
        aiTools: () => request('/api/ai/tools'),
        aiAnalyze: (content) => request('/api/ai/analyze', { method: 'POST', body: { content } }),

        tickets: (query) => request('/api/tickets?' + new URLSearchParams(query).toString()),
        ticket: (id) => request('/api/tickets/' + id),
        createTicket: (body) => request('/api/tickets', { method: 'POST', body }),
        updateTicketStatus: (id, status) => request('/api/tickets/' + id + '/status', { method: 'PUT', body: { status } }),
        assignTicket: (id, assignee) => request('/api/tickets/' + id + '/assign', { method: 'PUT', body: { assignee } }),

        knowledgeList: (keyword, category) => {
            const q = new URLSearchParams();
            if (keyword) q.set('keyword', keyword);
            if (category) q.set('category', category);
            const qs = q.toString();
            return request('/api/knowledge' + (qs ? '?' + qs : ''));
        },
        createKnowledge: (body) => request('/api/knowledge', { method: 'POST', body }),
        updateKnowledge: (id, body) => request('/api/knowledge/' + id, { method: 'PUT', body }),
        deleteKnowledge: (id) => request('/api/knowledge/' + id, { method: 'DELETE' }),

        /* 提示词库 */
        prompts: (query) => {
            const q = new URLSearchParams();
            if (query && query.scene) q.set('scene', query.scene);
            if (query && query.keyword) q.set('keyword', query.keyword);
            // status 不传 = 只看已发布（输入区）；管理页传 ALL 连草稿、归档一起取
            if (query && query.status) q.set('status', query.status);
            const qs = q.toString();
            return request('/api/prompts' + (qs ? '?' + qs : ''));
        },
        promptScenes: (includeEmpty) => request('/api/prompts/scenes' + (includeEmpty ? '?all=true' : '')),
        prompt: (id) => request('/api/prompts/' + id),
        createPrompt: (body) => request('/api/prompts', { method: 'POST', body }),
        updatePrompt: (id, body) => request('/api/prompts/' + id, { method: 'PUT', body }),
        archivePrompt: (id) => request('/api/prompts/' + id + '/archive', { method: 'POST' }),
        renderPrompt: (id, vars) =>
            request('/api/prompts/' + id + '/render', { method: 'POST', body: { vars: vars || {} } }),
        usePrompt: (id) => request('/api/prompts/' + id + '/use', { method: 'POST' }),

        /* 商品分类 */
        productCategories: (query) => {
            const q = new URLSearchParams();
            if (query && query.keyword) q.set('keyword', query.keyword);
            if (query && query.enabled != null && query.enabled !== '') q.set('enabled', query.enabled);
            const qs = q.toString();
            return request('/api/product-categories' + (qs ? '?' + qs : ''));
        },
        createCategory: (body) => request('/api/product-categories', { method: 'POST', body }),
        updateCategory: (id, body) => request('/api/product-categories/' + id, { method: 'PUT', body }),
        deleteCategory: (id) => request('/api/product-categories/' + id, { method: 'DELETE' }),

        /* 商品 */
        products: (query) => request('/api/products?' + new URLSearchParams(query).toString()),
        product: (id) => request('/api/products/' + id),
        createProduct: (body) => request('/api/products', { method: 'POST', body }),
        updateProduct: (id, body) => request('/api/products/' + id, { method: 'PUT', body }),
        updateProductStatus: (id, status) =>
            request('/api/products/' + id + '/status', { method: 'PUT', body: { status } }),
        deleteProduct: (id) => request('/api/products/' + id, { method: 'DELETE' }),

        /* 用户管理 */
        usersPage: (query) => request('/api/customers/page?' + new URLSearchParams(query).toString()),
        userStats: () => request('/api/customers/stats'),
        user: (id) => request('/api/customers/' + id),
        createUser: (body) => request('/api/customers', { method: 'POST', body }),
        updateUser: (id, body) => request('/api/customers/' + id, { method: 'PUT', body }),
        updateUserStatus: (id, enabled) =>
            request('/api/customers/' + id + '/status', { method: 'PUT', body: { enabled } }),
        deleteUser: (id) => request('/api/customers/' + id, { method: 'DELETE' }),

        /**
         * 同步对话：一次性返回 {conversationId, traceId, answer, costMs, toolTraces}
         * 和 streamChat 是同一份后端逻辑，只是不走 SSE。
         */
        chat: (body) => request('/api/chat', { method: 'POST', body }),

        /**
         * 主动停止正在进行的流式生成（第 6 阶段作业 7）。
         * 服务端会 dispose 上游订阅，并给 SSE 补一个 canceled 事件。
         */
        cancelStream: (traceId) => request('/api/chat/stream/' + encodeURIComponent(traceId) + '/cancel', { method: 'POST' }),

        /**
         * 流式对话（SSE）。手写解析是因为接口是 POST，
         * 浏览器的 EventSource 只支持 GET。
         *
         * @param payload  {conversationId, customerId, message}
         * @param handlers {meta, tool, delta, done, error}
         */
        async streamChat(payload, handlers) {
            const res = await fetch(BASE + '/api/chat/stream', {
                method: 'POST',
                credentials: 'include',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify(payload)
            });

            if (!res.ok || !res.body) {
                if (res.status === 401) {
                    notifyUnauthorized('/api/chat/stream');
                }
                let msg = '请求失败 (' + res.status + ')';
                try {
                    const body = await res.json();
                    if (body && body.message) msg = body.message;
                } catch (e) { /* ignore */ }
                if (handlers.error) handlers.error({ message: msg });
                return;
            }

            const reader = res.body.getReader();
            const decoder = new TextDecoder('utf-8');
            let buffer = '';

            while (true) {
                const { value, done } = await reader.read();
                if (done) break;
                buffer += decoder.decode(value, { stream: true }).replace(/\r\n/g, '\n');

                let index;
                while ((index = buffer.indexOf('\n\n')) !== -1) {
                    const raw = buffer.slice(0, index);
                    buffer = buffer.slice(index + 2);
                    dispatch(raw, handlers);
                }
            }
        }
    };

    /** 解析一个 SSE 事件块：event:xxx + data:{json} */
    function dispatch(raw, handlers) {
        let event = 'message';
        const dataLines = [];

        raw.split('\n').forEach((line) => {
            if (line.startsWith('event:')) {
                event = line.slice(6).trim();
            } else if (line.startsWith('data:')) {
                dataLines.push(line.slice(5).replace(/^ /, ''));
            }
        });

        if (!dataLines.length) return;

        const text = dataLines.join('\n');
        let data;
        try {
            data = JSON.parse(text);
        } catch (e) {
            data = { content: text };
        }
        if (handlers[event]) handlers[event](data);
    }
})();
