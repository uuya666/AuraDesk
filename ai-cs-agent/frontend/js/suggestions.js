/**
 * 常用提问（空白态建议区）。
 *
 * 这里集中存 10 条常用问法，每次进入新会话随机抽 4 条展示，避免每次都是固定几句。
 * 条目说明：
 *   - q        点击后发送给 AI 的文本
 *   - advisor  标 1 表示这句话是「找货」语义，发出去走导购，别被普通对话接走
 *
 * 「我的订单到哪了」这类需要客户给订单号或商品名的，文案里就带上引导，
 * 让 AI 知道「没给订单号/商品名就先问一句」，而不是拿着空问题瞎猜。
 */
(function () {
    const QUESTIONS = [
        { q: '早上能自动煮咖啡的机器，2000 以内', advisor: 1 },
        { q: '通勤用，1000 左右的降噪耳机有什么推荐', advisor: 1 },
        { q: '想给爸妈买个能泡脚的，五百以内，别太大', advisor: 1 },
        { q: '我的订单到哪了？可以给我订单号或商品名，我帮你查' },
        { q: '七天无理由退货，运费谁承担？' },
        { q: '退款一般几天能到账？' },
        { q: '咖啡机出水有异味，我要投诉换货' },
        { q: '逾期一天还能取消订单吗？' },
        { q: '发票怎么开，多久能开出来？' },
        { q: '这个商品支持以旧换新吗？' }
    ];

    const Suggestions = {
        /** 从 10 条里随机抽 4 条（每次进入新会话都会换一批） */
        sample(count) {
            const pool = QUESTIONS.slice();
            const picked = [];
            while (pool.length && picked.length < count) {
                const index = Math.floor(Math.random() * pool.length);
                picked.push(pool.splice(index, 1)[0]);
            }
            return picked;
        },

        /** 把抽出来的条目画进空白态的建议区 */
        render(container) {
            const box = container || document.getElementById('suggestList');
            if (!box) return;
            const items = this.sample(4);
            box.innerHTML = items.map((item) => {
                const advisor = item.advisor ? ' data-advisor="1"' : '';
                const text = this.esc(item.q);
                return '<button data-q="' + text + '"' + advisor + '>' + text + '</button>';
            }).join('');
        },

        esc(text) {
            return String(text == null ? '' : text)
                .replace(/&/g, '&amp;')
                .replace(/</g, '&lt;')
                .replace(/>/g, '&gt;')
                .replace(/"/g, '&quot;');
        }
    };

    window.Suggestions = Suggestions;
})();
