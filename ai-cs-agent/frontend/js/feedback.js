/**
 * 意见反馈：设置页提交（含图片），管理页处理。
 */
(function () {
    const MAX_IMAGES = 6;

    function statusTag(code) {
        return '<span class="tag ' + ({
            PENDING: 'tag-pending',
            PROCESSING: 'tag-processing',
            RESOLVED: 'tag-resolved',
            CLOSED: 'tag-closed'
        }[code] || '') + '">' + UI.label('feedbackStatus', code) + '</span>';
    }

    function thumbsHtml(urls, removable) {
        return (urls || []).map((url, i) =>
            '<div class="fb-thumb">'
            + '<img src="' + UI.escapeHtml(url) + '" alt="">'
            + (removable ? '<button type="button" data-rm="' + i + '" aria-label="移除">✕</button>' : '')
            + '</div>'
        ).join('');
    }

    const FeedbackPage = {
        images: [],
        mine: { pageNum: 1, pageSize: 10, total: 0, pages: 0 },

        init() {
            const add = document.getElementById('fbAddImg');
            const file = document.getElementById('fbFile');
            const thumbs = document.getElementById('fbThumbs');
            if (!add || !file) return;

            add.addEventListener('click', () => file.click());
            file.addEventListener('change', () => this.onFiles(file.files));
            thumbs.addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-rm]');
                if (!btn) return;
                this.images.splice(Number(btn.dataset.rm), 1);
                this.renderThumbs();
            });
            document.getElementById('fbSubmit').addEventListener('click', () => this.submit());
            document.getElementById('fbMineRefresh').addEventListener('click', () => this.loadMine());
            document.getElementById('fbMinePager').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-page]');
                if (!btn || btn.disabled) return;
                if (btn.dataset.page === 'prev' && this.mine.pageNum > 1) this.mine.pageNum -= 1;
                if (btn.dataset.page === 'next' && this.mine.pageNum < this.mine.pages) this.mine.pageNum += 1;
                this.loadMine();
            });
            this.renderThumbs();
        },

        renderThumbs() {
            const thumbs = document.getElementById('fbThumbs');
            const add = document.getElementById('fbAddImg');
            thumbs.innerHTML = thumbsHtml(this.images, true);
            add.hidden = this.images.length >= MAX_IMAGES;
        },

        async onFiles(list) {
            const fileInput = document.getElementById('fbFile');
            const files = Array.from(list || []);
            fileInput.value = '';
            for (const file of files) {
                if (this.images.length >= MAX_IMAGES) {
                    UI.toast('最多上传 ' + MAX_IMAGES + ' 张图片', 'error');
                    break;
                }
                try {
                    const data = await Api.uploadFeedbackImage(file);
                    if (data && data.url) this.images.push(data.url);
                } catch (e) {
                    UI.toast(e.message, 'error');
                }
            }
            this.renderThumbs();
        },

        async submit() {
            const title = document.getElementById('fbTitle').value.trim();
            const content = document.getElementById('fbContent').value.trim();
            if (!title || !content) {
                UI.toast('请填写标题和详细说明', 'error');
                return;
            }
            const btn = document.getElementById('fbSubmit');
            btn.disabled = true;
            try {
                await Api.createFeedback({ title, content, images: this.images.slice() });
                UI.toast('已提交', 'success');
                document.getElementById('fbTitle').value = '';
                document.getElementById('fbContent').value = '';
                this.images = [];
                this.renderThumbs();
                this.mine.pageNum = 1;
                this.loadMine();
            } catch (e) {
                UI.toast(e.message, 'error');
            } finally {
                btn.disabled = false;
            }
        },

        async loadMine() {
            try {
                const data = await Api.myFeedback({
                    pageNum: this.mine.pageNum,
                    pageSize: this.mine.pageSize
                });
                this.mine.total = data.total;
                this.mine.pages = data.pages;
                const tbody = document.getElementById('fbMineTbody');
                const list = data.list || [];
                if (!list.length) {
                    tbody.innerHTML = '<tr><td colspan="4" style="text-align:center;color:var(--text-3);padding:36px">还没有提交过反馈</td></tr>';
                } else {
                    tbody.innerHTML = list.map((row) =>
                        '<tr>'
                        + '<td>' + UI.escapeHtml(row.title)
                        + (row.images && row.images.length ? '<div class="fb-mini">' + thumbsHtml(row.images, false) + '</div>' : '')
                        + '</td>'
                        + '<td>' + statusTag(row.status) + '</td>'
                        + '<td>' + UI.escapeHtml(row.reply || '—') + '</td>'
                        + '<td class="cell-mono">' + UI.fmtDateTime(row.createdAt) + '</td>'
                        + '</tr>'
                    ).join('');
                }
                document.getElementById('fbMinePager').innerHTML = '共 ' + this.mine.total + ' 条 · 第 '
                    + this.mine.pageNum + ' / ' + Math.max(this.mine.pages, 1) + ' 页'
                    + '<button class="btn-ghost" data-page="prev"' + (this.mine.pageNum <= 1 ? ' disabled' : '') + '>上一页</button>'
                    + '<button class="btn-ghost" data-page="next"' + (this.mine.pageNum >= this.mine.pages ? ' disabled' : '') + '>下一页</button>';
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        }
    };

    const FeedbackAdmin = {
        state: { pageNum: 1, pageSize: 10, status: '', keyword: '', total: 0, pages: 0 },
        cache: [],

        init() {
            const status = document.getElementById('fbAdminStatus');
            const keyword = document.getElementById('fbAdminKeyword');
            if (!status) return;
            status.innerHTML = UI.dictOptions('feedbackStatus', '全部状态');
            status.addEventListener('change', (e) => {
                this.state.status = e.target.value;
                this.state.pageNum = 1;
                this.load();
            });
            let timer = null;
            keyword.addEventListener('input', (e) => {
                clearTimeout(timer);
                timer = setTimeout(() => {
                    this.state.keyword = e.target.value.trim();
                    this.state.pageNum = 1;
                    this.load();
                }, 320);
            });
            document.getElementById('fbAdminRefresh').addEventListener('click', () => this.load());
            document.getElementById('fbAdminTbody').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-act]');
                if (!btn) return;
                const id = Number(btn.dataset.id);
                if (btn.dataset.act === 'detail') this.openDetail(id);
                if (btn.dataset.act === 'delete') this.remove(id);
            });
            document.getElementById('fbAdminPager').addEventListener('click', (e) => {
                const btn = e.target.closest('button[data-page]');
                if (!btn || btn.disabled) return;
                if (btn.dataset.page === 'prev' && this.state.pageNum > 1) this.state.pageNum -= 1;
                if (btn.dataset.page === 'next' && this.state.pageNum < this.state.pages) this.state.pageNum += 1;
                this.load();
            });
        },

        async load() {
            try {
                const data = await Api.feedbackPage({
                    pageNum: this.state.pageNum,
                    pageSize: this.state.pageSize,
                    status: this.state.status,
                    keyword: this.state.keyword
                });
                this.state.total = data.total;
                this.state.pages = data.pages;
                this.cache = data.list || [];
                const tbody = document.getElementById('fbAdminTbody');
                if (!this.cache.length) {
                    tbody.innerHTML = '<tr><td colspan="7" style="text-align:center;color:var(--text-3);padding:36px">没有匹配的反馈</td></tr>';
                } else {
                    tbody.innerHTML = this.cache.map((row) =>
                        '<tr>'
                        + '<td class="cell-mono">#' + row.id + '</td>'
                        + '<td>' + UI.escapeHtml(row.customerName) + '</td>'
                        + '<td>' + UI.escapeHtml(row.title) + '</td>'
                        + '<td>' + ((row.images && row.images.length) || 0) + '</td>'
                        + '<td>' + statusTag(row.status) + '</td>'
                        + '<td class="cell-mono">' + UI.fmtDateTime(row.createdAt) + '</td>'
                        + '<td><div class="row-actions">'
                        + '<button class="link-btn" data-act="detail" data-id="' + row.id + '">处理</button>'
                        + '<button class="link-btn muted" data-act="delete" data-id="' + row.id + '">删除</button>'
                        + '</div></td>'
                        + '</tr>'
                    ).join('');
                }
                document.getElementById('fbAdminPager').innerHTML = '共 ' + this.state.total + ' 条 · 第 '
                    + this.state.pageNum + ' / ' + Math.max(this.state.pages, 1) + ' 页'
                    + '<button class="btn-ghost" data-page="prev"' + (this.state.pageNum <= 1 ? ' disabled' : '') + '>上一页</button>'
                    + '<button class="btn-ghost" data-page="next"' + (this.state.pageNum >= this.state.pages ? ' disabled' : '') + '>下一页</button>';
                if (window.UI && UI.syncSelects) UI.syncSelects();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        },

        openDetail(id) {
            const item = this.cache.find((r) => Number(r.id) === id);
            if (!item) return;
            this.closeHandlePop();
            UI.Modal.open({
                title: '处理反馈 #' + item.id,
                wide: true,
                html: ''
                    + '<div class="form-row"><label>用户</label><div>' + UI.escapeHtml(item.customerName) + '</div></div>'
                    + '<div class="form-row"><label>标题</label><div>' + UI.escapeHtml(item.title) + '</div></div>'
                    + '<div class="form-row"><label>内容</label><div class="fb-body">' + UI.escapeHtml(item.content) + '</div></div>'
                    + (item.images && item.images.length
                        ? '<div class="form-row"><label>图片</label><div class="fb-thumbs">' + thumbsHtml(item.images, false) + '</div></div>'
                        : '')
                    + '<div class="form-row"><label>处理状态</label>'
                    + '<div id="fbCurrentStatus">' + statusTag(item.status) + '</div>'
                    + '<div class="fb-handle-actions">'
                    + '<button type="button" class="btn-line" id="fbOpenHandle">处理</button>'
                    + '</div></div>'
                    + '<div class="form-row"><label>回复</label><textarea id="fbHandleReply" maxlength="2000">'
                    + UI.escapeHtml(item.reply || '') + '</textarea></div>',
                buttons: [
                    { label: '取消' },
                    {
                        label: '保存',
                        primary: true,
                        onClick: async () => {
                            try {
                                await Api.handleFeedback(item.id, {
                                    status: item.status || 'PENDING',
                                    reply: document.getElementById('fbHandleReply').value.trim()
                                });
                                UI.toast('已更新', 'success');
                                this.load();
                                return false;
                            } catch (e) {
                                UI.toast(e.message, 'error');
                                return true;
                            }
                        }
                    }
                ],
                onClose: () => this.closeHandlePop(),
                mount: () => {
                    document.getElementById('fbOpenHandle').addEventListener('click', () => this.openHandlePop(item));
                }
            });
        },

        openHandlePop(item) {
            this.closeHandlePop();
            const modal = document.getElementById('modal');
            if (!modal) return;
            const mask = document.createElement('div');
            mask.className = 'fb-pop-mask';
            mask.id = 'fbHandlePop';
            mask.innerHTML = ''
                + '<div class="fb-pop" role="dialog" aria-labelledby="fbPopTitle">'
                + '  <div class="fb-pop-head" id="fbPopTitle">更改处理状态</div>'
                + '  <div class="fb-pop-body">'
                + '    <div class="form-row" style="margin-bottom:0"><label>处理状态</label>'
                + '      <select id="fbHandleStatus" class="select">' + UI.dictOptions('feedbackStatus') + '</select>'
                + '    </div>'
                + '  </div>'
                + '  <div class="fb-pop-foot">'
                + '    <button type="button" class="btn-ghost" data-act="cancel">取消</button>'
                + '    <button type="button" class="btn-primary" data-act="save">保存</button>'
                + '  </div>'
                + '</div>';
            modal.appendChild(mask);
            const select = document.getElementById('fbHandleStatus');
            select.value = item.status || 'PENDING';
            if (window.UI && UI.syncSelects) UI.syncSelects();
            mask.addEventListener('click', (e) => {
                if (e.target === mask || e.target.closest('[data-act="cancel"]')) {
                    this.closeHandlePop();
                }
            });
            mask.querySelector('[data-act="save"]').addEventListener('click', async () => {
                const status = document.getElementById('fbHandleStatus').value;
                const replyEl = document.getElementById('fbHandleReply');
                try {
                    await Api.handleFeedback(item.id, {
                        status,
                        reply: replyEl ? replyEl.value.trim() : (item.reply || '')
                    });
                    item.status = status;
                    const box = document.getElementById('fbCurrentStatus');
                    if (box) box.innerHTML = statusTag(status);
                    UI.toast('状态已更新', 'success');
                    this.closeHandlePop();
                    this.load();
                } catch (e) {
                    UI.toast(e.message, 'error');
                }
            });
        },

        closeHandlePop() {
            const pop = document.getElementById('fbHandlePop');
            if (pop) pop.remove();
        },

        async remove(id) {
            const ok = await UI.confirmDialog('删除反馈', '删除后无法恢复', '删除');
            if (!ok) return;
            try {
                await Api.deleteFeedback(id);
                UI.toast('已删除', 'success');
                this.load();
            } catch (e) {
                UI.toast(e.message, 'error');
            }
        }
    };

    window.FeedbackPage = FeedbackPage;
    window.FeedbackAdmin = FeedbackAdmin;
})();
