/**
 * 会话指标统计：右侧「REAL-TIME METRICS」面板的「查询」按钮。
 *
 * 点开后弹窗按日期展示三条曲线：工具调用次数 / 每日使用时间 / token 消耗。
 * 数据源是后端 GET /api/chat/metrics/daily（按天聚合 chat_message 的 assistant 消息）。
 *
 * 绘制风格与 sales.js 的折线图一致：Catmull-Rom 平滑曲线、主题变量取色、
 * 悬停竖向游标气泡、逐日补零。三种指标量纲不同，用一组 tab 切换单条曲线，
 * 避免把相差几个数量级的三条线挤在同一坐标里谁也看不清。
 */
(function () {
    const SANS = '"PingFang SC", "Microsoft YaHei", "Noto Sans SC", sans-serif';

    function fmt(date) {
        const pad = (n) => String(n).padStart(2, '0');
        return date.getFullYear() + '-' + pad(date.getMonth() + 1) + '-' + pad(date.getDate());
    }

    /** 颜色加透明度：主题变量可能是 #hex 也可能是 rgba() */
    function withAlpha(color, alpha) {
        const c = String(color || '').trim();
        if (c.charAt(0) === '#') {
            const hex = c.length === 4 ? '#' + c[1] + c[1] + c[2] + c[2] + c[3] + c[3] : c;
            const n = parseInt(hex.slice(1), 16);
            return 'rgba(' + ((n >> 16) & 255) + ',' + ((n >> 8) & 255) + ',' + (n & 255) + ',' + alpha + ')';
        }
        if (/^rgba?\(/i.test(c)) {
            return c.replace(/^rgba?\(([^)]+)\)$/i, (m, body) =>
                'rgba(' + body.split(',').slice(0, 3).join(',') + ',' + alpha + ')');
        }
        return c;
    }

    /** 刻度步长取 1/2/2.5/5 × 10^n，轴上不冒出 37.4 这种数 */
    function niceStep(raw) {
        if (!(raw > 0)) return 1;
        const base = Math.pow(10, Math.floor(Math.log10(raw)));
        const n = raw / base;
        const pick = n <= 1 ? 1 : n <= 2 ? 2 : n <= 2.5 ? 2.5 : n <= 5 ? 5 : 10;
        return pick * base;
    }

    /** 折线走曲线：Catmull-Rom 转三次贝塞尔（张力 1/6） */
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

    /** 耗时（毫秒）的人话缩写：过千走秒，过万走分 */
    function fmtCost(ms) {
        const v = Number(ms) || 0;
        if (v >= 60000) return (v / 60000).toFixed(1) + ' 分';
        if (v >= 1000) return (v / 1000).toFixed(1) + ' 秒';
        return v + ' ms';
    }

    /** token 缩写：过万走「万」 */
    function fmtTokens(n) {
        const v = Number(n) || 0;
        if (v >= 10000) return (v / 10000).toFixed(1) + '万';
        return String(Math.round(v));
    }

    const ChatMetrics = {
        state: {
            start: '',
            end: '',
            rows: [],
            tools: [],             // 「工具调用」页签的列表数据：{ name, calls }
            metric: 'toolCalls',   // toolCalls（列表）/ costMs（曲线）/ totalTokens（曲线）
            hover: null,
            busy: false
        },

        // 三种指标的定义：取值键、标题、单位、颜色变量、数值格式化
        METRICS: {
            toolCalls:   { key: 'toolCalls',   name: '工具调用', color: '--ok',   fmt: (v) => String(Math.round(v || 0)) + ' 次' },
            costMs:      { key: 'costMs',      name: '使用时间', color: '--warn', fmt: (v) => fmtCost(v) },
            totalTokens: { key: 'totalTokens', name: 'Token 消耗', color: '--info', fmt: (v) => fmtTokens(v) }
        },

        init() {
            const btn = document.getElementById('metricsQueryBtn');
            if (btn) btn.addEventListener('click', () => this.open());

            // resize 只绑一次：窗口尺寸变化时重绘当前图表（若弹窗正开着）
            if (!this._resizeBound) {
                this._resizeBound = true;
                window.addEventListener('resize', () => this.onResize());
            }
        },

        async open() {
            // 默认近 14 天，与售货报表一致
            const end = new Date();
            const start = new Date();
            start.setDate(end.getDate() - 13);
            this.state.start = fmt(start);
            this.state.end = fmt(end);
            this.state.metric = 'toolCalls';
            this.state.rows = [];
            this.state.hover = null;

            this.mountModal();
            await this.load();
        },

        mountModal() {
            UI.Modal.open({
                title: '会话指标统计',
                wide: true,
                html: ''
                    + '<div class="metrics-modal">'
                    + '  <div class="metrics-range">'
                    + '    <div class="range-field"><label for="metricsStart">从</label>'
                    + '      <input type="date" id="metricsStart" class="input"></div>'
                    + '    <div class="range-field"><label for="metricsEnd">到</label>'
                    + '      <input type="date" id="metricsEnd" class="input"></div>'
                    + '    <div class="range-quick" id="metricsQuick">'
                    + '      <button class="chip-btn" type="button" data-days="7">近 7 天</button>'
                    + '      <button class="chip-btn is-on" type="button" data-days="14">近 14 天</button>'
                    + '      <button class="chip-btn" type="button" data-days="30">近 30 天</button>'
                    + '    </div>'
                    + '  </div>'
                    + '  <div class="metrics-stats" id="metricsStats"></div>'
                    + '  <div class="metrics-chart-head">'
                    + '    <div class="chart-tabs" id="metricsTabs" role="group" aria-label="指标类型">'
                    + '      <button class="chart-tab is-on" type="button" data-metric="toolCalls">工具调用</button>'
                    + '      <button class="chart-tab" type="button" data-metric="costMs">使用时间</button>'
                    + '      <button class="chart-tab" type="button" data-metric="totalTokens">Token 消耗</button>'
                    + '    </div>'
                    + '    <span class="sales-chart-legend" id="metricsLegend">'
                    + '      <i class="lg lg-metric"></i><span id="metricsLegendText">工具调用次数</span>'
                    + '    </span>'
                    + '  </div>'
                    + '  <div class="sales-chart-body metrics-chart-body" id="metricsChartBody">'
                    + '    <canvas id="metricsChart"></canvas></div>'
                    + '  <div class="metrics-tool-list" id="metricsToolList" hidden></div>'
                    + '</div>',
                buttons: [
                    { label: '关闭' }
                ],
                mount: (body) => {
                    this.bindControls(body);
                }
            });
        },

        bindControls(body) {
            document.getElementById('metricsStart').value = this.state.start;
            document.getElementById('metricsEnd').value = this.state.end;

            document.getElementById('metricsStart').addEventListener('change', () => {
                this.state.start = document.getElementById('metricsStart').value;
                this.markQuick(null);
                this.load();
            });
            document.getElementById('metricsEnd').addEventListener('change', () => {
                this.state.end = document.getElementById('metricsEnd').value;
                this.markQuick(null);
                this.load();
            });

            document.getElementById('metricsQuick').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-days]');
                if (!btn) return;
                this.preset(Number(btn.dataset.days));
            });

            document.getElementById('metricsTabs').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-metric]');
                if (!btn || btn.dataset.metric === this.state.metric) return;
                this.state.metric = btn.dataset.metric;
                document.querySelectorAll('#metricsTabs button[data-metric]').forEach((b) => {
                    b.classList.toggle('is-on', b === btn);
                });
                this.state.hover = null;
                this.syncChrome();
                this.renderChart();
            });

            const canvas = document.getElementById('metricsChart');
            canvas.addEventListener('mousemove', (e) => this.onHover(e));
            canvas.addEventListener('mouseleave', () => {
                if (this.state.hover == null) return;
                this.state.hover = null;
                this.renderChart();
            });
        },

        onResize() {
            // 弹窗内尺寸变化后重绘；用节流避免拖拽窗口时疯狂重绘
            if (this._resizeTimer) clearTimeout(this._resizeTimer);
            this._resizeTimer = setTimeout(() => {
                if (this.state.metric !== 'toolCalls' && document.getElementById('metricsChart')) this.renderChart();
            }, 140);
        },

        preset(days) {
            const end = new Date();
            const start = new Date();
            start.setDate(end.getDate() - Math.max(days - 1, 0));
            this.state.start = fmt(start);
            this.state.end = fmt(end);
            document.getElementById('metricsStart').value = this.state.start;
            document.getElementById('metricsEnd').value = this.state.end;
            this.markQuick(days);
            this.load();
        },

        markQuick(days) {
            document.querySelectorAll('#metricsQuick button[data-days]').forEach((btn) => {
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
                this.state.busy = true;
                const data = await Api.chatMetricsDaily(this.state.start, this.state.end);
                this.state.rows = data.rows || [];
                this.state.tools = data.tools || [];
                this.state.hover = null;
                this.renderStats();
                this.syncChrome();
                this.renderChart();
            } catch (e) {
                UI.toast(e.message, 'error');
            } finally {
                this.state.busy = false;
            }
        },

        palette() {
            const css = getComputedStyle(document.documentElement);
            const pick = (name, fallback) => (css.getPropertyValue(name).trim() || fallback);
            return {
                ok: pick('--ok', '#9ee8b2'),
                warn: pick('--warn', '#f2d58c'),
                info: pick('--info', '#7fd8c8'),
                text: pick('--text-3', 'rgba(255,255,255,.45)'),
                text2: pick('--text-2', 'rgba(255,255,255,.72)'),
                grid: pick('--line-soft', 'rgba(255,255,255,.10)'),
                mono: pick('--mono', 'ui-monospace, monospace')
            };
        },

        /** 当前指标对应颜色 */
        seriesColor(p) {
            const m = this.METRICS[this.state.metric];
            if (m.color === '--ok') return p.ok;
            if (m.color === '--warn') return p.warn;
            return p.info;
        },

        renderStats() {
            const rows = this.state.rows || [];
            const sum = (key) => rows.reduce((s, r) => s + (Number(r[key]) || 0), 0);
            const toolCalls = sum('toolCalls');
            const costMs = sum('costMs');
            const totalTokens = sum('totalTokens');
            const days = rows.length;

            document.getElementById('metricsStats').innerHTML = [
                { label: '统计天数', value: days + ' 天' },
                { label: '工具调用', value: Math.round(toolCalls) + ' 次' },
                { label: '总使用时间', value: fmtCost(costMs) },
                { label: '总 Token', value: fmtTokens(totalTokens) }
            ].map((c) => '<div class="stat-card"><span>' + c.label + '</span><b>' + c.value + '</b></div>').join('');
        },

        /** 「工具调用」是列表，另外两个还是曲线：切页签时同步标题、图例和两块面板的显隐 */
        syncChrome() {
            const isList = this.state.metric === 'toolCalls';
            const m = this.METRICS[this.state.metric];
            const text = document.getElementById('metricsLegendText');
            if (text) {
                if (isList) {
                    const documented = this.documentedCalls();
                    // 有调用但没记方法名（升级前数据）时，别写「暂无调用」自相矛盾
                    text.textContent = documented > 0
                        ? '共 ' + documented + ' 次调用'
                        : (this.totalCalls() > 0 ? '暂无方法名明细' : '暂无调用');
                } else {
                    text.textContent = m.name + (this.state.metric === 'costMs' ? '（毫秒）' : '');
                }
            }
            // 图例色块只对曲线有意义，列表模式藏起来
            const legend = document.getElementById('metricsLegend');
            const dash = legend ? legend.querySelector('.lg-metric') : null;
            if (dash) {
                dash.hidden = isList;
                dash.style.background = this.seriesColor(this.palette());
            }

            const body = document.getElementById('metricsChartBody');
            const list = document.getElementById('metricsToolList');
            if (body) body.hidden = isList;
            if (list) list.hidden = !isList;
        },

        /** 区间内工具调用总次数（逐日数据求和）：和指标卡同一个口径，含升级前没记方法名的老调用 */
        totalCalls() {
            const rows = this.state.rows || [];
            return Math.round(rows.reduce((sum, r) => sum + (Number(r.toolCalls) || 0), 0));
        },

        /** 列表里能落到具体方法的调用次数：占比与图例按它算，行加起来正好 100% */
        documentedCalls() {
            const tools = this.state.tools || [];
            return tools.reduce((sum, t) => sum + (Number(t.calls) || 0), 0);
        },

        /**
         * 「用了哪些工具」列表：一行一个方法名，右侧是区间内调用次数，按次数倒序。
         * 次数加起来等于指标卡里的「工具调用」总数，口径一致。
         */
        renderToolList() {
            const box = document.getElementById('metricsToolList');
            if (!box) return;

            const tools = this.state.tools || [];
            if (!tools.length) {
                const total = this.totalCalls();
                box.innerHTML = '<div class="metrics-tool-empty">' + (total > 0
                    ? '这段时间有 ' + total + ' 次工具调用，但历史消息没记录方法名；此后的调用会显示在这里'
                    : '所选区间内没有工具调用') + '</div>';
                return;
            }

            const documented = Math.max(this.documentedCalls(), 1);
            let html = tools.map((t, i) => {
                const calls = Number(t.calls) || 0;
                const share = Math.round((calls / documented) * 100);
                return '<div class="metrics-tool-item">'
                    + '<span class="mt-rank">' + (i + 1) + '</span>'
                    + '<span class="mt-name">' + UI.escapeHtml(t.name) + '</span>'
                    + '<span class="mt-share">' + share + '%</span>'
                    + '<span class="mt-calls">' + calls + ' 次</span>'
                    + '</div>';
            }).join('');

            // 升级前的老消息只有次数没有方法名，差额单独说明一句，别让人以为列表漏了
            const missing = this.totalCalls() - this.documentedCalls();
            if (missing > 0) {
                html += '<div class="metrics-tool-note">另有 ' + missing
                    + ' 次调用没有方法名记录（升级前的历史数据），已计入上方「工具调用」总数</div>';
            }
            box.innerHTML = html;
        },

        renderChart() {
            this.syncChrome();
            if (this.state.metric === 'toolCalls') {
                this.renderToolList();
                return;
            }
            const canvas = document.getElementById('metricsChart');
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
            const color = this.seriesColor(p);
            const rows = this.state.rows.slice();   // 后端已正序，按日期从左到右
            const n = rows.length;
            const m = this.METRICS[this.state.metric];
            const fs = 10;

            if (!n) {
                ctx.fillStyle = p.text;
                ctx.font = fs * 1.1 + 'px ' + p.mono;
                ctx.textAlign = 'center';
                ctx.textBaseline = 'middle';
                ctx.fillText('这个区间没有会话记录', w / 2, h / 2);
                return;
            }

            const padL = 46, padR = 14, padT = 14, padB = 26;
            const left = padL, right = w - padR, topY = padT, bottomY = h - padB;
            const innerW = Math.max(right - left, 1);
            const innerH = Math.max(bottomY - topY, 1);

            const values = rows.map((r) => Number(r[m.key]) || 0);
            let max = Math.max.apply(null, values.concat([1]));
            max = max * 1.12;   // 顶部留一点呼吸空间
            const step = niceStep(max / 4);
            max = Math.ceil(max / step) * step;

            const xAt = (i) => n === 1 ? left + innerW / 2 : left + innerW * i / (n - 1);
            const yAt = (v) => bottomY - (v / max) * innerH;

            // 网格与 Y 轴刻度
            ctx.font = fs + 'px ' + p.mono;
            ctx.textAlign = 'right';
            ctx.textBaseline = 'middle';
            for (let g = 0; g * step <= max; g += 1) {
                const v = g * step;
                const y = yAt(v);
                ctx.strokeStyle = p.grid;
                ctx.lineWidth = 1;
                ctx.beginPath();
                ctx.moveTo(left, Math.round(y) + .5);
                ctx.lineTo(right, Math.round(y) + .5);
                ctx.stroke();
                ctx.fillStyle = p.text;
                ctx.fillText(this.axisLabel(v), left - 6, y);
            }

            // X 轴日期（点数多时抽稀）
            ctx.textAlign = 'center';
            ctx.textBaseline = 'top';
            const labelEvery = Math.ceil(n / Math.floor(innerW / 64));
            rows.forEach((r, i) => {
                if (i % labelEvery !== 0 && i !== n - 1) return;
                ctx.fillStyle = p.text;
                ctx.fillText(String(r.date).slice(5), xAt(i), bottomY + 6);
            });

            // 面积 + 平滑曲线
            const pts = values.map((v, i) => ({ x: xAt(i), y: yAt(v) }));
            ctx.save();
            ctx.beginPath();
            ctx.rect(left, topY, innerW, innerH);
            ctx.clip();

            const grad = ctx.createLinearGradient(0, topY, 0, bottomY);
            grad.addColorStop(0, withAlpha(color, .28));
            grad.addColorStop(1, withAlpha(color, 0));
            ctx.beginPath();
            ctx.moveTo(pts[0].x, bottomY);
            smoothPath(ctx, pts);
            ctx.lineTo(pts[pts.length - 1].x, bottomY);
            ctx.closePath();
            ctx.fillStyle = grad;
            ctx.fill();

            ctx.beginPath();
            smoothPath(ctx, pts);
            ctx.strokeStyle = color;
            ctx.lineWidth = Math.max(1.6, fs * .2);
            ctx.lineJoin = 'round';
            ctx.lineCap = 'round';
            ctx.stroke();
            ctx.restore();

            // 数据点（点数少时）
            if (n <= 40) {
                const dot = Math.max(1.8, fs * .22);
                pts.forEach((pt) => {
                    ctx.beginPath();
                    ctx.arc(pt.x, pt.y, dot, 0, Math.PI * 2);
                    ctx.fillStyle = color;
                    ctx.fill();
                });
            }

            // 悬停游标
            if (this.state.hover != null && this.state.hover >= 0 && this.state.hover < n) {
                this.paintHover(ctx, { left, right, topY, bottomY, fs, p }, rows[this.state.hover], xAt(this.state.hover), color);
            }
        },

        axisLabel(v) {
            if (this.state.metric === 'costMs') {
                if (v >= 60000) return (v / 60000).toFixed(0) + '分';
                if (v >= 1000) return (v / 1000).toFixed(0) + 's';
                return String(Math.round(v));
            }
            if (this.state.metric === 'totalTokens') {
                return v >= 10000 ? (v / 10000).toFixed(1) + '万' : String(Math.round(v));
            }
            return String(Math.round(v));
        },

        paintHover(ctx, geo, row, x, color) {
            const fs = geo.fs, p = geo.p, m = this.METRICS[this.state.metric];
            ctx.setLineDash([]);
            ctx.strokeStyle = withAlpha(color, .38);
            ctx.lineWidth = 1;
            ctx.beginPath();
            ctx.moveTo(Math.round(x) + .5, geo.topY);
            ctx.lineTo(Math.round(x) + .5, geo.bottomY);
            ctx.stroke();

            const value = Number(row[m.key]) || 0;
            const lines = [String(row.date), m.name + '  ' + m.fmt(value)];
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
                ctx.fillStyle = i === 0 ? p.text : color;
                ctx.fillText(t, bx + fs, by + fs * .6 + lineH * (i + .5));
            });
        },

        onHover(e) {
            const canvas = document.getElementById('metricsChart');
            const rows = this.state.rows;
            if (!canvas || !rows.length) return;
            const rect = canvas.getBoundingClientRect();
            const mx = e.clientX - rect.left;
            const padL = 46, padR = 14;
            const left = padL, right = rect.width - padR;
            const n = rows.length;
            if (n === 1) {
                this.state.hover = 0;
                this.renderChart();
                return;
            }
            const stepX = (right - left) / (n - 1);
            const idx = Math.max(0, Math.min(n - 1, Math.round((mx - left) / stepX)));
            if (idx === this.state.hover) return;
            this.state.hover = idx;
            this.renderChart();
        }
    };

    window.ChatMetrics = ChatMetrics;
})();
