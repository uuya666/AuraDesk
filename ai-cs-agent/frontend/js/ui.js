/**
 * UI 公共能力：Toast、Modal、字典、格式化。
 */
(function () {

    /* ---------------- 全局状态 ---------------- */
    window.Store = {
        dicts: {},
        customers: [],
        customerId: null
    };

    /* ---------------- Toast ---------------- */
    function toast(message, type) {
        const wrap = document.getElementById('toastWrap');
        const el = document.createElement('div');
        el.className = 'toast' + (type ? ' ' + type : '');
        el.textContent = message;
        wrap.appendChild(el);
        setTimeout(() => {
            el.style.transition = 'opacity .25s, transform .25s';
            el.style.opacity = '0';
            el.style.transform = 'translateY(-6px)';
            setTimeout(() => el.remove(), 260);
        }, type === 'error' ? 4200 : 2400);
    }

    /* ---------------- Modal ---------------- */
    const Modal = {
        /**
         * @param {Object} cfg
         * @param {string} cfg.title
         * @param {string} cfg.html      主体 HTML
         * @param {Array}  cfg.buttons   [{label, primary, danger, onClick, keepOpen}]
         * @param {Function} cfg.mount   渲染完成后的回调
         * @param {Function} cfg.onClose 关闭时回调（一次）
         * @param {boolean} cfg.wide     表单字段多时给 760px 宽，默认 580px
         */
        open(cfg) {
            document.getElementById('modalTitle').textContent = cfg.title || '';
            document.getElementById('modal').classList.toggle('is-wide', !!cfg.wide);
            const body = document.getElementById('modalBody');
            body.innerHTML = cfg.html || '';
            Modal._onClose = typeof cfg.onClose === 'function' ? cfg.onClose : null;

            const foot = document.getElementById('modalFoot');
            foot.innerHTML = '';

            (cfg.buttons || []).forEach((btn) => {
                const b = document.createElement('button');
                b.textContent = btn.label;
                b.className = btn.primary ? 'btn-primary' : 'btn-ghost';
                if (btn.danger) {
                    b.className = 'btn-primary';
                    b.style.background = '#f04438';
                    b.style.boxShadow = 'none';
                }
                if (btn.left) b.classList.add('is-left');
                if (btn.id) b.id = btn.id;
                b.addEventListener('click', async () => {
                    // 没配 onClick 的按钮（「取消」这类）默认就是关闭，别让它点了没反应
                    if (!btn.onClick) {
                        Modal.close();
                        return;
                    }
                    b.disabled = true;
                    try {
                        const keep = await btn.onClick();
                        // keepOpen / 返回 true：留在弹窗；否则关闭
                        if (btn.keepOpen || keep) return;
                        Modal.close();
                    } finally {
                        b.disabled = false;
                    }
                });
                foot.appendChild(b);
            });

            document.getElementById('modalMask').classList.add('open');
            if (cfg.mount) cfg.mount(body, foot);
        },

        close() {
            const onClose = Modal._onClose;
            Modal._onClose = null;
            document.getElementById('modalMask').classList.remove('open');
            document.getElementById('modal').classList.remove('is-wide');
            document.getElementById('modalBody').innerHTML = '';
            document.getElementById('modalFoot').innerHTML = '';
            if (onClose) {
                try { onClose(); } catch (e) { /* ignore */ }
            }
        }
    };

    function confirmDialog(title, message, okLabel) {
        return new Promise((resolve) => {
            Modal.open({
                title,
                html: '<p class="confirm-message">' + message + '</p>',
                buttons: [
                    { label: '取消', onClick: () => resolve(false) },
                    {
                        label: okLabel || '确定',
                        danger: true,
                        onClick: () => {
                            resolve(true);
                        }
                    }
                ]
            });
        });
    }

    /* ---------------- 字典 / 格式化 ---------------- */
    function label(group, code) {
        const dict = Store.dicts[group];
        if (!dict) return code || '—';
        return dict[code] || code || '—';
    }

    const STATUS_CLASS = {
        PENDING: 'tag-pending',
        PROCESSING: 'tag-processing',
        RESOLVED: 'tag-resolved',
        CLOSED: 'tag-closed'
    };

    const PRIORITY_CLASS = {
        LOW: 'tag-low',
        MEDIUM: 'tag-medium',
        HIGH: 'tag-high',
        URGENT: 'tag-urgent'
    };

    function statusTag(code) {
        return '<span class="tag ' + (STATUS_CLASS[code] || '') + '">' + label('ticketStatus', code) + '</span>';
    }

    function priorityTag(code) {
        return '<span class="tag ' + (PRIORITY_CLASS[code] || '') + '">' + label('ticketPriority', code) + '</span>';
    }

    /* 订单 / 物流 / 商品的状态色，复用已有 tag-* 类，不新增颜色 */
    const ORDER_TAG = {
        PAID: 'tag-pending',
        SHIPPED: 'tag-processing',
        DELIVERED: 'tag-resolved',
        COMPLETED: 'tag-closed',
        REFUNDING: 'tag-urgent'
    };

    const LOGISTICS_TAG = {
        PENDING: 'tag-pending',
        IN_TRANSIT: 'tag-processing',
        DELIVERED: 'tag-resolved',
        RETURNING: 'tag-urgent'
    };

    const PRODUCT_TAG = {
        ON_SALE: 'tag-resolved',
        OFF_SHELF: 'tag-closed'
    };

    /** 订单状态标签。注意不要用 statusTag，它只认工单状态，会把 PAID 原样吐出来 */
    function orderStatusTag(code) {
        return '<span class="tag ' + (ORDER_TAG[code] || '') + '">' + label('orderStatus', code) + '</span>';
    }

    function logisticsStatusTag(code) {
        if (!code) return '—';
        return '<span class="tag ' + (LOGISTICS_TAG[code] || '') + '">' + label('logisticsStatus', code) + '</span>';
    }

    function productStatusTag(code) {
        return '<span class="tag ' + (PRODUCT_TAG[code] || '') + '">' + label('productStatus', code) + '</span>';
    }

    /** 用户等级标签：VIP 用暖色，普通用户压暗，一眼分得出重点客户 */
    function levelTag(level) {
        const vip = String(level || '').toUpperCase() === 'VIP';
        return '<span class="tag ' + (vip ? 'tag-high' : 'tag-closed') + '">'
            + label('customerLevel', level) + '</span>';
    }

    /** 分类的启用/停用标签，入参是 1 / 0 */
    function enabledTag(enabled) {
        const on = Number(enabled) === 1;
        return '<span class="tag ' + (on ? 'tag-resolved' : 'tag-closed') + '">' + (on ? '启用' : '停用') + '</span>';
    }

    /** 时间显示：今天只显示时分，其它显示月-日 时:分 */
    function fmtTime(value) {
        if (!value) return '—';
        const d = value instanceof Date ? value : new Date(String(value).replace(/-/g, '/'));
        if (isNaN(d.getTime())) return String(value);
        const now = new Date();
        const sameDay = d.toDateString() === now.toDateString();
        const pad = (n) => String(n).padStart(2, '0');
        if (sameDay) return pad(d.getHours()) + ':' + pad(d.getMinutes());
        if (d.getFullYear() === now.getFullYear()) {
            return (d.getMonth() + 1) + '-' + d.getDate() + ' ' + pad(d.getHours()) + ':' + pad(d.getMinutes());
        }
        return value;
    }

    function fmtDateTime(value) {
        return value ? String(value) : '—';
    }

    function escapeHtml(text) {
        return String(text == null ? '' : text)
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;');
    }

    function money(value) {
        if (value == null) return '—';
        return '¥' + Number(value).toFixed(2);
    }

    /** 从字典生成 select 选项 */
    function dictOptions(group, placeholder) {
        let html = placeholder ? '<option value="">' + placeholder + '</option>' : '';
        const dict = Store.dicts[group] || {};
        Object.keys(dict).forEach((code) => {
            html += '<option value="' + code + '">' + dict[code] + '</option>';
        });
        return html;
    }

    /**
     * 头像的 HTML：有 avatar 就是 <img>，没有就是名字首字 <span>（默认头像）。
     * 只认 http(s) 与站内相对路径，防止字段里塞 javascript: 之类的伪协议。
     */
    function avatarHtml(user, fallback) {
        const url = user && user.avatar ? String(user.avatar).trim() : '';
        if (url && (/^https?:\/\//i.test(url) || url.charAt(0) === '/')) {
            return '<img src="' + escapeHtml(url).replace(/"/g, '&quot;') + '" alt="">';
        }
        const initial = ((user && user.name) || fallback || '?').trim().slice(0, 1);
        return '<span>' + escapeHtml(initial) + '</span>';
    }

    /**
     * 画头像：顶栏、右侧客户卡、个人资料弹窗都走这里，免得几处判断不一致。
     */
    function paintAvatar(node, user, fallback) {
        if (!node) return;
        node.innerHTML = avatarHtml(user, fallback);
    }

    window.UI = {
        toast,
        Modal,
        confirmDialog,
        label,
        statusTag,
        priorityTag,
        orderStatusTag,
        logisticsStatusTag,
        productStatusTag,
        enabledTag,
        levelTag,
        fmtTime,
        fmtDateTime,
        escapeHtml,
        money,
        dictOptions,
        avatarHtml,
        paintAvatar
    };
})();
