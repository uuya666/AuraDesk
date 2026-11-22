/**
 * 布局交互：两条可拖动的分隔条 + 底部状态栏时钟
 *
 * 现在有两处边界可以拖：
 *   1. 会话列右侧 —— 向右拖，会话列变宽
 *   2. 右侧面板左侧 —— 向左拖，右侧面板变宽（方向相反，所以用 invert 标记）
 *
 * 实现要点：
 *   - Pointer Events + setPointerCapture：鼠标、触控板、触摸屏一套代码，
 *     手指滑出 7px 的分隔条范围也不会中断拖动。
 *   - 宽度只写 CSS 变量（--sessions-w / --context-w），DOM 不直接改 style.width。
 *   - 两端都有硬约束：自身 min/max，以及「聊天区至少留 420px」。
 *     否则在 1024 屏上把两侧都拖宽，聊天区会被压成一条缝。
 *   - 宽度落 localStorage；双击复位，分隔条可 Tab 聚焦，← → 微调（Shift 加速）。
 */
(function () {
    const MIN_THREAD = 420;   // 聊天区最小宽度，两条分隔条共同守护
    const SPLITTER_W = 7;     // 与 CSS .splitter width 保持一致

    const app = document.getElementById('app');
    const frame = document.querySelector('.frame');
    const rail = document.querySelector('.rail');
    const sessions = document.getElementById('sessionsPanel');
    const context = document.getElementById('contextPanel');

    if (!app) {
        return;
    }

    function frameWidth() {
        const w = frame ? frame.clientWidth : 0;
        return w > 0 ? w : window.innerWidth;
    }

    function widthOf(el) {
        return el ? el.clientWidth : 0;
    }

    /**
     * 通用分隔条。cfg:
     *   splitter  分隔条元素
     *   panel     被调整宽度的面板
     *   cssVar    写入的 CSS 变量
     *   baseVar   该断点的 CSS 默认宽度（双击复位用它，随媒体查询变化）
     *   key       localStorage 键
     *   fallback  兜底宽度（base 读不到时用）
     *   min/max   自身宽度区间
     *   reserved  除了聊天区以外、不参与拖动的固定占位（图标栏 + 另一侧面板）
     *   invert    true 表示「向左拖变大」（右侧面板）
     */
    function initSplitter(cfg) {
        const { splitter, panel, cssVar, baseVar, key, fallback, min, max, reserved, invert } = cfg;
        if (!splitter || !panel) {
            return null;
        }

        function limit() {
            const avail = frameWidth() - reserved() - MIN_THREAD - SPLITTER_W * 2;
            if (avail <= min) {
                return min;
            }
            return Math.max(min, Math.min(max, Math.round(avail)));
        }

        function clamp(width) {
            return Math.max(min, Math.min(limit(), Math.round(width)));
        }

        function apply(width) {
            document.documentElement.style.setProperty(cssVar, clamp(width) + 'px');
        }

        function actual() {
            return Math.round(panel.getBoundingClientRect().width);
        }

        function readSaved() {
            try {
                return localStorage.getItem(key);
            } catch (e) {
                return null;
            }
        }

        function save() {
            userSet = true;
            try {
                localStorage.setItem(key, String(actual()));
            } catch (e) {
                /* 隐私模式下写不了，忽略即可，不影响本次使用 */
            }
        }

        /** 当前断点下的默认宽度：1280 以下右侧面板 262，900 以下会话列 208 */
        function cssDefault() {
            const v = parseFloat(getComputedStyle(document.documentElement).getPropertyValue(baseVar));
            return Number.isFinite(v) && v > 0 ? v : fallback;
        }

        /* 用户拖过就是「有偏好」，否则宽窄变化时自动跟随断点默认值 */
        const savedWidth = readSaved();
        const parsedWidth = Number(savedWidth);
        let userSet = Number.isFinite(parsedWidth) && parsedWidth > 0;
        let desired = userSet ? parsedWidth : cssDefault();
        apply(desired);

        let dragging = false;
        let startX = 0;
        let startW = 0;

        splitter.addEventListener('pointerdown', (e) => {
            if (e.button !== 0) return;
            dragging = true;
            startX = e.clientX;
            startW = actual();
            splitter.setPointerCapture(e.pointerId);
            splitter.classList.add('dragging');
            app.classList.add('resizing');
            e.preventDefault();
        });

        splitter.addEventListener('pointermove', (e) => {
            if (!dragging) return;
            const dx = e.clientX - startX;
            apply(startW + (invert ? -dx : dx));
        });

        function stopDrag(e) {
            if (!dragging) return;
            dragging = false;
            splitter.classList.remove('dragging');
            app.classList.remove('resizing');
            try {
                splitter.releasePointerCapture(e.pointerId);
            } catch (err) {
                /* pointer 已经释放，忽略 */
            }
            desired = actual();
            save();
        }

        splitter.addEventListener('pointerup', stopDrag);
        splitter.addEventListener('pointercancel', stopDrag);

        /* 双击复位 */
        splitter.addEventListener('dblclick', () => {
            /* 复位 = 放弃偏好，重新跟随断点默认值 */
            userSet = false;
            try {
                localStorage.removeItem(key);
            } catch (e) {
                /* 忽略 */
            }
            desired = cssDefault();
            apply(desired);
        });

        /* 键盘：← → 微调，Shift 加速，Home 复位 */
        splitter.addEventListener('keydown', (e) => {
            const step = e.shiftKey ? 32 : 8;
            const back = invert ? 1 : -1;   // 右侧面板方向相反
            if (e.key === 'ArrowLeft') {
                e.preventDefault();
                desired = actual() + step * back;
                apply(desired);
                save();
            } else if (e.key === 'ArrowRight') {
                e.preventDefault();
                desired = actual() - step * back;
                apply(desired);
                save();
            } else if (e.key === 'Home') {
                e.preventDefault();
                userSet = false;
                try {
                    localStorage.removeItem(key);
                } catch (err) {
                    /* 忽略 */
                }
                desired = cssDefault();
                apply(desired);
            }
        });

        return {
            /* 窗口变化后重新套用偏好宽度（会按新视口重新 clamp） */
            refresh() {
                if (!userSet) {
                    desired = cssDefault();
                }
                apply(desired);
            }
        };
    }

    const sessionsSplitterApi = initSplitter({
        splitter: document.getElementById('sessionsSplitter'),
        panel: sessions,
        cssVar: '--sessions-w',
        baseVar: '--sessions-w-base',
        key: 'cs-agent.sessions-width',
        fallback: 248,
        min: 180,
        max: 460,
        // 除聊天区之外：图标栏 + 右侧面板（面板隐藏时宽度为 0）
        reserved: () => widthOf(rail) + widthOf(context),
        invert: false
    });

    const contextSplitterApi = initSplitter({
        splitter: document.getElementById('contextSplitter'),
        panel: context,
        cssVar: '--context-w',
        baseVar: '--context-w-base',
        key: 'cs-agent.context-width-v3',
        fallback: 308,
        min: 240,
        max: 460,
        reserved: () => widthOf(rail) + widthOf(sessions),
        invert: true
    });

    /* ---------------- 右侧上下文显隐 ----------------
       按钮位于聊天区和上下文之间。隐藏后 .context 与分隔条一起退出布局，
       聊天区自动占满剩余宽度；状态写进 localStorage，刷新后仍然保持。 */
    const contextToggle = document.getElementById('contextToggleBtn');
    const CONTEXT_HIDDEN_KEY = 'cs-agent.context-hidden';

    function setContextVisible(visible, persist) {
        app.classList.toggle('context-hidden', !visible);

        if (contextToggle) {
            contextToggle.setAttribute('aria-expanded', String(visible));
            contextToggle.setAttribute('aria-label', visible ? '隐藏实时上下文' : '显示实时上下文');
            contextToggle.title = visible ? '隐藏实时上下文' : '显示实时上下文';
        }

        if (visible && contextSplitterApi) {
            contextSplitterApi.refresh();
        }

        if (persist) {
            try {
                localStorage.setItem(CONTEXT_HIDDEN_KEY, visible ? '0' : '1');
            } catch (e) {
                /* 隐私模式下无法保存，本次显隐仍然有效 */
            }
        }
    }

    if (contextToggle) {
        let initiallyHidden = false;
        try {
            initiallyHidden = localStorage.getItem(CONTEXT_HIDDEN_KEY) === '1';
        } catch (e) {
            /* 忽略存储不可用 */
        }

        setContextVisible(!initiallyHidden, false);
        contextToggle.addEventListener('click', () => {
            setContextVisible(app.classList.contains('context-hidden'), true);
        });
    }

    /* 窗口尺寸变化：先让 CSS 断点生效，再按新空间重新收敛宽度 */
    window.addEventListener('resize', () => {
        if (sessionsSplitterApi) sessionsSplitterApi.refresh();
        if (contextSplitterApi) contextSplitterApi.refresh();
    });

    /* ---------------- 状态栏时钟 ---------------- */
    const clock = document.getElementById('statusClock');

    function pad(n) {
        return String(n).padStart(2, '0');
    }

    function tick() {
        if (!clock) return;
        const d = new Date();
        const offset = -d.getTimezoneOffset() / 60;
        clock.textContent = 'UTC' + (offset >= 0 ? '+' : '') + pad(offset)
            + ' · ' + pad(d.getHours()) + ':' + pad(d.getMinutes()) + ':' + pad(d.getSeconds());
    }

    tick();
    setInterval(tick, 1000);
})();
