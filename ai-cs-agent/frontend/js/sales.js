/**
 * 每日售货：按天汇总 + 点行展开当天明细 + 导出 Excel。
 *
 * 口径与后端 SalesReportServiceImpl 一致（页面标题也写了同一句话）：
 * 售货 = 已付款/已发货/已签收/已完成/退款中，按支付时间归日，退款中单列不进净额。
 * 这里不做任何二次计算，数字全部取后端返回值，避免两边算法漂移。
 */
(function () {
    /** yyyy-MM-dd（本地时区，不能用 toISOString，跨时区会差一天） */
    function fmt(date) {
        const pad = (n) => String(n).padStart(2, '0');
        return date.getFullYear() + '-' + pad(date.getMonth() + 1) + '-' + pad(date.getDate());
    }

    function money(value) {
        return '¥' + Number(value || 0).toLocaleString('zh-CN', {
            minimumFractionDigits: 2,
            maximumFractionDigits: 2
        });
    }

    /** 刻度步长取 1/2/2.5/5 × 10^n，轴上才不会冒出 37.4 这种数 */
    function niceStep(raw) {
        if (!(raw > 0)) return 1;
        const base = Math.pow(10, Math.floor(Math.log10(raw)));
        const n = raw / base;
        const pick = n <= 1 ? 1 : n <= 2 ? 2 : n <= 2.5 ? 2.5 : n <= 5 ? 5 : 10;
        return pick * base;
    }

    /** 轴上的金额缩写：过万走「万」，否则取整 */
    function axisMoney(v) {
        if (v >= 10000) {
            const w = v / 10000;
            return (w >= 10 ? w.toFixed(0) : w.toFixed(1)) + '万';
        }
        return String(Math.round(v));
    }

    /** 给颜色加透明度：主题变量可能是 #hex 也可能是 rgba()，两种都要吃得下 */
    function withAlpha(color, alpha) {
        const c = String(color || '').trim();
        if (c.charAt(0) === '#') {
            const hex = c.length === 4
                ? '#' + c[1] + c[1] + c[2] + c[2] + c[3] + c[3]
                : c;
            const n = parseInt(hex.slice(1), 16);
            return 'rgba(' + ((n >> 16) & 255) + ',' + ((n >> 8) & 255) + ',' + (n & 255) + ',' + alpha + ')';
        }
        if (/^rgba?\(/i.test(c)) {
            return c.replace(/^rgba?\(([^)]+)\)$/i, (m, body) =>
                'rgba(' + body.split(',').slice(0, 3).join(',') + ',' + alpha + ')');
        }
        return c;
    }

    const SANS = '"PingFang SC", "Microsoft YaHei", "Noto Sans SC", sans-serif';

    /**
     * 折线要走曲线：Catmull-Rom 转三次贝塞尔（张力 1/6）。
     * 曲线会在拐点处轻微过冲，调用方把绘制区 clip 住，别让线飞出坐标框。
     */
    function smoothPath(ctx, pts) {
        ctx.moveTo(pts[0].x, pts[0].y);
        for (let i = 0; i < pts.length - 1; i++) {
            const p0 = pts[i - 1] || pts[i];
            const p1 = pts[i];
            const p2 = pts[i + 1];
            const p3 = pts[i + 2] || p2;
            ctx.bezierCurveTo(
                p1.x + (p2.x - p0.x) / 6, p1.y + (p2.y - p0.y) / 6,
                p2.x - (p3.x - p1.x) / 6, p2.y - (p3.y - p1.y) / 6,
                p2.x, p2.y
            );
        }
    }

    const Sales = {
        state: {
            start: '',
            end: '',
            rows: [],
            totals: null,
            open: {},
            detailCache: {},
            busy: false
        },

        /** 统计粒度：day / week / month / year，切换后重新拉数据 */
        granularity: 'day',

        init() {
            const quick = document.getElementById('salesQuick');
            if (quick) {
                quick.addEventListener('click', (e) => {
                    const btn = e.target.closest('button[data-days]');
                    if (!btn) return;
                    this.preset(Number(btn.dataset.days));
                });
            }

            const granularity = document.getElementById('salesGranularity');
            if (granularity) {
                granularity.addEventListener('click', (e) => {
                    const btn = e.target.closest('button[data-granularity]');
                    if (!btn || btn.dataset.granularity === this.granularity) return;
                    this.granularity = btn.dataset.granularity;
                    granularity.querySelectorAll('button[data-granularity]').forEach((b) => {
                        b.classList.toggle('is-on', b === btn);
                    });
                    this.state.open = {};
                    this.load();
                });
            }

            ['salesStart', 'salesEnd'].forEach((id) => {
                const input = document.getElementById(id);
                if (input) {
                    input.addEventListener('change', () => {
                        this.state.start = document.getElementById('salesStart').value;
                        this.state.end = document.getElementById('salesEnd').value;
                        this.markQuick(null);
                        this.load();
                    });
                }
            });

            const refresh = document.getElementById('salesRefreshBtn');
            if (refresh) refresh.addEventListener('click', () => this.load());

            const exportBtn = document.getElementById('salesExportBtn');
            if (exportBtn) exportBtn.addEventListener('click', () => this.exportExcel());

            const tbody = document.getElementById('salesTbody');
            if (tbody) {
                // 事件委托：展开按钮和整行点击都走这里，行是动态生成的
                tbody.addEventListener('click', (e) => {
                    const date = e.target.closest('tr[data-date]');
                    if (!date) return;
                    this.toggle(date.dataset.date);
                });
            }

            const tabs = document.getElementById('salesChartTabs');
            if (tabs) {
                tabs.addEventListener('click', (e) => {
                    const btn = e.target.closest('button[data-type]');
                    if (!btn || btn.dataset.type === this.chartType) return;
                    this.chartType = btn.dataset.type;
                    tabs.querySelectorAll('button[data-type]').forEach((b) => {
                        b.classList.toggle('is-on', b === btn);
                    });
                    this.hoverIndex = null;
                    this.syncChartChrome();
                    this.renderChart();
                });
            }

            const chartExport = document.getElementById('salesChartExport');
            if (chartExport) chartExport.addEventListener('click', () => this.chooseChartType());

            this.bindChart();
            this.syncChartChrome();

            this.preset(14, true);
        },

        /** 快捷区间；silent=true 时只填日期不请求（init 阶段等 activate 再拉） */
        preset(days, silent) {
            const end = new Date();
            const start = new Date();
            start.setDate(end.getDate() - Math.max(days - 1, 0));
            if (days === 0) start.setTime(end.getTime());

            this.state.start = fmt(start);
            this.state.end = fmt(end);
            document.getElementById('salesStart').value = this.state.start;
            document.getElementById('salesEnd').value = this.state.end;
            this.markQuick(days);
            this.state.open = {};
            if (!silent) this.load();
        },

        markQuick(days) {
            document.querySelectorAll('#salesQuick button[data-days]').forEach((btn) => {
                btn.classList.toggle('is-on', days != null && Number(btn.dataset.days) === days);
            });
        },

        async load() {
            if (!this.state.start || !this.state.end) return;
            if (this.state.start > this.state.end) {
                UI.toast('开始日期不能晚于结束日期', 'error');
                return;
            }
            try {
                this.setBusy(true);
                const data = await Api.salesDaily(this.state.start, this.state.end, this.granularity);
                this.state.rows = data.rows || [];
                this.state.totals = data.totals;
                this.state.detailCache = {};
                this.state.open = {};
                this.renderStats(data.totals);
                this.renderRows();
                this.hoverIndex = null;
                this.syncChartChrome();
                this.renderChart();
            } catch (e) {
                UI.toast(e.message, 'error');
            } finally {
                this.setBusy(false);
            }
        },

        setBusy(busy) {
            this.state.busy = busy;
            const btn = document.getElementById('salesExportBtn');
            if (btn) {
                btn.disabled = busy;
                btn.textContent = busy ? '查询中…' : '导出 Excel';
            }
        },

        renderStats(t) {
            if (!t) return;
            const cards = [
                { label: '售货单数', value: t.orderCount, cls: '' },
                { label: '售货件数', value: t.quantity, cls: '' },
                { label: '销售额', value: money(t.amount), cls: 'success' },
                { label: '净销售额', value: money(t.netAmount), cls: 'warn' }
            ];
            document.getElementById('salesStatsRow').innerHTML = cards.map((c) =>
                '<div class="stat-card ' + c.cls + '"><span>' + c.label + '</span><b>' + c.value + '</b></div>'
            ).join('');
        },

        /** 图表类型：line / bar / pie，页面上可切换，导出走同一套绘制 */
        chartType: 'line',

        /** 从主题变量取色，换主题时图也跟着变 */
        palette() {
            const css = getComputedStyle(document.documentElement);
            const pick = (name, fallback) => (css.getPropertyValue(name).trim() || fallback);
            return {
                amount: pick('--ok', '#9ee8b2'),
                net: pick('--warn', '#f2d58c'),
                text: pick('--text-3', 'rgba(255,255,255,.45)'),
                text2: pick('--text-2', 'rgba(255,255,255,.72)'),
                grid: pick('--line-soft', 'rgba(255,255,255,.10)'),
                mono: pick('--mono', 'ui-monospace, monospace'),
                slices: ['#f2d58c', '#7fd8c8', '#92b8ff', '#e5a2c5', '#b7dd7c', '#f0a878', '#a99cf0', '#8fd1e8']
            };
        },

        /** 图表 x 轴短标签：日/周=MM-dd，月=yyyy-MM，年=yyyy（date 恒为周期起始日） */
        xLabel(r) {
            const d = String(r.date || '');
            if (this.granularity === 'month') return d.slice(0, 7);
            if (this.granularity === 'year') return d.slice(0, 4);
            return d.slice(5);
        },

        /**
         * 每日趋势：折线（曲线）看走势、柱状看对比、饼状看占比。
         * 三种图共用同一份 rows（后端正序），数字不做二次计算。
         */
        renderChart(hover) {
            const canvas = document.getElementById('salesChart');
            if (!canvas) return;
            const box = canvas.parentElement;
            const w = Math.max(box.clientWidth, 80);
            const h = Math.max(box.clientHeight, 80);
            const dpr = window.devicePixelRatio || 1;
            if (canvas.width !== Math.round(w * dpr) || canvas.height !== Math.round(h * dpr)) {
                canvas.width = Math.round(w * dpr);
                canvas.height = Math.round(h * dpr);
            }
            const ctx = canvas.getContext('2d');
            ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
            ctx.clearRect(0, 0, w, h);

            const p = this.palette();
            const rows = this.state.rows.slice().reverse();   // 后端按日期倒序，画图要正序
            if (!rows.length) {
                ctx.fillStyle = p.text;
                ctx.font = '11px ' + p.mono;
                ctx.textAlign = 'center';
                ctx.textBaseline = 'middle';
                ctx.fillText('这个区间没有售货记录', w / 2, h / 2);
                this.chart = null;
                return;
            }

            const frame = { x: 0, y: 0, w: w, h: h };
            if (this.chartType === 'pie') {
                this.chart = null;          // 饼图没有悬停游标
                this.drawPie(ctx, frame, rows, p, { fs: 10, maxSlices: 6 });
                return;
            }

            const idx = typeof hover === 'number' ? hover : this.hoverIndex;
            this.chart = this.drawSeries(ctx, frame, rows, p, {
                type: this.chartType,
                fs: 10,
                ticks: 4,
                maxLabels: 6,
                hover: idx
            });
        },

        /**
         * 坐标系图（折线 / 柱状）通用绘制。
         * box 是逻辑坐标里的绘图区（页面传整流画布，导出传内边距内的区域），
         * fs 是基准字号，导出的 1600px 图直接放大 fs 即可，不用改别的。
         */
        drawSeries(ctx, box, rows, p, opt) {
            opt = opt || {};
            const bar = opt.type === 'bar';
            const fs = opt.fs || 10;
            const ticks = opt.ticks || 4;
            const padL = opt.padL != null ? opt.padL : Math.round(fs * 4.4);
            const padR = opt.padR != null ? opt.padR : Math.round(fs * 1.5);
            const padT = opt.padT != null ? opt.padT : Math.round(fs * 1.2);
            const padB = opt.padB != null ? opt.padB : Math.round(fs * 2.6);
            const left = box.x + padL;
            const right = box.x + box.w - padR;
            const topY = box.y + padT;
            const bottomY = box.y + box.h - padB;
            const iw = Math.max(right - left, 12);
            const ih = Math.max(bottomY - topY, 12);
            const n = rows.length;

            let peak = 0;
            rows.forEach((r) => {
                peak = Math.max(peak, Number(r.amount) || 0, Number(r.netAmount) || 0);
            });
            const step = niceStep((peak || 1) / ticks);
            const top = step * ticks;
            const yAt = (v) => bottomY - (ih * Math.min(Math.max(v, 0), top)) / top;

            const bandW = iw / n;
            const stepX = n > 1 ? iw / (n - 1) : 0;
            const xAt = (i) => (bar
                ? left + bandW * (i + .5)
                : (n > 1 ? left + i * stepX : left + iw / 2));

            // 横向网格 + 左轴刻度
            ctx.font = fs + 'px ' + p.mono;
            ctx.textAlign = 'right';
            ctx.textBaseline = 'middle';
            for (let i = 0; i <= ticks; i++) {
                const y = yAt(step * i);
                ctx.setLineDash([]);
                ctx.strokeStyle = p.grid;
                ctx.lineWidth = 1;
                ctx.beginPath();
                ctx.moveTo(left, Math.round(y) + .5);
                ctx.lineTo(right, Math.round(y) + .5);
                ctx.stroke();
                ctx.fillStyle = p.text;
                ctx.fillText(axisMoney(step * i), left - fs * .85, y);
            }

            // 日期轴：最多 maxLabels 个，末位和前一个挤在一起就跳过
            ctx.textAlign = 'center';
            ctx.textBaseline = 'top';
            const stride = Math.max(1, Math.ceil(n / (opt.maxLabels || 6)));
            let lastX = -1e9;
            rows.forEach((r, i) => {
                const x = xAt(i);
                const isLast = i === n - 1;
                if (i % stride !== 0 && !isLast) return;
                if (x - lastX < fs * 3.1) return;
                ctx.fillStyle = p.text;
                ctx.fillText(this.xLabel(r), x, bottomY + fs * .95);
                lastX = x;
            });

            // 曲线会过冲、柱顶要圆角，统一裁在绘图区里
            ctx.save();
            ctx.beginPath();
            ctx.rect(left - fs, topY - fs, iw + fs * 2, ih + fs * 2);
            ctx.clip();

            if (bar) {
                const groupW = Math.min(bandW * .74, opt.barMax || 26);
                const bw = Math.max(1.6, (groupW - 2) / 2);
                const radius = Math.min(bw / 2, fs * .38);
                const barPath = (x, y, w, h) => {
                    ctx.beginPath();
                    if (ctx.roundRect) ctx.roundRect(x, y, w, h, [radius, radius, 0, 0]);
                    else ctx.rect(x, y, w, h);
                };
                rows.forEach((r, i) => {
                    const cx = xAt(i);
                    const x1 = cx - groupW / 2;
                    const hiA = yAt(Number(r.amount) || 0);
                    const hiN = yAt(Number(r.netAmount) || 0);
                    // 销售额半透明、净额实一点：两根柱前后错开，谁高谁低一眼能看出来
                    barPath(x1, hiA, bw, Math.max(bottomY - hiA, 1.5));
                    ctx.fillStyle = withAlpha(p.amount, .45);
                    ctx.fill();
                    barPath(x1 + bw + 2, hiN, bw, Math.max(bottomY - hiN, 1.5));
                    ctx.fillStyle = withAlpha(p.net, .9);
                    ctx.fill();
                });
            } else {
                const pts = rows.map((r, i) => ({ x: xAt(i), y: yAt(Number(r.netAmount) || 0) }));

                const area = ctx.createLinearGradient(0, topY, 0, bottomY);
                area.addColorStop(0, withAlpha(p.net, .22));
                area.addColorStop(1, withAlpha(p.net, 0));
                ctx.beginPath();
                smoothPath(ctx, pts);
                ctx.lineTo(pts[pts.length - 1].x, bottomY);
                ctx.lineTo(pts[0].x, bottomY);
                ctx.closePath();
                ctx.fillStyle = area;
                ctx.fill();

                const stroke = (key, color, width, dash) => {
                    ctx.beginPath();
                    smoothPath(ctx, rows.map((r, i) => ({ x: xAt(i), y: yAt(Number(r[key]) || 0) })));
                    ctx.strokeStyle = color;
                    ctx.lineWidth = width;
                    ctx.lineJoin = 'round';
                    ctx.lineCap = 'round';
                    ctx.setLineDash(dash || []);
                    ctx.stroke();
                    ctx.setLineDash([]);
                };
                // 净销售额画实线打底，销售额用虚线上压：两者多数天几乎重合，
                // 反过来画的话绿线会被金线整条盖住，只剩个别天才露头
                stroke('netAmount', p.net, Math.max(1.6, fs * .2));
                stroke('amount', p.amount, Math.max(1, fs * .12), [fs * .42, fs * .32]);

                if (n <= 40) {
                    const dot = Math.max(1.8, fs * .22);
                    pts.forEach((pt) => {
                        ctx.beginPath();
                        ctx.arc(pt.x, pt.y, dot, 0, Math.PI * 2);
                        ctx.fillStyle = p.net;
                        ctx.fill();
                    });
                }
            }
            ctx.restore();

            if (opt.hover != null && opt.hover >= 0 && opt.hover < n) {
                this.paintHover(ctx, { left, right, topY, bottomY, fs, p }, rows[opt.hover], xAt(opt.hover));
            }

            return { mode: bar ? 'bar' : 'line', left, bandW, stepX, rows };
        },

        /** 悬停：竖向游标 + 日期与两个金额的气泡 */
        paintHover(ctx, geo, row, x) {
            const fs = geo.fs;
            const p = geo.p;
            ctx.setLineDash([]);
            ctx.strokeStyle = withAlpha(p.net, .38);
            ctx.lineWidth = 1;
            ctx.beginPath();
            ctx.moveTo(Math.round(x) + .5, geo.topY);
            ctx.lineTo(Math.round(x) + .5, geo.bottomY);
            ctx.stroke();

            const lines = [
                String(row.label || row.date),
                '销售额  ' + money(row.amount),
                '净销售额 ' + money(row.netAmount)
            ];
            ctx.font = fs + 'px ' + p.mono;
            const boxW = Math.max.apply(null, lines.map((t) => ctx.measureText(t).width)) + fs * 2;
            const lineH = fs * 1.5;
            const boxH = lines.length * lineH + fs * 1.2;
            let bx = x + fs * 1.2;
            if (bx + boxW > geo.right - 2) bx = x - fs * 1.2 - boxW;
            const by = Math.min(geo.topY + fs * .6, geo.bottomY - boxH);

            ctx.fillStyle = 'rgba(4, 18, 22, .95)';
            ctx.strokeStyle = 'rgba(255, 255, 255, .16)';
            ctx.lineWidth = 1;
            ctx.beginPath();
            if (ctx.roundRect) ctx.roundRect(bx, by, boxW, boxH, fs * .8);
            else ctx.rect(bx, by, boxW, boxH);
            ctx.fill();
            ctx.stroke();

            ctx.textAlign = 'left';
            ctx.textBaseline = 'middle';
            lines.forEach((t, i) => {
                ctx.fillStyle = i === 0 ? p.text : (i === 1 ? p.amount : p.net);
                ctx.fillText(t, bx + fs, by + fs * .6 + lineH * (i + .5));
            });
        },

        /**
         * 环形饼图：每天销售额占区间的比例。
         * 天数多于 maxSlices 时合成「其他 N 天」，否则扇区细得没法看。
         */
        drawPie(ctx, box, rows, p, opt) {
            opt = opt || {};
            const fs = opt.fs || 10;
            const items = rows
                .map((r) => ({ label: this.xLabel(r), value: Number(r.amount) || 0 }))
                .filter((it) => it.value > 0)
                .sort((a, b) => b.value - a.value);

            if (!items.length) {
                ctx.fillStyle = p.text;
                ctx.font = fs * 1.1 + 'px ' + p.mono;
                ctx.textAlign = 'center';
                ctx.textBaseline = 'middle';
                ctx.fillText('这个区间没有售货记录', box.x + box.w / 2, box.y + box.h / 2);
                return;
            }

            const maxSlices = Math.max(opt.maxSlices || 6, 2);
            const slices = items.slice(0, maxSlices - 1);
            if (items.length > maxSlices) {
                const rest = items.slice(maxSlices - 1);
                slices.push({
                    label: '其他 ' + rest.length + ' 天',
                    value: rest.reduce((s, it) => s + it.value, 0)
                });
            }
            const total = items.reduce((s, it) => s + it.value, 0);
            const colors = p.slices;

            const legendW = Math.min(box.w * .46, fs * 21);
            const R = Math.max(Math.min(box.h * .40, (box.w - legendW) * .44), fs * 2.4);
            const cx = box.x + (box.w - legendW) / 2;
            const cy = box.y + box.h / 2;
            const inner = R * .58;

            let a0 = -Math.PI / 2;
            slices.forEach((s, i) => {
                const a1 = a0 + Math.PI * 2 * (s.value / total);
                ctx.beginPath();
                ctx.arc(cx, cy, R, a0, a1);
                ctx.arc(cx, cy, inner, a1, a0, true);
                ctx.closePath();
                ctx.fillStyle = colors[i % colors.length];
                ctx.fill();
                ctx.strokeStyle = 'rgba(4, 18, 22, .8)';
                ctx.lineWidth = Math.max(1, fs * .16);
                ctx.stroke();
                a0 = a1;
            });

            // 圆心：区间合计（过万用「万」，否则长数字会顶出内圈）
            ctx.textAlign = 'center';
            ctx.textBaseline = 'middle';
            ctx.fillStyle = p.text;
            ctx.font = fs * .9 + 'px ' + p.mono;
            ctx.fillText('合计', cx, cy - fs * .95);
            ctx.fillStyle = p.text2;
            ctx.font = '600 ' + fs * 1.45 + 'px ' + p.mono;
            ctx.fillText('¥' + axisMoney(total), cx, cy + fs * .6);

            // 右侧图例：色块 + 日期 + 占比
            const lx = box.x + box.w - legendW + fs * .5;
            const count = slices.length;
            const rowH = Math.min(fs * 2.3, (box.h * .94) / count);
            const startY = cy - (rowH * count) / 2 + rowH / 2;
            const sq = Math.max(6, fs * .8);
            ctx.textAlign = 'left';
            ctx.textBaseline = 'middle';
            slices.forEach((s, i) => {
                const y = startY + i * rowH;
                const pct = (s.value / total) * 100;
                ctx.fillStyle = colors[i % colors.length];
                ctx.fillRect(lx, y - sq / 2, sq, sq);
                ctx.fillStyle = p.text2;
                ctx.font = fs * .95 + 'px ' + p.mono;
                ctx.fillText(s.label + '  ' + (pct >= 10 ? pct.toFixed(0) : pct.toFixed(1)) + '%', lx + sq + fs * .7, y);
            });
        },

        /** 标题与图例跟着图表类型走：饼图自带图例，把顶部那行让出来 */
        syncChartChrome() {
            const pie = this.chartType === 'pie';
            const gran = { day: '每日', week: '每周', month: '每月', year: '每年' }[this.granularity] || '每日';
            const title = document.getElementById('salesChartTitle');
            if (title) {
                title.textContent = pie
                    ? gran + '销售额占比'
                    : (this.chartType === 'bar' ? gran + '销售额对比' : gran + '趋势');
            }
            const legend = document.getElementById('salesChartLegend');
            if (legend) legend.hidden = pie;
            const canvas = document.getElementById('salesChart');
            if (canvas) canvas.style.cursor = pie ? 'default' : 'crosshair';
        },

        bindChart() {
            const canvas = document.getElementById('salesChart');
            if (!canvas || canvas.dataset.bound) return;
            canvas.dataset.bound = '1';

            canvas.addEventListener('mousemove', (e) => {
                const geo = this.chart;
                if (!geo || !geo.rows.length) return;
                const rect = canvas.getBoundingClientRect();
                const mx = e.clientX - rect.left;
                // 柱图按 band 取整，折线按最近点，两种定位方式不能混用
                const raw = geo.mode === 'bar'
                    ? Math.floor((mx - geo.left) / geo.bandW)
                    : Math.round((mx - geo.left) / (geo.stepX || 1));
                const idx = Math.max(0, Math.min(geo.rows.length - 1, raw));
                if (idx === this.hoverIndex) return;
                this.hoverIndex = idx;
                this.renderChart(idx);
            });

            canvas.addEventListener('mouseleave', () => {
                if (this.hoverIndex == null) return;
                this.hoverIndex = null;
                this.renderChart();
            });

            let timer = null;
            window.addEventListener('resize', () => {
                clearTimeout(timer);
                timer = setTimeout(() => this.renderChart(), 140);
            });
        },

        renderRows() {
            const tbody = document.getElementById('salesTbody');
            const rows = this.state.rows;
            if (!rows.length) {
                tbody.innerHTML = '<tr><td colspan="8" class="empty-cell">这个区间没有售货记录</td></tr>';
                return;
            }

            tbody.innerHTML = rows.map((r) => {
                const refund = Number(r.refundAmount) > 0
                    ? '<span class="is-refund">' + money(r.refundAmount) + '</span>'
                    : '<span class="muted-num">—</span>';
                // 天粒度 label 与 date 相同；周/月/年粒度用后端给的短标签展示
                const label = r.label || r.date;
                return ''
                    + '<tr class="sales-row" data-date="' + r.date + '">'
                    + '  <td class="mono">' + label + '</td>'
                    + '  <td class="mono">' + r.orderCount + '</td>'
                    + '  <td class="mono">' + r.quantity + '</td>'
                    + '  <td class="mono">' + money(r.amount) + '</td>'
                    + '  <td class="mono">' + refund + '</td>'
                    + '  <td class="mono net">' + money(r.netAmount) + '</td>'
                    + '  <td class="mono">' + r.customerCount + '</td>'
                    + '  <td><button class="link-btn" type="button" data-toggle="' + r.date + '">展开</button></td>'
                    + '</tr>'
                    + '<tr class="sales-detail-row" data-detail="' + r.date + '" hidden>'
                    + '  <td colspan="8"><div class="sales-detail-box" id="salesDetail-' + r.date + '"></div></td>'
                    + '</tr>';
            }).join('');
        },

        async toggle(date) {
            const detailRow = document.querySelector('tr[data-detail="' + date + '"]');
            const button = document.querySelector('button[data-toggle="' + date + '"]');
            if (!detailRow || !button) return;

            const willOpen = !this.state.open[date];
            this.state.open[date] = willOpen;
            detailRow.hidden = !willOpen;
            button.textContent = willOpen ? '收起' : '展开';

            if (!willOpen || this.state.detailCache[date]) {
                this.paintDetail(date);
                return;
            }

            const box = document.getElementById('salesDetail-' + date);
            box.innerHTML = '<p class="sales-detail-loading">正在加载明细…</p>';
            try {
                // 天粒度查当天；周/月/年粒度查整个周期的明细
                const range = this.periodRange(date);
                this.state.detailCache[date] = range
                    ? await Api.salesDetails(null, range.start, range.end)
                    : await Api.salesDetails(date);
                this.paintDetail(date);
            } catch (e) {
                box.innerHTML = '<p class="sales-detail-loading">加载失败：' + UI.escapeHtml(e.message) + '</p>';
            }
        },

        /** 周/月/年粒度下，由周期起始日算出该周期的 [start, end]；天粒度返回 null（查单日） */
        periodRange(date) {
            if (this.granularity === 'day') return null;
            const d = new Date(date + 'T00:00:00');
            let end = new Date(d);
            if (this.granularity === 'week') end.setDate(d.getDate() + 6);
            else if (this.granularity === 'month') end = new Date(d.getFullYear(), d.getMonth() + 1, 0);
            else if (this.granularity === 'year') end = new Date(d.getFullYear(), 11, 31);
            // 周期末尾不超出用户选定的结束日期（首尾两个周期可能是不完整的）
            const maxEnd = new Date(this.state.end + 'T00:00:00');
            if (end > maxEnd) end = maxEnd;
            return { start: date, end: fmt(end) };
        },

        paintDetail(date) {
            const list = this.state.detailCache[date] || [];
            const box = document.getElementById('salesDetail-' + date);
            if (!box) return;
            if (!list.length) {
                box.innerHTML = '<p class="sales-detail-loading">这一天没有售货记录</p>';
                return;
            }
            const rows = list.map((d) => ''
                + '<tr>'
                + '  <td class="mono">' + (d.orderNo || '—') + '</td>'
                + '  <td>' + UI.escapeHtml(d.customerName || '—') + '</td>'
                + '  <td>' + UI.escapeHtml(d.productName || '—') + '</td>'
                + '  <td class="mono">' + d.quantity + '</td>'
                + '  <td class="mono">' + money(d.amount) + '</td>'
                + '  <td>' + UI.orderStatusTag(d.status) + '</td>'
                + '  <td class="mono">' + (d.payTime || '未支付') + '</td>'
                + '</tr>').join('');

            box.innerHTML = ''
                + '<table class="table sales-detail-table">'
                + '  <thead><tr>'
                + '    <th style="width:150px">订单号</th><th style="width:90px">客户</th><th>商品</th>'
                + '    <th style="width:70px">件数</th><th style="width:110px">金额</th>'
                + '    <th style="width:90px">状态</th><th style="width:160px">支付时间</th>'
                + '  </tr></thead>'
                + '  <tbody>' + rows + '</tbody>'
                + '</table>';
        },

        saveBlob(blob, name) {
            const url = URL.createObjectURL(blob);
            const link = document.createElement('a');
            link.href = url;
            link.download = name;
            document.body.appendChild(link);
            link.click();
            link.remove();
            // 交给浏览器读完再释放，否则部分浏览器会下载到空文件
            setTimeout(() => URL.revokeObjectURL(url), 10000);
        },

        /**
         * 点击「导出图表」先弹类型选择框；选中后带着 type 调 exportChart(type)。
         * 无数据时不弹框，直接提示，避免让用户白选一遭。
         */
        chooseChartType() {
            const rows = this.state.rows || [];
            if (!rows.length) {
                UI.toast('这个区间没有售货记录，没有可导出的图表', 'error');
                return;
            }

            const TYPES = [
                { type: 'line', name: '线状图', desc: '看销售额与净销售额的走势' },
                { type: 'bar', name: '柱状图', desc: '逐日对比销售额高低' },
                { type: 'pie', name: '饼状图', desc: '看每天销售额的占比' }
            ];

            UI.Modal.open({
                title: '导出图表 · 选择类型',
                html: '<div class="chart-export-picker">'
                    + TYPES.map((t) =>
                        '<button type="button" class="chart-export-option" data-type="' + t.type + '">'
                        + '<span class="chart-export-option-name">' + t.name + '</span>'
                        + '<span class="chart-export-option-desc">' + t.desc + '</span>'
                        + '</button>').join('')
                    + '</div>',
                buttons: [
                    { label: '取消' }
                ],
                mount: (body) => {
                    body.querySelectorAll('.chart-export-option').forEach((btn) => {
                        btn.addEventListener('click', () => {
                            const type = btn.dataset.type;
                            UI.Modal.close();
                            this.exportChart(type);
                        });
                    });
                }
            });
        },

        /**
         * 导出指定类型的图表：离屏画一张 1600×1000 的 PNG。
         * 页面上的 canvas 太小、还是透明底，直接 toDataURL 出来在别处看是一张看不清的图，
         * 所以导出走独立的画布与字号（fs=18），绘制逻辑复用 drawSeries / drawPie。
         * @param {string} [type] line / bar / pie；不传就用当前图表标签选中的类型
         */
        async exportChart(type) {
            const rows = this.state.rows.slice().reverse();
            if (!rows.length) {
                UI.toast('这个区间没有售货记录，没有可导出的图表', 'error');
                return;
            }

            type = type || this.chartType;
            const names = { line: '折线图', bar: '柱状图', pie: '饼状图' };
            const granWord = { day: '日', week: '周', month: '月', year: '年' }[this.granularity] || '日';
            const gran = { day: '销量统计', week: '周销量统计', month: '月销量统计', year: '年销量统计' }[this.granularity] || '销量统计';
            const titles = {
                line: gran + ' · 销售趋势',
                bar: gran + ' · 销售额对比',
                pie: gran + ' · 销售额占比'
            };
            const btn = document.getElementById('salesChartExport');
            const label = document.getElementById('salesChartExportLabel');
            const labelText = label ? label.textContent : '';

            try {
                if (btn) btn.disabled = true;
                if (label) label.textContent = '导出中…';

                const W = 1600, H = 1000;
                const canvas = document.createElement('canvas');
                canvas.width = W;
                canvas.height = H;
                const ctx = canvas.getContext('2d');
                const p = this.palette();

                // 底色取页面的暗青玻璃色系，PNG 不会是一张透明底的图
                const bg = ctx.createLinearGradient(0, 0, W * .85, H);
                bg.addColorStop(0, '#0b2429');
                bg.addColorStop(.55, '#071b20');
                bg.addColorStop(1, '#04141a');
                ctx.fillStyle = bg;
                ctx.fillRect(0, 0, W, H);

                const glow = ctx.createRadialGradient(W * .26, -H * .16, 0, W * .26, -H * .16, W * .78);
                glow.addColorStop(0, 'rgba(242, 213, 140, .18)');
                glow.addColorStop(1, 'rgba(242, 213, 140, 0)');
                ctx.fillStyle = glow;
                ctx.fillRect(0, 0, W, H * .8);

                const t = this.state.totals || {};
                ctx.textAlign = 'left';
                ctx.textBaseline = 'alphabetic';
                ctx.fillStyle = '#f3f7f8';
                ctx.font = '600 36px ' + SANS;
                ctx.fillText(titles[type], 76, 96);

                ctx.fillStyle = p.text;
                ctx.font = '18px ' + p.mono;
                ctx.fillText(this.state.start + '  ~  ' + this.state.end
                    + ' · 按支付时间归' + granWord + ' · 金额单位：元', 76, 132);

                ctx.textAlign = 'right';
                ctx.fillText('销售额 ' + money(t.amount) + '　净销售额 ' + money(t.netAmount)
                    + '　' + (t.orderCount || 0) + ' 单', W - 76, 132);

                ctx.strokeStyle = 'rgba(255, 255, 255, .09)';
                ctx.lineWidth = 1;
                ctx.beginPath();
                ctx.moveTo(76, 168);
                ctx.lineTo(W - 76, 168);
                ctx.stroke();

                const frame = { x: 76, y: 208, w: W - 152, h: 640 };
                if (type === 'pie') {
                    this.drawPie(ctx, frame, rows, p, { fs: 18, maxSlices: 8 });
                } else {
                    this.drawSeries(ctx, frame, rows, p, {
                        type: type,
                        fs: 18,
                        ticks: 5,
                        maxLabels: 10,
                        barMax: 38,
                        padB: 54
                    });
                }

                ctx.strokeStyle = 'rgba(255, 255, 255, .09)';
                ctx.beginPath();
                ctx.moveTo(76, 892);
                ctx.lineTo(W - 76, 892);
                ctx.stroke();

                const now = new Date();
                const pad = (v) => String(v).padStart(2, '0');
                ctx.textAlign = 'left';
                ctx.fillStyle = p.text;
                ctx.font = '15px ' + p.mono;
                ctx.fillText('数据来源：售货报表 · 共 ' + rows.length + ' 个' + granWord + '度区间', 76, 932);
                ctx.textAlign = 'right';
                ctx.fillText('导出于 ' + fmt(now) + ' ' + pad(now.getHours()) + ':' + pad(now.getMinutes()), W - 76, 932);

                const blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/png'));
                if (!blob) throw new Error('图片生成失败，请重试');

                const name = '销量统计-' + names[type] + '-' + this.state.start + '_' + this.state.end + '.png';
                this.saveBlob(blob, name);
                UI.toast('已导出 ' + name);
            } catch (e) {
                UI.toast(e.message || '导出失败', 'error');
            } finally {
                if (btn) btn.disabled = false;
                if (label) label.textContent = labelText || '导出图表';
            }
        },

        async exportExcel() {
            if (this.state.busy) return;
            const btn = document.getElementById('salesExportBtn');
            try {
                btn.disabled = true;
                btn.textContent = '导出中…';

                // 用 fetch 而不是 window.open：要带会话 cookie，也方便把后端的 400 提示弹出来
                const res = await fetch(Api.salesExportUrl(this.state.start, this.state.end), {
                    credentials: 'include'
                });
                if (!res.ok) {
                    let message = '导出失败 (' + res.status + ')';
                    try {
                        const body = await res.json();
                        if (body && body.message) message = body.message;
                    } catch (e) { /* 非 JSON 响应，用默认文案 */ }
                    throw new Error(message);
                }

                const blob = await res.blob();
                const name = '销量统计-' + this.state.start + '_' + this.state.end + '.xlsx';
                this.saveBlob(blob, name);

                UI.toast('已导出 ' + name);
            } catch (e) {
                UI.toast(e.message, 'error');
            } finally {
                btn.disabled = false;
                btn.textContent = '导出 Excel';
            }
        }
    };

    window.Sales = Sales;
})();
