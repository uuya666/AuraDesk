/**
 * 下拉框：把 <select class="select"> 换成自绘的圆角控件。
 *
 * 原生 select 的弹出层由操作系统绘制，一定是直角色块，跟这套暗色界面不搭；
 * 这里把 select 藏起来只当「取值 + 抛 change」的载体，控件和菜单都自己画。
 * 用法的代码不用改：仍然是 getElementById(id).value 与 addEventListener('change')。
 *
 * 多级（级联）模式：option 上带 data-depth / data-parent / data-path 时自动启用。
 * 菜单第一列只放一级项，鼠标移到带子项的项上，从右边再浮出一列，
 * 一列一层、可以一直往右开，不再用「　　└」缩进把所有层级铺在同一个列表里。
 */
(function () {
    /** 当前展开的那一个：同一时间只允许一个菜单 */
    let active = null;
    /** 鼠标从父项斜穿到子列时会短暂经过空白，留一点延时再收，避免闪烁 */
    let hideTimer = null;

    const MENU_PAD = 6;
    const SUB_GAP = 6;
    const MIN_WIDTH = 132;
    const CASCADE_MIN_WIDTH = 168;

    function currentText(select) {
        const option = select.options[select.selectedIndex];
        if (!option) return '';
        // 多级下拉显示全路径（生活电器 / 电热水壶），比缩进符好认
        return (option.getAttribute('data-path') || option.textContent).trim();
    }

    /** 原生 select 变了（含代码里直接赋值后调用）就把按钮文案同步过来 */
    function sync(select) {
        const box = select.closest('.select-box');
        if (!box) return;
        const label = box.querySelector('.select-trigger-text');
        if (label) label.textContent = currentText(select);
    }

    function enhance(select) {
        if (select.dataset.enhanced === '1') {
            sync(select);
            return;
        }
        if (select.closest('.select-box')) return;
        select.dataset.enhanced = '1';

        const box = document.createElement('div');
        box.className = 'select-box';
        select.parentNode.insertBefore(box, select);
        box.appendChild(select);

        const trigger = document.createElement('button');
        trigger.type = 'button';
        trigger.className = 'select-trigger';
        trigger.setAttribute('aria-haspopup', 'listbox');
        trigger.setAttribute('aria-expanded', 'false');
        trigger.innerHTML = '<span class="select-trigger-text"></span><span class="select-caret"></span>';
        box.appendChild(trigger);

        trigger.addEventListener('click', (e) => {
            e.stopPropagation();
            if (active && active.box === box) close();
            else open(box);
        });

        trigger.addEventListener('keydown', (e) => {
            if (e.key === 'ArrowDown' || e.key === 'Enter' || e.key === ' ') {
                e.preventDefault();
                open(box);
            }
        });

        select.addEventListener('change', () => sync(select));

        // 选项是运行时填的（fillFilters / dictOptions），填完顺手刷新文案
        new MutationObserver(() => sync(select)).observe(select, { childList: true });
        sync(select);
    }

    /* ---------------- 选项树 ---------------- */

    /** 有 data-depth 就说明这个下拉是多级的（分类），其余普通下拉走单列渲染 */
    function isCascade(select) {
        return !!select.querySelector('option[data-depth]');
    }

    function readNodes(select) {
        const nodes = [];
        Array.prototype.forEach.call(select.options, (option, index) => {
            nodes.push({
                index,
                value: option.value,
                depth: Number(option.getAttribute('data-depth')) || 1,
                parent: option.getAttribute('data-parent') || '',
                label: option.textContent.trim(),
                path: (option.getAttribute('data-path') || option.textContent).trim(),
                children: []
            });
        });
        return nodes;
    }

    /** 按 data-parent 把平铺的 option 拼回树；父项被过滤掉（停用）的子项会落到根列，不会丢 */
    function linkTree(nodes) {
        const byValue = new Map();
        nodes.forEach((node) => {
            if (node.value !== '') byValue.set(node.value, node);
        });
        const roots = [];
        nodes.forEach((node) => {
            const parent = node.parent ? byValue.get(node.parent) : null;
            if (parent) parent.children.push(node);
            else roots.push(node);
        });
        return { roots, byValue };
    }

    /** 当前选中项往上回溯的整条链，用来在菜单里标出「现在选的是这一支」 */
    function selectedChain(byValue, select) {
        const chain = new Set();
        let node = byValue.get(select.value);
        let guard = 0;
        while (node && guard++ < 16) {
            chain.add(node.value);
            node = node.parent ? byValue.get(node.parent) : null;
        }
        return chain;
    }

    /* ---------------- 菜单 ---------------- */

    function buildColumn(list, level) {
        const col = document.createElement('div');
        col.className = 'select-col';
        col.dataset.level = String(level);

        list.forEach((node) => {
            const item = document.createElement('button');
            item.type = 'button';
            item.className = 'select-option' + (node.children.length ? ' has-kids' : '');
            item.dataset.index = String(node.index);
            item.dataset.level = String(level);
            item.dataset.value = node.value;
            item.setAttribute('role', 'option');
            item.setAttribute('aria-selected', node.index === active.select.selectedIndex ? 'true' : 'false');
            if (active.chain.has(node.value)) item.classList.add('on-path');
            item.textContent = node.label;
            col.appendChild(item);
        });

        if (!list.length) {
            const empty = document.createElement('div');
            empty.className = 'select-empty';
            empty.textContent = '暂无可选项';
            col.appendChild(empty);
        }
        return col;
    }

    function entryAt(level) {
        return active ? active.columns[level] : null;
    }

    function findItem(level, value) {
        const entry = entryAt(level);
        if (!entry) return null;
        return Array.prototype.find.call(entry.col.children,
            (el) => el.classList.contains('select-option') && el.dataset.value === value) || null;
    }

    /** 从 level 起（含）把右侧列全部收掉 */
    function closeFrom(level) {
        if (!active) return;
        for (let i = active.columns.length - 1; i >= level; i--) {
            const entry = active.columns[i];
            if (entry && entry.col) entry.col.remove();
            active.columns.length = i;
        }
        if (active.level >= level) active.level = Math.max(level - 1, 0);
    }

    function openColumn(level, anchor, node) {
        if (!active || !node || !node.children.length) return;
        closeFrom(level);
        const col = buildColumn(node.children, level);
        active.menu.appendChild(col);
        active.columns[level] = { col, anchor };
        active.level = level;
        layoutColumns();
    }

    /** 子列贴着父项浮出：纵向对齐父项，右边放不下就翻到左侧 */
    function layoutColumns() {
        if (!active) return;
        const m = active.menu.getBoundingClientRect();
        for (let level = 1; level < active.columns.length; level++) {
            const entry = active.columns[level];
            if (!entry || !entry.col || !entry.anchor.isConnected) continue;
            const parentCol = entryAt(level - 1);
            if (!parentCol) continue;

            const a = entry.anchor.getBoundingClientRect();
            const p = parentCol.col.getBoundingClientRect();
            const width = entry.col.offsetWidth;
            const height = entry.col.offsetHeight;

            let top = a.top - m.top - MENU_PAD;
            const limit = window.innerHeight - 8 - height - m.top;
            if (top > limit) top = Math.max(MENU_PAD, limit);
            entry.col.style.top = top + 'px';

            let left = p.right - m.left + SUB_GAP;
            if (m.left + left + width > window.innerWidth - 8) {
                left = p.left - m.left - width - SUB_GAP;
                entry.col.classList.add('flip');
            } else {
                entry.col.classList.remove('flip');
            }
            entry.col.style.left = left + 'px';
        }
    }

    function open(box) {
        close();
        const select = box.querySelector('select');
        const trigger = box.querySelector('.select-trigger');
        const cascade = isCascade(select);

        const nodes = readNodes(select);
        const { roots, byValue } = linkTree(nodes);

        const menu = document.createElement('div');
        menu.className = 'select-menu' + (cascade ? ' cascade' : '');
        menu.setAttribute('role', 'listbox');

        document.body.appendChild(menu);
        box.classList.add('open');
        trigger.setAttribute('aria-expanded', 'true');
        active = {
            box, select, trigger, menu, cascade, byValue,
            columns: [],
            level: 0,
            chain: selectedChain(byValue, select)
        };

        const rootCol = buildColumn(roots, 0);
        menu.appendChild(rootCol);
        active.columns.push({ col: rootCol, anchor: null });

        // 先让菜单可见再量尺寸：display:none 时 offsetHeight 是 0，翻不翻得上会算错
        menu.classList.add('open');
        place();

        if (cascade) expandToSelected();
        focusSelected();

        menu.addEventListener('mouseover', onMenuHover);
        menu.addEventListener('click', onMenuClick);

        document.addEventListener('click', onDocumentClick, true);
        document.addEventListener('keydown', onKeydown, true);
        document.addEventListener('scroll', onScroll, true);
        window.addEventListener('resize', place);
    }

    function close() {
        if (!active) return;
        const { box, trigger, menu } = active;
        clearTimeout(hideTimer);
        menu.remove();
        box.classList.remove('open');
        trigger.setAttribute('aria-expanded', 'false');
        active = null;

        document.removeEventListener('click', onDocumentClick, true);
        document.removeEventListener('keydown', onKeydown, true);
        document.removeEventListener('scroll', onScroll, true);
        window.removeEventListener('resize', place);
    }

    /** 贴着按钮下沿展开；下面放不下就翻到上面，宽度不窄于按钮 */
    function place() {
        if (!active) return;
        const rect = active.trigger.getBoundingClientRect();
        const menu = active.menu;
        const width = Math.max(rect.width, active.cascade ? CASCADE_MIN_WIDTH : MIN_WIDTH);
        const height = menu.offsetHeight;

        const gap = 6;
        let top = rect.bottom + gap;
        if (top + height > window.innerHeight - 8) top = Math.max(8, rect.top - height - gap);

        const menuWidth = width;
        menu.style.width = menuWidth + 'px';
        menu.style.left = Math.max(8, Math.min(rect.left, window.innerWidth - menuWidth - 8)) + 'px';
        menu.style.top = top + 'px';

        const root = entryAt(0);
        if (root) root.col.style.width = '100%';

        layoutColumns();
    }

    /** 打开时把选中项所在的那几列依次展开，用户一眼看到当前值在哪一支 */
    function expandToSelected() {
        // 先自下而上攒出「根 → 选中项」的路径，再自上而下逐层展开；
        // 反过来一层层找父项是不行的：父项的父项在更靠左的列里，还没展开就找不着。
        const path = [];
        let node = active.byValue.get(active.select.value);
        let guard = 0;
        while (node && guard++ < 16) {
            path.unshift(node);
            node = node.parent ? active.byValue.get(node.parent) : null;
        }

        let level = 0;
        for (let i = 1; i < path.length; i++) {
            const anchor = findItem(level, path[i - 1].value);
            if (!anchor) break;
            openColumn(level + 1, anchor, path[i - 1]);
            level += 1;
        }
    }

    function focusItem(item, scroll) {
        if (!active || !item) return;
        const col = item.parentNode;
        Array.prototype.forEach.call(col.querySelectorAll('.select-option'), (el) => {
            el.classList.toggle('focus', el === item);
        });
        if (scroll) item.scrollIntoView({ block: 'nearest' });
    }

    /** 键盘焦点落在最深一列的选中项上，没有选中就落在第一列第一项 */
    function focusSelected() {
        if (!active) return;
        for (let i = active.columns.length - 1; i >= 0; i--) {
            const entry = entryAt(i);
            const hit = entry && entry.col.querySelector('.select-option[aria-selected="true"]');
            if (hit) {
                active.level = i;
                focusItem(hit, false);
                return;
            }
        }
        const first = entryAt(0);
        if (first) {
            active.level = 0;
            focusItem(first.col.querySelector('.select-option'), false);
        }
    }

    function currentItem() {
        const entry = entryAt(active.level);
        if (!entry) return null;
        return entry.col.querySelector('.select-option.focus') || entry.col.querySelector('.select-option');
    }

    function moveFocus(step) {
        const item = currentItem();
        if (!item) return;
        const items = Array.prototype.slice.call(item.parentNode.querySelectorAll('.select-option'));
        if (!items.length) return;
        const next = items[(items.indexOf(item) + step + items.length) % items.length];
        focusItem(next, true);
    }

    function onMenuHover(e) {
        if (!active || !active.cascade) return;
        const item = e.target.closest('.select-option');
        if (!item || !active.menu.contains(item)) return;

        const level = Number(item.dataset.level);
        const node = active.byValue.get(item.dataset.value);
        if (!node) return;

        clearTimeout(hideTimer);
        active.level = level;

        if (node.children.length) {
            const opened = entryAt(level + 1);
            if (!opened || opened.anchor !== item) openColumn(level + 1, item, node);
            return;
        }
        // 叶子项：等一小会儿，鼠标从父项斜穿到子列的路上不误关
        hideTimer = setTimeout(() => {
            if (active && active.level <= level) closeFrom(level + 1);
        }, 160);
    }

    function onMenuClick(e) {
        const item = e.target.closest('.select-option');
        if (!item) return;
        pick(Number(item.dataset.index));
    }

    function pick(index) {
        if (!active) return;
        const { select } = active;
        close();
        if (index === select.selectedIndex) return;
        select.selectedIndex = index;
        sync(select);
        select.dispatchEvent(new Event('change', { bubbles: true }));
    }

    function onDocumentClick(e) {
        if (!active) return;
        if (active.box.contains(e.target) || active.menu.contains(e.target)) return;
        close();
    }

    function onKeydown(e) {
        if (!active) return;

        if (e.key === 'Escape') {
            const trigger = active.trigger;
            close();
            trigger.focus({ preventScroll: true });
            return;
        }

        const item = currentItem();
        const node = item ? active.byValue.get(item.dataset.value) : null;

        if (e.key === 'ArrowDown') {
            e.preventDefault();
            moveFocus(1);
        } else if (e.key === 'ArrowUp') {
            e.preventDefault();
            moveFocus(-1);
        } else if (e.key === 'ArrowRight') {
            if (node && node.children.length) {
                e.preventDefault();
                openColumn(Number(item.dataset.level) + 1, item, node);
                const first = entryAt(active.level);
                if (first) focusItem(first.col.querySelector('.select-option'), true);
            }
        } else if (e.key === 'ArrowLeft') {
            if (active.level > 0) {
                e.preventDefault();
                const level = active.level;
                closeFrom(level);
                active.level = level - 1;
                const parent = findItem(active.level, node && node.parent);
                if (parent) focusItem(parent, true);
            }
        } else if (e.key === 'Enter' || e.key === ' ') {
            e.preventDefault();
            if (item) pick(Number(item.dataset.index));
        } else if (e.key === 'Tab') {
            close();
        }
    }

    function onScroll(e) {
        // 菜单自己滚（选项多时）不算，其余滚动一律收起，避免菜单飘在原地
        if (active && active.menu.contains(e.target)) return;
        close();
    }

    function enhanceAll(root) {
        (root || document).querySelectorAll('select.select').forEach(enhance);
    }

    /** 代码里直接改了 select.value（不是用户点的）之后，调一下把按钮文案刷新 */
    function syncSelects(root) {
        (root || document).querySelectorAll('select.select').forEach(sync);
    }

    // 弹窗里的表单是运行时插进来的，插进来就顺手增强
    new MutationObserver((records) => {
        records.forEach((record) => {
            record.addedNodes.forEach((node) => {
                if (node.nodeType !== 1) return;
                if (node.matches && node.matches('select.select')) enhance(node);
                if (node.querySelectorAll) enhanceAll(node);
            });
        });
    }).observe(document.body, { childList: true, subtree: true });

    enhanceAll();

    window.UI = window.UI || {};
    window.UI.syncSelects = syncSelects;
})();
