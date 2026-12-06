/**
 * 智能对话：支持「流式 / 同步」两种调用方式切换
 *   流式：POST /api/chat/stream（SSE，边生成边渲染）
 *   同步：POST /api/chat      （一次性拿到完整答案 + 工具轨迹）
 *
 * 导购（推荐 / 购买方案）已并入这里：同一套会话、同一套落库与历史回放，
 * 只是请求带上 intent=advisor，响应多一段结构化数据交给 advisor-card.js 画卡片。
 */
(function () {
    const MODE_KEY = 'cs-agent.chat-mode';

    const Chat = {
        state: {
            customerId: null,
            conversationId: null,
            traceId: null,
            streaming: false,
            toolCount: 0,
            mode: 'stream',
            conversations: [],
            // 导购模式：一旦在聊「买什么」就保持住，后续「只看 300 以内的」才不会掉回普通对话
            advisorMode: false
        },
        el: {},

        init() {
            this.el = {
                messages: document.getElementById('messages'),
                convList: document.getElementById('convList'),
                orderList: document.getElementById('orderList'),
                input: document.getElementById('messageInput'),
                sendBtn: document.getElementById('sendBtn'),
                stopBtn: document.getElementById('stopBtn'),
                modeSwitch: document.getElementById('modeSwitch'),
                statToolCount: document.getElementById('statToolCount'),
                statCost: document.getElementById('statCost'),
                statChars: document.getElementById('statChars'),
                statTokens: document.getElementById('statTokens'),
                threadTitle: document.getElementById('threadTitle'),
                threadMeta: document.getElementById('threadMeta'),
                threadIndex: document.getElementById('threadIndex'),
                threadLevel: document.getElementById('threadLevel'),
                customerAvatar: document.getElementById('customerAvatar'),
                customerName: document.getElementById('customerName'),
                customerSub: document.getElementById('customerSub'),
                convCount: document.getElementById('convCount'),
                counter: document.getElementById('charCounter'),
                clearAllSessionsBtn: document.getElementById('clearAllSessionsBtn'),
                modelSwitch: document.getElementById('modelSwitch')
            };

            this.el.sendBtn.addEventListener('click', () => this.send());
            this.el.stopBtn.addEventListener('click', () => this.stop());
            this.el.input.addEventListener('keydown', (e) => {
                if (e.key === 'Enter' && !e.shiftKey) {
                    e.preventDefault();
                    this.send();
                }
            });
            this.el.input.addEventListener('input', () => {
                this.autoResize();
                this.updateCounter();
            });

            this.bindModeSwitch();
            this.bindHeaderActions();
            this.renderAdvisorMode();
            if (window.Settings && typeof Settings.fillComposerSelect === 'function') {
                Settings.fillComposerSelect();
            }

            document.getElementById('newChatBtn').addEventListener('click', () => this.newChat());
            if (this.el.clearAllSessionsBtn) {
                this.el.clearAllSessionsBtn.addEventListener('click', () => this.clearAllConversations());
            }

            // 示例问句与导购卡片上的按钮统一走委托：气泡会被重绘，逐个绑定必然漏
            this.el.messages.addEventListener('click', (e) => this.onMessageAction(e));
        },

        /** 消息区点击：示例问句 / 卡片里的「核对库存」/ 改写建议 */
        onMessageAction(e) {
            const buy = e.target.closest('button[data-buy]');
            if (buy) {
                const name = buy.dataset.name || '这件';
                this.el.input.value = '就这件「' + name + '」，帮我核对库存和合计';
                this.autoResize();
                this.send({ advisor: true, productId: buy.dataset.buy });
                return;
            }

            const ask = e.target.closest('button[data-q]');
            if (!ask) return;
            // 建议问句都是「一句能直接发」的；data-send 只用于表达语义（订单类会追问），
            // 两条路径最终都把这句话发给 AI，让后端决定接给哪个模块
            this.el.input.value = ask.dataset.q;
            this.autoResize();
            this.send({ advisor: ask.dataset.advisor === '1' });
        },

        /* ---------------- 同步 / 流式切换 ---------------- */
        bindModeSwitch() {
            const box = this.el.modeSwitch;
            const saved = localStorage.getItem(MODE_KEY);
            if (saved === 'sync' || saved === 'stream') {
                this.state.mode = saved;
            }
            this.renderMode();

            if (!box) return;
            box.addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-mode]');
                if (!btn || this.state.streaming) return;
                if (btn.dataset.mode === this.state.mode) return;
                this.setMode(btn.dataset.mode);
            });
        },

        setMode(mode) {
            if (mode !== 'stream' && mode !== 'sync') return;
            this.state.mode = mode;
            try {
                localStorage.setItem(MODE_KEY, mode);
            } catch (e) { /* 隐私模式下忽略 */ }
            this.renderMode();
            this.renderHead();
        },

        renderMode() {
            const box = this.el.modeSwitch;
            if (!box) return;
            box.dataset.active = this.state.mode;
            box.querySelectorAll('button[data-mode]').forEach((b) => {
                const on = b.dataset.mode === this.state.mode;
                b.classList.toggle('active', on);
                b.setAttribute('aria-pressed', on ? 'true' : 'false');
            });
        },

        setModeDisabled(disabled) {
            const box = this.el.modeSwitch;
            if (!box) return;
            box.classList.toggle('is-disabled', !!disabled);
            box.querySelectorAll('button').forEach((b) => { b.disabled = disabled; });
        },

        /* ---------------- 会话头部 / 快捷操作 ---------------- */
        bindHeaderActions() {
            // 原右侧快捷按钮（智能导购/新会话/复制编号/转工单/清空轨迹）已移除，
            // 相关能力走会话头部按钮与底部输入区，这里不再绑定。
        },

        /* ---------------- 导购模式 ---------------- */
        /** 导购开关按钮已随右侧快捷面板移除，模式改由提问内容自动判定（见 resolveIntent） */
        renderAdvisorMode() {
            // 无 UI 开关可同步，保留方法以维持 init/setAdvisorMode 的调用链
        },

        setAdvisorMode(on) {
            this.state.advisorMode = !!on;
            this.renderAdvisorMode();
        },

        /**
         * 决定这一轮走导购还是普通对话。
         *
         * 判定顺序：显式指定 > 售后词 > 客套话 > 找货说法 > 模式内的追加条件 > 普通对话。
         * 售后词放前面是因为「这个能退货吗」几乎都出现在看过商品之后，
         * 不能因为上一轮在找货就把它拦进推荐；客套话同理——一句「谢谢」不该触发检索。
         * 模式开着但这句话既不像找货也不是改条件（比如「今天天气怎么样」），
         * 照样交给普通对话，但模式不退，下一句说想买什么还能接上。
         */
        resolveIntent(text, opts) {
            const opt = opts || {};
            // 提示词库套用的是「完整指令」，语义已由模板说清，不能再按找货词改判成导购
            if (opt.intent === 'chat' || opt.intent === 'advisor') return opt.intent;
            if (opt.productId) return 'advisor';
            if (AdvisorCard.looksService(text)) {
                this.setAdvisorMode(false);
                return 'chat';
            }
            if (AdvisorCard.isSmallTalk(text)) {
                return 'chat';
            }
            if (opt.advisor || AdvisorCard.looksShopping(text)) {
                this.setAdvisorMode(true);
                return 'advisor';
            }
            if (this.state.advisorMode && AdvisorCard.looksFollowup(text)) {
                return 'advisor';
            }
            return 'chat';
        },

        /** 复制会话编号：没有会话时明确提示，不要静默失败 */
        async copyConversationId() {
            const id = this.state.conversationId;
            if (!id) {
                UI.toast('还没有会话编号，先发一句话', 'error');
                return;
            }
            try {
                if (navigator.clipboard && window.isSecureContext) {
                    await navigator.clipboard.writeText(id);
                } else {
                    // http 下 navigator.clipboard 不可用，退回老办法
                    const ta = document.createElement('textarea');
                    ta.value = id;
                    ta.style.position = 'fixed';
                    ta.style.opacity = '0';
                    document.body.appendChild(ta);
                    ta.select();
                    document.execCommand('copy');
                    ta.remove();
                }
                UI.toast('已复制 ' + id, 'success');
            } catch (e) {
                UI.toast('复制失败，可手动选中：' + id, 'error');
            }
        },

        updateCounter() {
            if (!this.el.counter) return;
            const max = this.el.input.maxLength > 0 ? this.el.input.maxLength : 2000;
            this.el.counter.textContent = this.el.input.value.length + ' / ' + max;
        },

        currentConversation() {
            return this.state.conversations.find((c) => c.conversationId === this.state.conversationId) || null;
        },

        shortId(id) {
            if (!id) return '—';
            return String(id).replace(/^conv-/, '').slice(0, 8).toUpperCase();
        },

        /** 会话标题栏 + 客户卡片：全部来自真实数据，没有会话就显示 NOV-NEW */
        renderHead() {
            const conv = this.currentConversation();
            const customer = Store.customers.find((c) => c.id === this.state.customerId);
            const modeName = this.state.mode === 'sync' ? '同步' : '流式';

            if (this.el.threadIndex) {
                const idx = conv ? this.state.conversations.indexOf(conv) + 1 : 0;
                this.el.threadIndex.textContent = idx ? String(idx).padStart(2, '0') : 'NEW';
            }
            if (this.el.threadTitle) {
                this.el.threadTitle.textContent = conv && conv.title ? conv.title : '新的对话';
            }
            if (this.el.threadLevel) {
                this.el.threadLevel.textContent = customer ? UI.label('customerLevel', customer.level) : '—';
            }
            if (this.el.threadMeta) {
                this.el.threadMeta.textContent = [
                    conv ? 'CONV-' + this.shortId(conv.conversationId) : 'CONV-NEW',
                    customer ? customer.name : '未选择客户',
                    modeName,
                    'AI 接待中'
                ].join(' · ');
            }
            this.renderCustomerCard(customer);
        },

        renderCustomerCard(customer) {
            if (!customer) {
                if (this.el.customerAvatar) this.el.customerAvatar.textContent = '—';
                if (this.el.customerName) this.el.customerName.textContent = '未选择客户';
                if (this.el.customerSub) this.el.customerSub.textContent = '—';
                return;
            }
            const phone = customer.phone
                ? String(customer.phone).replace(/^(\d{3})\d{4}(\d{4})$/, '$1****$2')
                : '未留手机';
            if (this.el.customerAvatar) UI.paintAvatar(this.el.customerAvatar, customer, '客');
            if (this.el.customerName) this.el.customerName.textContent = customer.name;
            if (this.el.customerSub) {
                this.el.customerSub.textContent = UI.label('customerLevel', customer.level) + ' · ' + phone;
            }
        },

        /* ---------------- 客户切换 ---------------- */
        setCustomer(customerId) {
            this.state.customerId = customerId;
            this.state.conversationId = null;
            this.state.conversations = [];
            this.setAdvisorMode(false);
            if (this.el.clearAllSessionsBtn) this.el.clearAllSessionsBtn.disabled = true;
            this.resetMessages();
            this.clearTraces();
            this.setConvHint(null);
            this.renderHead();
            this.loadConversations();
            this.loadOrders();
        },

        /* ---------------- 会话 ---------------- */
        async loadConversations() {
            if (!this.state.customerId) return;
            try {
                const list = await Api.conversations(this.state.customerId);
                this.state.conversations = list || [];
                this.renderConversations(this.state.conversations);
                this.renderHead();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        async clearAllConversations() {
            if (this.state.streaming) {
                UI.toast('正在回答中，请停止生成后再清空会话', 'error');
                return;
            }
            if (!this.state.customerId) {
                UI.toast('请先选择客户', 'error');
                return;
            }

            const total = this.state.conversations.length;
            if (!total) {
                UI.toast('当前客户没有可清空的会话');
                return;
            }

            const customer = Store.customers.find((c) => Number(c.id) === Number(this.state.customerId));
            const customerName = customer ? UI.escapeHtml(customer.name) : '当前客户';
            const ok = await UI.confirmDialog(
                '清空所有会话',
                '将永久删除 <strong>' + customerName + '</strong> 的 <strong>' + total
                    + '</strong> 条会话，并同时清除所有消息和 AI 上下文记忆。<br>此操作无法恢复。',
                '全部清空'
            );
            if (!ok) return;

            const button = this.el.clearAllSessionsBtn;
            if (button) button.disabled = true;

            try {
                const deleted = await Api.clearConversations(this.state.customerId);
                this.state.conversationId = null;
                this.state.conversations = [];
                this.resetMessages();
                this.clearTraces();
                this.setConvHint(null);
                this.renderConversations([]);
                await this.loadConversations();
                UI.toast('已清空 ' + (deleted == null ? total : deleted) + ' 条会话', 'success');
            } catch (e) {
                UI.toast(e.message, 'error');
                if (button) button.disabled = this.state.conversations.length === 0;
            }
        },

        renderConversations(all) {
            const box = this.el.convList;

            if (this.el.convCount) {
                this.el.convCount.textContent = '共 ' + all.length + ' 条';
            }
            if (this.el.clearAllSessionsBtn) {
                this.el.clearAllSessionsBtn.disabled = !this.state.customerId || all.length === 0;
            }

            box.innerHTML = '';
            if (!all.length) {
                box.innerHTML = '<div class="empty-mini">还没有会话，直接提问即可创建</div>';
                return;
            }
            all.forEach((conv) => {
                const item = document.createElement('div');
                item.className = 'conv-item' + (conv.conversationId === this.state.conversationId ? ' active' : '');
                item.innerHTML = '<div class="conv-title">' + UI.escapeHtml(conv.title || '新会话') + '</div>'
                    + '<div class="conv-meta"><i class="conv-dot"></i>'
                    + '<span>' + UI.fmtTime(conv.updatedAt) + '</span>'
                    + '<span>#' + this.shortId(conv.conversationId) + '</span></div>'
                    + '<button class="conv-del" title="删除会话">✕</button>';

                item.addEventListener('click', () => this.openConversation(conv.conversationId));
                item.querySelector('.conv-del').addEventListener('click', async (e) => {
                    e.stopPropagation();
                    const ok = await UI.confirmDialog('删除会话', '删除后，会话将从你的记录中删除，且无法恢复', '删除');
                    if (!ok) return;
                    try {
                        await Api.deleteConversation(conv.conversationId);
                        if (this.state.conversationId === conv.conversationId) this.newChat();
                        this.loadConversations();
                        UI.toast('会话已删除', 'success');
                    } catch (err) {
                        UI.toast(err.message, 'error');
                    }
                });
                box.appendChild(item);
            });
        },

        async openConversation(conversationId) {
            if (this.state.streaming) {
                UI.toast('正在回答中，先等一下');
                return;
            }
            try {
                const messages = await Api.messages(conversationId);
                this.state.conversationId = conversationId;
                this.resetMessages();
                (messages || []).forEach((m) => {
                    if (m.role === 'user') {
                        this.appendUserBubble(m.content);
                    } else {
                        this.appendAiBubble(m.content, m.costMs);
                    }
                });
                this.setConvHint(conversationId);
                this.loadConversations();
                this.scrollToBottom();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        newChat() {
            this.state.conversationId = null;
            this.setAdvisorMode(false);
            this.resetMessages();
            this.clearTraces();
            this.setConvHint(null);
            this.loadConversations();
            this.el.input.focus();
        },

        setConvHint() {
            // 底部会话提示已移除，会话变化时仍同步刷新头部状态。
            this.renderHead();
        },

        todayText() {
            const d = new Date();
            const pad = (n) => String(n).padStart(2, '0');
            return d.getFullYear() + '.' + pad(d.getMonth() + 1) + '.' + pad(d.getDate());
        },

        /* ---------------- 消息渲染 ---------------- */
        resetMessages() {
            this.el.messages.innerHTML = `
                <div class="day-divider"><span>TODAY · ${this.todayText()}</span></div>
                <div class="empty" id="chatEmpty">
                    <div class="empty-icon">
                        <svg viewBox="0 0 24 24" aria-hidden="true">
                            <path d="M12 3.4 20.6 12 12 20.6 3.4 12z"/>
                            <circle cx="12" cy="12" r="2.1"/>
                        </svg>
                    </div>
                    <span class="empty-kicker"><i></i>AI SERVICE / LIVE CONTEXT</span>
                    <h3>Every conversation,<br><span>in one clear view.</span></h3>
                    <div class="suggest" id="suggestList"></div>
                </div>`;
            // 常用提问：集中存在 suggestions.js，每次进新会话随机抽 4 条
            if (window.Suggestions) Suggestions.render(this.el.messages.querySelector('#suggestList'));
        },

        hideEmpty() {
            const empty = document.getElementById('chatEmpty');
            if (empty) empty.remove();
        },

        aiAvatarSvg() {
            return '<svg class="avatar-bot" viewBox="0 0 20 20" aria-hidden="true">'
                + '<path d="M10 2.4v2.2"/>'
                + '<circle cx="10" cy="2.2" r=".85"/>'
                + '<rect x="4.1" y="4.8" width="11.8" height="10.4" rx="3.1"/>'
                + '<circle cx="7.6" cy="9.6" r="1.05"/>'
                + '<circle cx="12.4" cy="9.6" r="1.05"/>'
                + '<path d="M7.7 13h4.6"/>'
                + '<path d="M4.1 9.4H2.6M17.4 9.4h-1.5"/>'
                + '</svg>';
        },

        appendUserBubble(text) {
            this.hideEmpty();
            const wrap = document.createElement('div');
            wrap.className = 'msg msg-user';
            wrap.innerHTML = '<div class="msg-body"><div class="bubble"></div><div class="msg-meta">'
                + UI.fmtTime(new Date()) + '</div></div>';
            wrap.querySelector('.bubble').textContent = text;
            this.el.messages.appendChild(wrap);
            this.scrollToBottom();
        },

        appendAiBubble(text, costMs) {
            this.hideEmpty();
            const wrap = document.createElement('div');
            wrap.className = 'msg msg-ai';
            wrap.innerHTML = '<div class="avatar" aria-hidden="true">' + Chat.aiAvatarSvg() + '</div>'
                + '<div class="msg-body">'
                + '<div class="bubble"></div>'
                + '</div></div>';
            wrap.querySelector('.bubble').textContent = text;
            this.el.messages.appendChild(wrap);
            this.scrollToBottom();
        },

        /** 创建一条「正在生成」的 AI 消息，返回操作句柄 */
        createStreamingBubble(mode, advisor) {
            this.hideEmpty();
            const wrap = document.createElement('div');
            wrap.className = 'msg msg-ai';
            wrap.innerHTML = '<div class="avatar" aria-hidden="true">' + Chat.aiAvatarSvg() + '</div>'
                + '<div class="msg-body">'
                + '  <div class="bubble"><span class="typing"><i></i><i></i><i></i></span></div>'
                + '</div>';
            this.el.messages.appendChild(wrap);
            this.scrollToBottom();

            const bubble = wrap.querySelector('.bubble');
            let textNode = null;
            let caret = null;
            let started = false;
            let hasCard = false;

            return {
                addTool() {
                    // 工具轨迹不再挂在气泡下方，只累加计数并刷新右侧指标
                    Chat.state.toolCount += 1;
                    Chat.updateStats(Chat.state.toolCount, null, null);
                },
                /** 导购结构化结果：卡片挂在气泡下方，文字摘要仍然走 appendText */
                setAdvisor(payload) {
                    const box = AdvisorCard.render(payload);
                    if (!box) return;
                    hasCard = true;
                    wrap.classList.add('msg-advisor');
                    wrap.querySelector('.msg-body').appendChild(box);
                    if (!started) bubble.innerHTML = '';
                    Chat.scrollToBottom();
                },
                appendText(chunk) {
                    if (!started) {
                        started = true;
                        bubble.innerHTML = '';
                        textNode = document.createTextNode('');
                        caret = document.createElement('span');
                        caret.className = 'caret';
                        bubble.appendChild(textNode);
                        bubble.appendChild(caret);
                    }
                    textNode.nodeValue += chunk;
                    Chat.scrollToBottom();
                },
                finish(costMs, chars, note) {
                    if (caret) caret.remove();
                    if (!started) {
                        // 卡片已经承担了信息，不要再补一句「模型没有返回内容」
                        if (hasCard) bubble.remove();
                        else bubble.textContent = '（模型没有返回内容）';
                    }
                    Chat.scrollToBottom();
                },
                fail(message) {
                    if (caret) caret.remove();
                    bubble.innerHTML = '<span style="color:#b42318">⚠ ' + UI.escapeHtml(message) + '</span>';
                    Chat.scrollToBottom();
                }
            };
        },

        /* ---------------- 发送 ---------------- */
        /** @param opts {advisor?: boolean, productId?: string|number} 卡片按钮与示例问句用 */
        async send(opts) {
            const text = this.el.input.value.trim();
            if (!text) return;
            if (this.state.streaming) return;
            if (!this.state.customerId) {
                UI.toast('请先选择客户', 'error');
                return;
            }

            const opt = opts || {};
            const intent = this.resolveIntent(text, opt);
            const mode = this.state.mode;
            this.el.input.value = '';
            this.autoResize();
            this.updateCounter();
            this.appendUserBubble(text);

            const node = this.createStreamingBubble(mode, intent === 'advisor');
            this.state.streaming = true;
            this.state.toolCount = 0;
            this.state.traceId = null;
            this.setSendDisabled(true);
            this.setModeDisabled(true);
            this.setStopVisible(mode === 'stream');   // 只有流式能中途停
            this.clearTraces();

            const preferred = window.Settings && Settings.preferredAgent
                ? Settings.preferredAgent()
                : null;

            const payload = {
                customerId: this.state.customerId,
                conversationId: this.state.conversationId,
                message: text,
                intent: intent
            };
            if (opt.productId) payload.productId = Number(opt.productId);

            try {
                // 指定了智能体 → 走 /api/agent/invoke（无 SSE，统一按同步渲染）
                if (preferred) {
                    await this.sendViaAgent(text, preferred, node);
                } else if (mode === 'sync') {
                    await this.sendSync(payload, node);
                } else {
                    await this.sendStream(payload, node);
                }
            } catch (e) {
                node.fail(e.message);
                UI.toast(e.message, 'error');
            } finally {
                this.state.streaming = false;
                this.state.traceId = null;
                this.setSendDisabled(false);
                this.setModeDisabled(false);
                this.setStopVisible(false);
            }
        },

        setStopVisible(visible) {
            this.el.stopBtn.hidden = !visible;
            this.el.sendBtn.hidden = visible;
        },

        /** 停止生成：告诉服务端 dispose 掉这一轮的订阅 */
        async stop() {
            if (!this.state.streaming) return;
            const traceId = this.state.traceId;
            if (!traceId) {
                UI.toast('还没拿到本轮 traceId，请稍等一下再点', 'error');
                return;
            }
            this.el.stopBtn.disabled = true;
            try {
                const ok = await Api.cancelStream(traceId);
                UI.toast(ok ? '已停止生成' : '这一轮已经结束了', ok ? '' : 'error');
            } catch (e) {
                UI.toast(e.message, 'error');
            } finally {
                this.el.stopBtn.disabled = false;
            }
        },

        /** 流式：SSE 逐个 delta 追加文本；导购轮次多一个 advisor 事件（结构化结果） */
        async sendStream(payload, node) {
            await Api.streamChat(
                payload,
                {
                    meta: (d) => {
                        this.state.conversationId = d.conversationId;
                        this.state.traceId = d.traceId;
                        this.setConvHint(d.conversationId);
                    },
                    tool: (d) => {
                        node.addTool(d);
                    },
                    advisor: (d) => node.setAdvisor(d),
                    delta: (d) => node.appendText(d.content || ''),
                    done: (d) => {
                        node.finish(d.costMs, d.chars);
                        this.updateStats(this.state.toolCount, d.costMs, d.chars, d.usage);
                        this.loadConversations();
                    },
                    canceled: (d) => {
                        node.finish(d.costMs, d.chars, '已停止');
                        this.updateStats(this.state.toolCount, d.costMs, d.chars, null);
                        this.loadConversations();
                    },
                    error: (d) => {
                        node.fail(d.message || 'AI 调用失败');
                        UI.toast(d.message || 'AI 调用失败', 'error');
                        this.loadConversations();
                    }
                }
            );
        },

        /** 同步：一次拿完整答案，工具轨迹与导购卡片随响应一起返回 */
        async sendSync(payload, node) {
            const reply = await Api.chat(payload);

            this.state.conversationId = reply.conversationId;
            this.setConvHint(reply.conversationId);

            const answer = reply.answer || '';
            (reply.toolTraces || []).forEach((trace) => {
                node.addTool(trace);
            });

            if (reply.advisor) node.setAdvisor(reply.advisor);
            node.appendText(answer);
            node.finish(reply.costMs, answer.length);
            this.updateStats(this.state.toolCount, reply.costMs, answer.length, reply.usage);
            this.loadConversations();
        },

        /**
         * 指定智能体：POST /api/agent/invoke
         * 不走会话落库流，答案仍画在同一条气泡里；steps 当工具轨迹展示。
         */
        async sendViaAgent(text, preferredAgent, node) {
            const reply = await Api.agentInvoke({
                input: text,
                sessionId: this.state.conversationId || undefined,
                preferredAgent: preferredAgent,
                context: {
                    customerId: this.state.customerId,
                    channel: 'web'
                }
            });

            if (!reply || reply.success === false) {
                const msg = (reply && (reply.errorMessage || reply.answer)) || '智能体调用失败';
                throw new Error(msg);
            }

            const answer = reply.answer || '';
            (reply.steps || []).forEach((step) => {
                node.addTool({
                    name: step.name || step.step || preferredAgent,
                    status: step.status || 'OK',
                    detail: step.detail || step.message || ''
                });
            });

            if (reply.agentId || reply.agentName) {
                node.addTool({
                    name: 'route',
                    status: 'OK',
                    detail: (reply.agentName || reply.agentId)
                        + (reply.route && reply.route.reason ? ' · ' + reply.route.reason : '')
                });
            }

            node.appendText(answer);
            node.finish(reply.costMs || 0, answer.length);
            this.updateStats(this.state.toolCount, reply.costMs || 0, answer.length, null);
        },

        onAgentChanged() {
            if (window.Settings && typeof Settings.fillComposerSelect === 'function') {
                Settings.fillComposerSelect();
            }
        },

        setSendDisabled(disabled) {
            this.el.sendBtn.disabled = disabled;
            const label = disabled ? '正在生成回答' : '发送消息';
            this.el.sendBtn.setAttribute('aria-label', label);
            this.el.sendBtn.title = label;
        },

        /* ---------------- 实时指标 ---------------- */
        clearTraces() {
            this.state.toolCount = 0;
            this.updateStats(0, 0, 0);
        },

        updateStats(tools, cost, chars, usage) {
            if (tools != null && this.el.statToolCount) this.el.statToolCount.textContent = tools;
            if (cost != null && this.el.statCost) this.el.statCost.textContent = cost + ' ms';
            if (chars != null && this.el.statChars) this.el.statChars.textContent = chars;
            if (this.el.statTokens) {
                // 模型没返回 usage 时显示 —，别显示 0 让人以为免费
                this.el.statTokens.textContent = usage ? usage.totalTokens : '—';
                this.el.statTokens.title = usage
                    ? '总计 ' + usage.totalTokens + '（输入 ' + usage.promptTokens + ' / 输出 ' + usage.completionTokens + '）'
                    : '模型未返回 usage';
            }
        },

        /* ---------------- 订单 ---------------- */
        async loadOrders() {
            if (!this.state.customerId) return;
            try {
                const orders = await Api.orders(this.state.customerId);
                this.renderOrders(orders || []);
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        renderOrders(orders) {
            const box = this.el.orderList;
            box.innerHTML = '';
            if (!orders.length) {
                box.innerHTML = '<div class="empty-mini">该客户暂无订单</div>';
                return;
            }
            orders.forEach((order) => {
                const card = document.createElement('div');
                card.className = 'order-card';
                card.innerHTML = '<div class="order-top">'
                    + '  <span class="order-name">' + UI.escapeHtml(order.productName) + '</span>'
                    + '</div>'
                    + '<div class="order-no">' + UI.escapeHtml(order.orderNo) + '</div>'
                    + '<div class="order-foot">'
                    + '  <span>' + UI.label('orderStatus', order.status) + '</span>'
                    + '  <span class="order-amount">' + UI.money(order.amount) + '</span>'
                    + '</div>';
                card.addEventListener('click', () => {
                    this.el.input.value = '我的订单 ' + order.orderNo + ' 现在什么状态？';
                    this.el.input.focus();
                    this.autoResize();
                });
                box.appendChild(card);
            });
        },

        /* ---------------- 工具 ---------------- */
        autoResize() {
            const el = this.el.input;
            el.style.height = 'auto';
            el.style.height = Math.min(el.scrollHeight, 132) + 'px';
        },

        /**
         * 把外部文本放进输入框（提示词库用）。
         * 只填不发：客户大概率还想补两句，直接发出去反而要撤回重写。
         */
        fillInput(text) {
            const value = String(text == null ? '' : text);
            this.el.input.value = value;
            this.autoResize();
            this.updateCounter();
            this.el.input.focus();
            // 光标放末尾，接着打字就是续写
            const end = value.length;
            this.el.input.setSelectionRange(end, end);
        },

        scrollToBottom() {
            this.el.messages.scrollTop = this.el.messages.scrollHeight;
        }
    };

    window.Chat = Chat;
})();
