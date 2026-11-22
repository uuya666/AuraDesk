/**
 * 对话内导购卡片：把导购接口的结构化结果画成商品卡 / 购买方案。
 *
 * 这里只管两件事——判断这句话该不该走导购、把返回的数据画出来。
 * 不发请求、不碰会话状态（那些在 chat.js 里），所以它可以在任何气泡里复用。
 * 独立页面的布局样式已随页面删除，卡片样式仍沿用 .advisor-* 一套，视觉不变。
 */
(function () {
    // 明确在「找货」的说法。宁可少收，也不要收「推荐一下怎么退货」这种。
    const SHOPPING_RE = /(想买|要买|买个|买台|买一|买只|求推荐|推荐|有什么好|哪款|哪个好|挑一|选一|预算|左右|以内|送人|送长辈|送爸妈|送朋友|导购|想找|找一款|对比|性价比)/;
    // 售后 / 政策 / 订单类：命中就走普通对话（知识库 + 工具），不进导购
    const SERVICE_RE = /(退货|退款|换货|物流|快递|发货|订单|发票|保修|质保|投诉|工单|到账|签收|售后|运费)/;
    // 在导购里「接着改条件」的说法：模式开着的时候靠它判断要不要继续找货
    const FOLLOWUP_RE = /(元|块|预算|便宜|贵|换|别的|其他|另一|还有|有货|库存|再|更|颜色|尺寸|款|第[一二三四五1-5]件)/;
    // 客套话：模式开着也别拿它去检索，否则一句「谢谢」会触发一次无意义的推荐
    const SMALLTALK_RE = /^(谢谢|多谢|好的|好|嗯+|哦+|ok|可以|行|知道了|明白了|收到|不用了|再见|拜拜)[。!！~，, ]*$/i;

    const STATUS_TEXT = {
        OK: '找到匹配商品',
        RELAXED: '放宽条件后找到',
        EMPTY: '没有完全匹配',
        DEGRADED: '语义检索不可用',
        FAILED: '导购暂时不可用'
    };

    function esc(value) {
        return UI.escapeHtml(value == null ? '' : String(value));
    }

    function list(value) {
        return Array.isArray(value) ? value : [];
    }

    /** 匹配度 → 颜色：80 以上绿、60 以上金、其余红，与页面原有口径一致 */
    function ringColor(percent) {
        if (percent >= 80) return 'var(--ok)';
        if (percent >= 60) return 'var(--warn)';
        return 'var(--danger)';
    }

    function chips(need) {
        if (!need) return '';
        const items = [];
        if (need.category) items.push('<span class="advisor-chip is-cat"><b>品类</b>' + esc(need.category) + '</span>');
        if (need.budgetText) items.push('<span class="advisor-chip"><b>预算</b>' + esc(need.budgetText) + '</span>');
        list(need.keywords).slice(0, 3).forEach((k) => {
            items.push('<span class="advisor-chip">' + esc(k) + '</span>');
        });
        if (need.scene) items.push('<span class="advisor-chip"><b>场景</b>' + esc(need.scene) + '</span>');
        list(need.excludes).forEach((x) => {
            items.push('<span class="advisor-chip is-exclude">不要 ' + esc(x) + '</span>');
        });
        return items.length ? '<div class="advisor-chips">' + items.join('') + '</div>' : '';
    }

    function banner(vo) {
        const status = vo.status || 'OK';
        const total = vo.total || 0;
        let tone = 'is-ok';
        if (status === 'RELAXED') tone = 'is-relaxed';
        else if (status === 'EMPTY' || status === 'DEGRADED' || status === 'FAILED') tone = 'is-warn';

        const title = STATUS_TEXT[status] || '推荐结果';
        let head = title;
        if (status === 'OK') head = '找到 ' + total + ' 件匹配商品';
        else if (status === 'RELAXED') head = '放宽条件后找到 ' + total + ' 件';

        // OK 时后端也会带一句 notice，内容和标题重复，客户不需要看两遍
        const notice = vo.notice && status !== 'OK'
            ? '<span>' + esc(vo.notice) + '</span>' : '';
        const suggestions = list(vo.suggestions);
        const suggestHtml = suggestions.length
            ? '<ul class="advisor-banner-suggest">' + suggestions.slice(0, 3).map((s) =>
                '<li><button type="button" class="adv-suggest-btn" data-q="' + esc(s) + '" data-advisor="1">'
                + esc(s) + '</button></li>').join('') + '</ul>'
            : '';

        return '<div class="advisor-banner ' + tone + '"><div class="advisor-banner-body">'
            + '<strong>' + esc(head) + '</strong>' + notice + suggestHtml
            + '</div></div>';
    }

    function card(item, index) {
        const percent = item.matchPercent == null ? 0 : item.matchPercent;
        // 后端会把品类也塞进 attributes（「分类：影音数码 / 耳机音箱 / 真无线耳机」），
        // 标题旁已经写了品类，这里过滤掉，避免同一条信息出现两次
        const attrs = list(item.attributes).filter((a) => {
            const text = String(a || '');
            return !text.startsWith('分类：') && text !== item.category;
        });
        const reasons = list(item.reasons);
        const warnings = list(item.warnings);
        const fallback = item.fallback === true;

        const attrHtml = attrs.length
            ? '<div class="advisor-attrs">' + attrs.slice(0, 6).map((a) =>
                '<span class="advisor-attr">' + esc(a) + '</span>').join('') + '</div>'
            : '';
        const reasonHtml = reasons.length
            ? '<ul class="advisor-reasons">' + reasons.slice(0, 3).map((r) =>
                '<li>' + esc(r) + '</li>').join('') + '</ul>'
            : '';
        const warnHtml = warnings.length
            ? '<div class="advisor-warnings">' + warnings.slice(0, 3).map((w) =>
                '<span class="advisor-warn-item">' + esc(w) + '</span>').join('') + '</div>'
            : '';

        const rank = String(item.rank || index + 1).padStart(2, '0');
        const price = item.priceText || (item.price != null ? '¥' + Number(item.price).toFixed(2) : '价格待确认');
        const buyBtn = item.productId != null && !fallback
            ? '<button type="button" class="advisor-card-btn" data-buy="' + esc(item.productId)
                + '" data-name="' + esc(item.name) + '">核对库存 · 出购买方案</button>'
            : '';

        return '<article class="advisor-card' + (index === 0 ? ' is-top' : '') + (fallback ? ' is-fallback' : '') + '">'
            + '<div class="advisor-rank">' + rank + '</div>'
            + '<div class="advisor-card-main">'
            + '  <div class="advisor-card-title">'
            + '    <h3>' + esc(item.name) + '</h3>'
            + '    <span class="advisor-price">' + esc(price) + '</span>'
            + (item.category ? '<span class="advisor-card-cat">' + esc(item.category) + '</span>' : '')
            + '  </div>'
            + attrHtml + reasonHtml + warnHtml
            + (buyBtn ? '<div class="advisor-card-actions">' + buyBtn + '</div>' : '')
            + '</div>'
            + '<div class="advisor-score">'
            + '  <div class="match-ring' + (fallback ? ' is-fallback' : '') + '"'
            + '       style="--p:' + percent + ';--ring:' + ringColor(percent) + '">'
            + '    <b>' + (fallback ? '兜底' : percent + '<i>%</i>') + '</b>'
            + '  </div>'
            + '  <div class="advisor-score-label">' + (fallback ? '参考' : '匹配度') + '</div>'
            + '</div>'
            + '</article>';
    }

    /** 筛选过程：默认收起，客户不关心，但被问到「为什么是这几件」时能拿出来 */
    function stages(vo) {
        const steps = list(vo.stages);
        if (!steps.length) return '';
        const lis = steps.map((s) => {
            const miss = s.kept === 0;
            return '<li class="' + (miss ? 'is-miss' : 'is-hit') + '">'
                + '<strong>' + esc(s.name) + '<em>' + (s.candidates || 0) + ' → ' + (s.kept || 0) + '</em></strong>'
                + (s.note ? esc(s.note) : '')
                + '</li>';
        }).join('');
        return '<details class="adv-foot"><summary>查看筛选过程（' + steps.length + ' 步）</summary>'
            + '<ul class="advisor-stages">' + lis + '</ul></details>';
    }

    function renderRecommend(vo) {
        const items = list(vo.items);
        const body = items.length
            ? '<div class="advisor-list">' + items.map(card).join('') + '</div>'
            : '';
        return '<div class="adv-cards">' + chips(vo.need) + banner(vo) + body + stages(vo) + '</div>';
    }

    /** 购买方案：只出「待确认」的单子，不代替结算台下单 */
    function renderPurchase(plan) {
        if (!plan || plan.found === false) {
            return '<div class="adv-cards"><div class="adv-plan">'
                + '<div class="adv-plan-head"><span>购买方案</span><em>未匹配到商品</em></div>'
                + '<p class="adv-plan-note">没听出是哪件商品。可以说商品名，或者先让我推荐几件。</p>'
                + '</div></div>';
        }

        const qty = plan.quantity == null ? 1 : plan.quantity;
        const unit = plan.unit ? ' ' + esc(plan.unit) : '';
        const money = (v) => (v == null ? '—' : '¥' + Number(v).toFixed(2));

        let stockLine;
        if (plan.onSale === false) {
            stockLine = '<span class="adv-plan-flag is-bad">已下架，暂时不能下单</span>';
        } else if (plan.stockEnough === false) {
            stockLine = '<span class="adv-plan-flag is-bad">库存 ' + esc(plan.stock) + unit
                + '，不够 ' + esc(qty) + unit + '</span>';
        } else {
            stockLine = '<span class="adv-plan-flag is-ok">库存 ' + esc(plan.stock) + unit + '，够</span>';
        }

        const rows = [
            ['商品', '<b>' + esc(plan.name) + '</b>'],
            ['单价 × 数量', money(plan.unitPrice) + ' × ' + esc(qty) + unit],
            ['合计', '<b class="adv-plan-total">' + money(plan.total) + '</b>']
        ];
        const rowHtml = rows.map((r) => '<div class="adv-plan-row"><span>' + r[0] + '</span><em>' + r[1] + '</em></div>').join('');

        return '<div class="adv-cards"><div class="adv-plan">'
            + '<div class="adv-plan-head"><span>购买方案</span><em>待确认</em></div>'
            + rowHtml
            + '<div class="adv-plan-stock">' + stockLine + '</div>'
            + '<p class="adv-plan-note">这里只核对价格与库存，不生成订单。确认无误后到结算台下单，扣库存与支付在那一步完成。</p>'
            + '</div></div>';
    }

    window.AdvisorCard = {
        /** 是否像在找货：只看说法，不看上下文 */
        looksShopping(text) {
            return SHOPPING_RE.test(String(text || ''));
        },
        /** 是否售后 / 政策 / 订单类：命中优先走普通对话 */
        looksService(text) {
            return SERVICE_RE.test(String(text || ''));
        },
        /** 是否「接着改条件」：模式已开时，只有这类话才继续找货 */
        looksFollowup(text) {
            return FOLLOWUP_RE.test(String(text || ''));
        },
        /** 客套话或空话：不触发检索 */
        isSmallTalk(text) {
            return SMALLTALK_RE.test(String(text || '').trim());
        },
        /** 结构化数据 → 卡片元素；没有可画的内容返回 null */
        render(payload) {
            if (!payload || !payload.mode) return null;
            let html = '';
            if (payload.mode === 'recommend' && payload.recommend) {
                html = renderRecommend(payload.recommend);
            } else if (payload.mode === 'purchase') {
                html = renderPurchase(payload.purchase);
            }
            if (!html) return null;
            const box = document.createElement('div');
            box.className = 'adv-block';
            box.innerHTML = html;
            return box;
        }
    };
})();
