/**
 * 主题：风暴 / 琥珀 / 自定义（及后续叠加层）
 *
 * 架构约定（新增主题必守）：
 * 1. style.css 永远启用：布局、尺寸、overflow、头像裁剪
 * 2. 主题 CSS 用 <link data-theme-layer="id"> 登记，只改配色/材质
 * 3. 禁止主题层改写 .topbar-avatar 等的 width/height/overflow/flex
 * 4. 顶栏头像尺寸只调 --avatar-topbar-size
 * 5. Theme.init 会注入 #themeChromeGuard，兜底防止头像撑破边框
 */
(function () {
    const KEY = 'aura.theme';
    const CUSTOM_KEY = 'aura.theme.custom';

    const PRESETS = [
        {
            id: 'storm',
            name: '风暴',
            desc: '青灰玻璃质感，适合长时间盯屏',
            swatchClass: 'theme-swatch-storm'
        },
        {
            id: 'classic',
            name: '琥珀',
            desc: '暖金深色，经典 AuraDesk 配色',
            swatchClass: 'theme-swatch-classic'
        }
    ];

    const DEFAULT_CUSTOM = {
        name: '自定义',
        bgOuter: '#0b1014',
        bg: '#12181e',
        bgPanel: '#182028',
        accent: '#7ec8d4',
        accent2: '#c9eef3',
        text: '#eef6f8',
        textMuted: '#8aa0a8'
    };

    /** 无叠加层主题 id（classic / custom 不挂独立 CSS） */
    function knownIds() {
        const ids = { storm: 1, classic: 1, custom: 1 };
        document.querySelectorAll('link[data-theme-layer]').forEach((link) => {
            const id = link.getAttribute('data-theme-layer');
            if (id) ids[id] = 1;
        });
        PRESETS.forEach((p) => { ids[p.id] = 1; });
        return ids;
    }

    function normalize(id) {
        const ids = knownIds();
        if (id && ids[id]) return id;
        return 'storm';
    }

    /** 开关所有 data-theme-layer 叠加表；style.css 永不禁用 */
    function setOverlayLayers(activeId) {
        document.querySelectorAll('link[data-theme-layer]').forEach((link) => {
            const on = link.getAttribute('data-theme-layer') === activeId;
            link.disabled = !on;
            link.media = on ? 'all' : 'not all';
        });
        // 兼容旧 id=themeStormSheet（未标 data-theme-layer 时）
        const storm = document.getElementById('themeStormSheet');
        if (storm && !storm.hasAttribute('data-theme-layer')) {
            const on = activeId === 'storm';
            storm.disabled = !on;
            storm.media = on ? 'all' : 'not all';
        }
    }

    /**
     * 结构兜底：后挂一条高优先级规则，保证任意主题层都裁不住头像时仍不溢出。
     * 只锁结构，颜色仍由主题 / style.css 决定。
     */
    function ensureChromeGuard() {
        let el = document.getElementById('themeChromeGuard');
        if (!el) {
            el = document.createElement('style');
            el.id = 'themeChromeGuard';
            document.head.appendChild(el);
        }
        el.textContent = ''
            + '.topbar-avatar{'
            + 'box-sizing:border-box!important;'
            + 'width:var(--avatar-topbar-size,32px)!important;'
            + 'height:var(--avatar-topbar-size,32px)!important;'
            + 'max-width:var(--avatar-topbar-size,32px)!important;'
            + 'max-height:var(--avatar-topbar-size,32px)!important;'
            + 'overflow:hidden!important;'
            + 'border-radius:50%!important;'
            + 'flex:none!important;'
            + 'padding:0!important;'
            + '}'
            + '.topbar-avatar img{'
            + 'width:100%!important;height:100%!important;'
            + 'max-width:100%!important;max-height:100%!important;'
            + 'object-fit:cover!important;object-position:center!important;'
            + 'border-radius:50%!important;display:block!important;'
            + '}'
            + '.customer-avatar,.staff-avatar,.profile-avatar{'
            + 'box-sizing:border-box!important;'
            + 'overflow:hidden!important;'
            + 'flex:none!important;'
            + '}'
            + '.customer-avatar img,.staff-avatar img,.profile-avatar img{'
            + 'width:100%!important;height:100%!important;'
            + 'object-fit:cover!important;object-position:center!important;'
            + 'display:block!important;'
            + '}';
    }

    function current() {
        try {
            return normalize(localStorage.getItem(KEY) || 'storm');
        } catch (e) {
            return 'storm';
        }
    }

    function readCustom() {
        try {
            const raw = localStorage.getItem(CUSTOM_KEY);
            if (!raw) return Object.assign({}, DEFAULT_CUSTOM);
            return Object.assign({}, DEFAULT_CUSTOM, JSON.parse(raw));
        } catch (e) {
            return Object.assign({}, DEFAULT_CUSTOM);
        }
    }

    function writeCustom(cfg) {
        try {
            localStorage.setItem(CUSTOM_KEY, JSON.stringify(cfg));
        } catch (e) { /* ignore */ }
    }

    function hexToRgb(hex) {
        const h = String(hex || '').replace('#', '').trim();
        if (h.length === 3) {
            return {
                r: parseInt(h[0] + h[0], 16),
                g: parseInt(h[1] + h[1], 16),
                b: parseInt(h[2] + h[2], 16)
            };
        }
        if (h.length !== 6) return { r: 126, g: 200, b: 212 };
        return {
            r: parseInt(h.slice(0, 2), 16),
            g: parseInt(h.slice(2, 4), 16),
            b: parseInt(h.slice(4, 6), 16)
        };
    }

    function rgba(hex, a) {
        const { r, g, b } = hexToRgb(hex);
        return 'rgba(' + r + ', ' + g + ', ' + b + ', ' + a + ')';
    }

    function ensureCustomStyleEl() {
        let el = document.getElementById('themeCustomVars');
        if (!el) {
            el = document.createElement('style');
            el.id = 'themeCustomVars';
            document.head.appendChild(el);
        }
        return el;
    }

    function clearCustomVars() {
        const el = document.getElementById('themeCustomVars');
        if (el) el.textContent = '';
        document.documentElement.classList.remove('theme-custom');
    }

    function applyCustomVars(cfg) {
        const c = Object.assign({}, DEFAULT_CUSTOM, cfg || {});
        const css = ':root.theme-custom, html[data-theme="custom"] {\n'
            + '  --bg-outer: ' + c.bgOuter + ';\n'
            + '  --bg: ' + c.bg + ';\n'
            + '  --bg-panel: ' + c.bgPanel + ';\n'
            + '  --bg-raise: ' + c.bgPanel + ';\n'
            + '  --bg-input: ' + c.bgPanel + ';\n'
            + '  --gold: ' + c.accent + ';\n'
            + '  --gold-2: ' + c.accent2 + ';\n'
            + '  --gold-dim: ' + rgba(c.accent, 0.62) + ';\n'
            + '  --gold-ghost: ' + rgba(c.accent, 0.12) + ';\n'
            + '  --line: ' + rgba(c.accent, 0.18) + ';\n'
            + '  --line-soft: ' + rgba(c.accent, 0.10) + ';\n'
            + '  --line-strong: ' + rgba(c.accent, 0.38) + ';\n'
            + '  --text: ' + c.text + ';\n'
            + '  --text-2: ' + c.textMuted + ';\n'
            + '  --text-3: ' + rgba(c.textMuted, 0.72) + ';\n'
            + '}\n'
            + 'html[data-theme="custom"] body {\n'
            + '  background: ' + c.bgOuter + ' !important;\n'
            + '  background-image: none !important;\n'
            + '  color: ' + c.text + ';\n'
            + '}\n'
            + 'html[data-theme="custom"] body::before,\n'
            + 'html[data-theme="custom"] body::after { display: none !important; }\n';
        ensureCustomStyleEl().textContent = css;
        document.documentElement.classList.add('theme-custom');
    }

    function apply(id) {
        ensureChromeGuard();
        const theme = normalize(id);
        document.documentElement.setAttribute('data-theme', theme);
        setOverlayLayers(theme);

        if (theme === 'custom') {
            applyCustomVars(readCustom());
        } else {
            clearCustomVars();
        }

        // 非壁纸主题：清掉可能残留在 body 上的壁纸内联痕迹
        if (theme !== 'storm') {
            document.body.style.removeProperty('background');
            document.body.style.removeProperty('background-image');
        }

        try {
            localStorage.setItem(KEY, theme);
        } catch (e) { /* ignore */ }
        render();
        return theme;
    }

    function setTheme(id) {
        const prev = current();
        const next = apply(id);
        if (next === prev) return;
        const names = { storm: '风暴', classic: '琥珀', custom: '自定义' };
        const preset = PRESETS.find((p) => p.id === next);
        UI.toast('已切换主题：' + (names[next] || (preset && preset.name) || next), 'success');
    }

    function customSwatchStyle(cfg) {
        const c = cfg || readCustom();
        return 'background: linear-gradient(145deg, ' + c.accent + ' 0%, ' + c.bgPanel
            + ' 48%, ' + c.bgOuter + ' 100%);';
    }

    function render() {
        const grid = document.getElementById('themeGrid');
        if (!grid) return;
        const selected = current();
        const custom = readCustom();

        const presetHtml = PRESETS.map((t) => {
            const on = selected === t.id;
            return '<button type="button" class="theme-card' + (on ? ' is-active' : '')
                + '" data-theme="' + t.id + '" aria-pressed="' + (on ? 'true' : 'false') + '">'
                + '<div class="theme-swatch ' + t.swatchClass + '" aria-hidden="true"></div>'
                + '<div class="theme-card-body">'
                + '<strong>' + UI.escapeHtml(t.name) + '</strong>'
                + '</div>'
                + '<span class="theme-check" aria-hidden="true"></span>'
                + '</button>';
        }).join('');

        const customOn = selected === 'custom';
        const customHtml = ''
            + '<div class="theme-card theme-card-custom' + (customOn ? ' is-active' : '')
            + '" data-theme="custom" aria-pressed="' + (customOn ? 'true' : 'false') + '">'
            + '  <button type="button" class="theme-card-main" data-act="use-custom">'
            + '    <div class="theme-swatch" style="' + customSwatchStyle(custom) + '" aria-hidden="true"></div>'
            + '    <div class="theme-card-body">'
            + '      <strong>' + UI.escapeHtml(custom.name || '自定义') + '</strong>'
            + '    </div>'
            + '    <span class="theme-check" aria-hidden="true"></span>'
            + '  </button>'
            + '  <button type="button" class="btn-line theme-edit-btn" data-act="edit-custom">编辑</button>'
            + '</div>';

        grid.innerHTML = presetHtml + customHtml;
    }

    function openCustomEditor() {
        const cfg = readCustom();
        const prevTheme = current();
        let committed = false;
        const html = ''
            + '<div class="form-row"><label>名称</label>'
            + '<input id="tfName" class="input" maxlength="40" value="'
            + UI.escapeHtml(cfg.name || '自定义') + '"></div>'
            + '<div class="form-grid">'
            + '  <div class="form-row"><label>外层背景</label>'
            + '    <input id="tfBgOuter" class="input theme-color" type="color" value="'
            + UI.escapeHtml(cfg.bgOuter) + '"></div>'
            + '  <div class="form-row"><label>主背景</label>'
            + '    <input id="tfBg" class="input theme-color" type="color" value="'
            + UI.escapeHtml(cfg.bg) + '"></div>'
            + '</div>'
            + '<div class="form-grid">'
            + '  <div class="form-row"><label>面板</label>'
            + '    <input id="tfBgPanel" class="input theme-color" type="color" value="'
            + UI.escapeHtml(cfg.bgPanel) + '"></div>'
            + '  <div class="form-row"><label>强调色</label>'
            + '    <input id="tfAccent" class="input theme-color" type="color" value="'
            + UI.escapeHtml(cfg.accent) + '"></div>'
            + '</div>'
            + '<div class="form-grid">'
            + '  <div class="form-row"><label>强调亮色</label>'
            + '    <input id="tfAccent2" class="input theme-color" type="color" value="'
            + UI.escapeHtml(cfg.accent2) + '"></div>'
            + '  <div class="form-row"><label>主文字</label>'
            + '    <input id="tfText" class="input theme-color" type="color" value="'
            + UI.escapeHtml(cfg.text) + '"></div>'
            + '</div>'
            + '<div class="form-row"><label>次要文字</label>'
            + '<input id="tfTextMuted" class="input theme-color" type="color" value="'
            + UI.escapeHtml(cfg.textMuted) + '"></div>'
            + '<div class="theme-live-preview" id="tfPreview" aria-hidden="true">'
            + '  <span class="theme-live-chip">预览</span>'
            + '  <span class="theme-live-bar"></span>'
            + '</div>';

        function collect() {
            return {
                name: (document.getElementById('tfName').value || '自定义').trim(),
                bgOuter: document.getElementById('tfBgOuter').value,
                bg: document.getElementById('tfBg').value,
                bgPanel: document.getElementById('tfBgPanel').value,
                accent: document.getElementById('tfAccent').value,
                accent2: document.getElementById('tfAccent2').value,
                text: document.getElementById('tfText').value,
                textMuted: document.getElementById('tfTextMuted').value
            };
        }

        function paintPreview() {
            const c = collect();
            const box = document.getElementById('tfPreview');
            if (box) {
                box.style.background = 'linear-gradient(135deg, ' + c.bgOuter + ', ' + c.bg + ')';
                box.style.borderColor = rgba(c.accent, 0.35);
                const chip = box.querySelector('.theme-live-chip');
                const bar = box.querySelector('.theme-live-bar');
                if (chip) {
                    chip.style.background = c.accent;
                    chip.style.color = c.bgOuter;
                }
                if (bar) bar.style.background = rgba(c.accent2, 0.35);
            }
            // 整页即时预览（未写入 localStorage）
            document.documentElement.setAttribute('data-theme', 'custom');
            const sheet = document.getElementById('themeStormSheet');
            if (sheet) sheet.disabled = true;
            applyCustomVars(c);
        }

        function restorePrev() {
            if (committed) return;
            apply(prevTheme);
        }

        UI.Modal.open({
            title: '自定义主题',
            wide: true,
            html,
            buttons: [
                { label: '取消' },
                {
                    label: '恢复默认',
                    keepOpen: true,
                    onClick: () => {
                        const d = DEFAULT_CUSTOM;
                        document.getElementById('tfName').value = d.name;
                        document.getElementById('tfBgOuter').value = d.bgOuter;
                        document.getElementById('tfBg').value = d.bg;
                        document.getElementById('tfBgPanel').value = d.bgPanel;
                        document.getElementById('tfAccent').value = d.accent;
                        document.getElementById('tfAccent2').value = d.accent2;
                        document.getElementById('tfText').value = d.text;
                        document.getElementById('tfTextMuted').value = d.textMuted;
                        paintPreview();
                        return true;
                    }
                },
                {
                    label: '保存并启用',
                    primary: true,
                    onClick: () => {
                        const next = collect();
                        writeCustom(next);
                        committed = true;
                        apply('custom');
                        UI.toast('自定义主题已保存并启用', 'success');
                    }
                }
            ],
            mount: () => {
                paintPreview();
                document.querySelectorAll('#modalBody .theme-color, #tfName').forEach((el) => {
                    el.addEventListener('input', paintPreview);
                });
            },
            onClose: restorePrev
        });
    }

    function bind() {
        ensureChromeGuard();
        const grid = document.getElementById('themeGrid');
        if (grid && !grid.dataset.bound) {
            grid.dataset.bound = '1';
            grid.addEventListener('click', (e) => {
                const edit = e.target.closest('[data-act="edit-custom"]');
                if (edit) {
                    e.preventDefault();
                    e.stopPropagation();
                    openCustomEditor();
                    return;
                }
                const useCustom = e.target.closest('[data-act="use-custom"]');
                if (useCustom) {
                    setTheme('custom');
                    return;
                }
                const card = e.target.closest('.theme-card[data-theme]');
                if (!card) return;
                if (card.dataset.theme === 'custom') {
                    setTheme('custom');
                    return;
                }
                setTheme(card.dataset.theme);
            });
        }
        const editBtn = document.getElementById('editCustomThemeBtn');
        if (editBtn && !editBtn.dataset.bound) {
            editBtn.dataset.bound = '1';
            editBtn.addEventListener('click', () => openCustomEditor());
        }
        apply(current());
    }

    // 尽早：chrome 兜底 + custom 变量（head 脚本只切叠加层）
    try {
        ensureChromeGuard();
        const early = normalize(localStorage.getItem(KEY) || 'storm');
        if (early === 'custom') {
            document.documentElement.setAttribute('data-theme', 'custom');
            setOverlayLayers('custom');
            applyCustomVars(readCustom());
        }
    } catch (e) { /* ignore */ }

    window.Theme = {
        init: bind,
        load: render,
        current,
        set: setTheme,
        openCustomEditor,
        ensureChromeGuard
    };
})();
