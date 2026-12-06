/**
 * 登录 / 注册模块（前端侧）
 *
 * 身份由服务端会话（JSESSIONID）承载，这里只做四件事：
 *   1. guard()            —— 启动守卫：已登录直接放行，未登录弹层并等到登录/注册成功
 *   2. 登录表单提交       —— 手机号 / 账号两种方式，切换后标签、提示、校验规则一起变
 *   3. 注册表单提交       —— 注册成功服务端直接建会话，等于注册即登录
 *   4. onUnauthorized()   —— 任何接口回 401 时把用户送回登录层
 *
 * 登录人资料通过 Api.authMe() / Api.login() / Api.register() 取得，顶栏与业务上下文
 * 都用这一份，不再由前端猜「当前是谁」。
 */
(function () {
    /** 当前登录用户（LoginUserVO），未登录为 null */
    let user = null;

    /** guard() 挂起时的 resolve：登录成功后把控制权交回 boot() */
    let pending = null;

    /** 会话中途失效时，重新登录后整页刷新一遍，避免拿着旧数据继续渲染 */
    let reloadAfterLogin = false;

    /** 表单当前模式：login / register */
    let mode = 'login';

    /** 登录方式：PHONE 手机号 / ACCOUNT 账号 */
    let loginType = 'PHONE';

    /** 注册页短信重发倒计时定时器 */
    let smsCountdownTimer = null;

    /** 手机号规则：11 位、1 开头、第二位 3~9 */
    const PHONE_RE = /^1[3-9]\d{9}$/;

    /** 账号规则：字母开头，4~20 位字母 / 数字 / 下划线 */
    const ACCOUNT_RE = /^[A-Za-z][A-Za-z0-9_]{3,19}$/;

    /** 按钮文案：[常态, 提交中] */
    const SUBMIT_TEXT = {
        login: ['登 录', '登录中…'],
        register: ['创建账号', '注册中…']
    };

    const el = (id) => document.getElementById(id);

    const errorBox = (target) => el((target || mode) === 'register' ? 'registerError' : 'loginError');

    function setError(message, target) {
        const box = errorBox(target);
        if (box) box.textContent = message || '';
    }

    function clearErrors() {
        ['loginError', 'registerError'].forEach((id) => {
            const box = el(id);
            if (box) box.textContent = '';
        });
    }

    function markInvalid(input, invalid) {
        if (input) input.classList.toggle('is-invalid', !!invalid);
    }

    /**
     * 手机号逐项校验，返回具体问题；合规返回 null。
     * 分开判断是为了告诉用户到底哪一步不对（位数、开头、第二位），而不是笼统一句「格式错误」。
     */
    function phoneProblem(raw) {
        const value = (raw || '').trim();
        if (!value) return '请输入手机号';
        if (/[^\d]/.test(value)) return '手机号只能包含数字，请去掉空格、字母或符号';
        if (value.length !== 11) return '手机号应为 11 位数字，当前输入了 ' + value.length + ' 位';
        if (value.charAt(0) !== '1') return '手机号应以 1 开头（大陆手机号不带区号）';
        if (!/[3-9]/.test(value.charAt(1))) return '手机号第二位应为 3~9，请检查号码是否正确';
        return null;
    }

    /** 用户名/账号逐项校验；选填时传空串应提前跳过 */
    function accountProblem(raw) {
        const value = (raw || '').trim();
        if (!value) return '请输入用户名';
        if (!/^[A-Za-z]/.test(value)) return '用户名需以字母开头';
        if (value.length < 4) return '用户名至少 4 位，当前 ' + value.length + ' 位';
        if (value.length > 20) return '用户名最多 20 位';
        if (!/^[A-Za-z0-9_]+$/.test(value)) return '用户名只能包含字母、数字或下划线，不能有空格或中文';
        return null;
    }

    /** 判断一个值更像手机号还是账号，用于「记住上次登录方式」 */
    function looksLikePhone(value) {
        return PHONE_RE.test((value || '').trim());
    }

    function setBusy(busy, target) {
        const key = target || mode;
        const btn = el(key === 'register' ? 'registerSubmit' : 'loginSubmit');
        if (!btn) return;
        const text = SUBMIT_TEXT[key];
        btn.disabled = busy;
        btn.textContent = busy ? text[1] : text[0];
    }

    /** 切换手机号 / 账号登录：标签、占位、输入类型、长度限制一起换 */
    function setLoginType(next) {
        loginType = next === 'ACCOUNT' ? 'ACCOUNT' : 'PHONE';
        const phoneMode = loginType === 'PHONE';

        const label = el('loginAccountLabel');
        const toggle = el('loginTypeToggle');
        const input = el('loginAccount');
        if (label) label.textContent = phoneMode ? '手机号' : '账号';
        if (toggle) toggle.textContent = phoneMode ? '用账号登录' : '用手机号登录';
        if (input) {
            input.type = phoneMode ? 'tel' : 'text';
            input.setAttribute('inputmode', phoneMode ? 'numeric' : 'text');
            input.maxLength = phoneMode ? 11 : 20;
            // 浮动标签依赖空格 placeholder，提示文案改写在 label 上
            input.placeholder = ' ';
            markInvalid(input, false);
        }
        setError('', 'login');
    }

    /** 切登录 / 注册：换面板、清报错，光标落到该模式第一个空输入框 */
    function setMode(next) {
        mode = next === 'register' ? 'register' : 'login';

        document.querySelectorAll('[data-auth-mode]').forEach((btn) => {
            const active = btn.dataset.authMode === mode;
            btn.classList.toggle('is-active', active);
            btn.setAttribute('aria-selected', active ? 'true' : 'false');
        });
        document.querySelectorAll('[data-auth-pane]').forEach((pane) => {
            pane.hidden = pane.dataset.authPane !== mode;
        });

        clearErrors();
        if (mode === 'login') {
            refreshCaptcha();
        }

        setTimeout(() => {
            let target;
            if (mode === 'register') {
                target = el('registerAccount');
            } else {
                target = el('loginAccount').value ? el('loginPassword') : el('loginAccount');
            }
            if (target) target.focus();
        }, 40);
    }

    function showLayer(message) {
        const layer = el('loginLayer');
        if (!layer) return;
        layer.classList.add('open');
        setMode('login');

        // 账号记在本地，退出/过期后回来只需输密码；密码永远不缓存
        const account = el('loginAccount');
        if (account && !account.value) {
            let last = '';
            try {
                last = localStorage.getItem('aura.account') || '';
            } catch (e) { /* 隐身模式可能禁用 localStorage，忽略 */ }
            account.value = last;
            // 上次用账号登录的，回来仍停在账号方式，不用手动切
            if (last) setLoginType(looksLikePhone(last) ? 'PHONE' : 'ACCOUNT');
        }
        const password = el('loginPassword');
        if (password) password.value = '';
        const captcha = el('loginCaptcha');
        if (captcha) captcha.value = '';
        setError(message || '');
        // setMode('login') 里已经刷过验证码，这里不再重复请求
        setTimeout(() => {
            const target = account && account.value ? password : account;
            if (target) target.focus();
        }, 60);
    }

    /** 拉取并展示图形验证码；点图可刷新，失败时清空图片避免展示过期码 */
    async function refreshCaptcha() {
        const btn = el('loginCaptchaBtn');
        const img = el('loginCaptchaImg');
        const input = el('loginCaptcha');
        if (!img) return;
        if (btn) btn.classList.add('is-loading');
        try {
            const data = await Api.captcha();
            if (data && data.imageBase64) {
                img.src = 'data:image/png;base64,' + data.imageBase64;
            }
            if (input) input.value = '';
        } catch (e) {
            img.removeAttribute('src');
            setError(e.message || '验证码加载失败，请点击重试', 'login');
        } finally {
            if (btn) btn.classList.remove('is-loading');
        }
    }

    function hideLayer() {
        const layer = el('loginLayer');
        if (layer) layer.classList.remove('open');
        clearErrors();
        // 注册模式下的口令 / 短信码不留在 DOM 里
        const registerPassword = el('registerPassword');
        const registerConfirm = el('registerConfirm');
        const registerSms = el('registerSmsCode');
        if (registerPassword) registerPassword.value = '';
        if (registerConfirm) registerConfirm.value = '';
        if (registerSms) registerSms.value = '';
        stopSmsCountdown();
    }

    /** 登录 / 注册成功后的共同收尾：记住账号、关层、把控制权交回 boot() */
    function afterAuthed(account) {
        try {
            localStorage.setItem('aura.account', account);
        } catch (e) { /* 忽略：只是下次少输一次 */ }
        hideLayer();
        if (reloadAfterLogin) {
            location.reload();
            return;
        }
        if (pending) {
            const resolve = pending;
            pending = null;
            resolve(user);
        }
    }

    async function submitLogin() {
        const input = el('loginAccount');
        const account = input.value.trim();
        const password = el('loginPassword').value;
        const captchaInput = el('loginCaptcha');
        const captcha = captchaInput ? captchaInput.value.trim() : '';

        // 手机号方式才做格式校验：账号是老用户自定的，登录时不该因为格式细节被挡住
        if (loginType === 'PHONE') {
            const problem = phoneProblem(account);
            if (problem) {
                markInvalid(input, true);
                setError(problem, 'login');
                input.focus();
                return;
            }
        } else if (!account) {
            markInvalid(input, true);
            setError('请输入账号', 'login');
            input.focus();
            return;
        }
        if (!password) {
            setError('请输入密码', 'login');
            el('loginPassword').focus();
            return;
        }
        if (!captcha) {
            markInvalid(captchaInput, true);
            setError('请输入验证码', 'login');
            if (captchaInput) captchaInput.focus();
            return;
        }

        setBusy(true, 'login');
        try {
            user = await Api.login(account, password, captcha, loginType);
            afterAuthed(account);
        } catch (e) {
            setError(e.message || '登录失败，请稍后重试', 'login');
            // 验证码一次一码：失败后必须换新图（含口令错误 / 冷静期）
            refreshCaptcha();
            if (captchaInput) {
                captchaInput.value = '';
                captchaInput.focus();
            }
        } finally {
            setBusy(false, 'login');
        }
    }

    function stopSmsCountdown() {
        if (smsCountdownTimer) {
            clearInterval(smsCountdownTimer);
            smsCountdownTimer = null;
        }
        const btn = el('registerSmsBtn');
        if (btn) {
            btn.disabled = false;
            btn.textContent = '获取验证码';
        }
    }

    function startSmsCountdown(seconds) {
        const btn = el('registerSmsBtn');
        if (!btn) return;
        stopSmsCountdown();
        let left = Math.max(1, seconds | 0);
        btn.disabled = true;
        btn.textContent = left + 's 后重发';
        smsCountdownTimer = setInterval(() => {
            left -= 1;
            if (left <= 0) {
                stopSmsCountdown();
                return;
            }
            btn.textContent = left + 's 后重发';
        }, 1000);
    }

    /** 注册：向手机号发送短信验证码 */
    async function sendRegisterSms() {
        const phoneInput = el('registerPhone');
        const phone = phoneInput ? phoneInput.value.trim() : '';
        const phoneIssue = phoneProblem(phone);
        if (phoneIssue) {
            markInvalid(phoneInput, true);
            setError(phoneIssue, 'register');
            if (phoneInput) phoneInput.focus();
            return;
        }

        const btn = el('registerSmsBtn');
        if (btn) btn.disabled = true;
        setError('', 'register');
        try {
            const data = await Api.sendSms(phone, 'REGISTER');
            const wait = (data && data.resendAfterSeconds) || 60;
            startSmsCountdown(wait);
            const codeInput = el('registerSmsCode');
            // 开发模式服务端回传 debugCode：自动填入并 toast，免去翻日志
            if (data && data.debugCode) {
                if (codeInput) codeInput.value = data.debugCode;
                if (window.UI && UI.toast) {
                    UI.toast('验证码已发送：' + data.debugCode, 'success');
                }
            } else if (window.UI && UI.toast) {
                UI.toast('验证码已发送，请查收短信', 'success');
            }
            if (codeInput) codeInput.focus();
        } catch (e) {
            if (btn) btn.disabled = false;
            setError(e.message || '验证码发送失败', 'register');
        }
    }

    async function submitRegister() {
        const phoneInput = el('registerPhone');
        const phone = phoneInput.value.trim();
        const smsInput = el('registerSmsCode');
        const smsCode = smsInput ? smsInput.value.trim() : '';
        const accountInput = el('registerAccount');
        const loginAccount = accountInput.value.trim();
        const password = el('registerPassword').value;
        const confirmPassword = el('registerConfirm').value;

        // 前端先兜一遍，减少无意义的往返；服务端仍会独立校验同一套规则
        const phoneIssue = phoneProblem(phone);
        if (phoneIssue) {
            markInvalid(phoneInput, true);
            setError(phoneIssue, 'register');
            phoneInput.focus();
            return;
        }
        if (!smsCode) {
            markInvalid(smsInput, true);
            setError('请输入短信验证码', 'register');
            if (smsInput) smsInput.focus();
            return;
        }
        if (loginAccount) {
            const accountIssue = accountProblem(loginAccount);
            if (accountIssue) {
                markInvalid(accountInput, true);
                setError(accountIssue, 'register');
                accountInput.focus();
                return;
            }
        }
        if (password.length < 6 || password.length > 32) {
            setError('密码长度需为 6~32 位', 'register');
            el('registerPassword').focus();
            return;
        }
        if (password !== confirmPassword) {
            setError('两次输入的密码不一致', 'register');
            el('registerConfirm').focus();
            return;
        }

        setBusy(true, 'register');
        try {
            user = await Api.register({
                phone, account: loginAccount, password, confirmPassword, smsCode
            });
            // 账号留空时服务端会返回自动生成的账号，优先用返回值记忆，便于下次直接登录
            afterAuthed((user && user.account) || loginAccount || phone);
        } catch (e) {
            setError(e.message || '注册失败，请稍后重试', 'register');
            if (smsInput) {
                smsInput.value = '';
                smsInput.focus();
            }
        } finally {
            setBusy(false, 'register');
        }
    }

    function submit(event) {
        event.preventDefault();
        if (mode === 'register') {
            submitRegister();
        } else {
            submitLogin();
        }
    }

    /**
     * 启动守卫：/api/auth/me 有身份就放行；401 弹登录层，等登录成功再 resolve。
     * 403 表示账号被停用，直接把原因写在表单上。
     */
    async function guard() {
        try {
            user = await Api.authMe();
            hideLayer();
            return user;
        } catch (e) {
            if (e.status !== 401 && e.status !== 403) throw e;
            showLayer(e.status === 403 ? e.message : '');
            return new Promise((resolve) => {
                pending = resolve;
            });
        }
    }

    /** 接口层回 401 时调用；登录 / 注册接口自身的 401 不算会话失效 */
    function onUnauthorized(path) {
        if (path && path.indexOf('/api/auth/') === 0) return;
        if (!user) return;
        user = null;
        reloadAfterLogin = true;
        showLayer('登录已失效，请重新登录');
    }

    async function logout() {
        try {
            await Api.logout();
        } catch (e) {
            // 会话本来就过期了也照常回登录页
        }
        user = null;
        location.reload();
    }

    /** 失焦即校验手机号：把「哪里不对」写在错误区，不用等提交才知道 */
    function bindPhoneBlur(inputId, target) {
        const input = el(inputId);
        if (!input) return;
        input.addEventListener('blur', () => {
            // 登录框在账号模式下不按手机号校验
            if (inputId === 'loginAccount' && loginType !== 'PHONE') return;
            const value = input.value.trim();
            if (!value) {
                markInvalid(input, false);
                return;
            }
            const problem = phoneProblem(value);
            markInvalid(input, !!problem);
            if (problem) setError(problem, target);
        });
        input.addEventListener('input', () => {
            markInvalid(input, false);
            setError('', target);
        });
    }

    /** 注册账号是选填：填了才校验格式，空着不算错 */
    function bindAccountBlur() {
        const input = el('registerAccount');
        if (!input) return;
        input.addEventListener('blur', () => {
            const value = input.value.trim();
            if (!value) {
                markInvalid(input, false);
                return;
            }
            const problem = accountProblem(value);
            markInvalid(input, !!problem);
            if (problem) setError(problem, 'register');
        });
        input.addEventListener('input', () => {
            markInvalid(input, false);
            setError('', 'register');
        });
    }

    /* ---------------- 个人资料 ---------------- */

    /** 属性值转义：UI.escapeHtml 不处理引号，头像 URL 要塞进 src 得自己来 */
    function escapeAttr(value) {
        return String(value == null ? '' : value)
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;')
            .replace(/'/g, '&#39;');
    }

    /** 头像内容：规则与顶栏、客户卡共用 UI.avatarHtml，这里只做「弹窗要字符串」这层包装 */
    function avatarInner(currentUser) {
        return UI.avatarHtml(currentUser, '?');
    }

    /** 登录人变化后同步顶栏；App 加载完成后才有 refreshCurrentUser */
    function applyUser(next) {
        user = next;
        if (window.App && window.App.refreshCurrentUser) {
            window.App.refreshCurrentUser(next);
        }
    }

    async function saveProfile() {
        const name = el('pfName').value.trim();
        const account = el('pfAccount').value.trim();

        if (!name) {
            UI.toast('请填写姓名', 'error');
            return true;
        }
        if (account) {
            const problem = accountProblem(account);
            if (problem) {
                UI.toast(problem, 'error');
                return true;
            }
        }

        try {
            applyUser(await Api.updateProfile({ name, account }));
            UI.toast('资料已保存', 'success');
            return false;
        } catch (e) {
            UI.toast(e.message || '保存失败，请稍后重试', 'error');
            return true;
        }
    }

    /** 上传头像：选完即传，成功后立刻换掉顶栏与弹窗里的头像 */
    async function uploadAvatar(input) {
        const file = input.files && input.files[0];
        // 清掉 value，否则再选同一张文件不会触发 change
        input.value = '';
        if (!file) return;

        if (!/^image\/(jpeg|png|webp)$/i.test(file.type)) {
            UI.toast('头像只支持 JPG、PNG 或 WebP 格式', 'error');
            return;
        }
        if (file.size > 2 * 1024 * 1024) {
            UI.toast('头像不能超过 2MB，当前 ' + Math.round(file.size / 1024) + 'KB', 'error');
            return;
        }

        const preview = el('pfAvatar');
        if (preview) preview.classList.add('is-busy');
        try {
            applyUser(await Api.uploadAvatar(file));
            if (preview) preview.innerHTML = avatarInner(user);
            UI.toast('头像已更新', 'success');
        } catch (e) {
            UI.toast(e.message || '头像上传失败，请稍后重试', 'error');
        } finally {
            if (preview) preview.classList.remove('is-busy');
        }
    }

    function openProfile() {
        if (!user) return;
        const html = ''
            + '<div class="profile-head">'
            + '  <button class="profile-avatar" id="pfAvatar" type="button" title="点击更换头像">'
            + avatarInner(user)
            + '  </button>'
            + '  <div class="profile-head-meta">'
            + '    <button class="btn-line" id="pfUploadBtn" type="button">更换头像</button>'
            + '    <input id="pfFile" type="file" accept="image/jpeg,image/png,image/webp" hidden>'
            + '  </div>'
            + '</div>'
            + '<div class="form-row"><label>姓名</label><input id="pfName" class="input" maxlength="50" value="'
            + escapeAttr(user.name || '') + '"></div>'
            + '<div class="form-row"><label>账号</label><input id="pfAccount" class="input" maxlength="20"'
            + ' value="' + escapeAttr(user.account || '') + '"></div>'
            + '<div class="form-row"><label>手机号（不可修改）</label>'
            + '<input id="pfPhone" class="input" value="' + escapeAttr(user.phone || '') + '" readonly></div>';

        UI.Modal.open({
            title: '个人资料',
            html,
            buttons: [
                {
                    label: '退出登录',
                    onClick: async () => {
                        const ok = await UI.confirmDialog('退出登录', '确定退出当前账号？', '退出登录');
                        if (ok) logout();
                        return true;
                    }
                },
                { label: '取消' },
                { label: '保存', primary: true, onClick: () => saveProfile() }
            ],
            mount: () => {
                const file = el('pfFile');
                const pick = () => {
                    if (file) file.click();
                };
                ['pfAvatar', 'pfUploadBtn'].forEach((id) => {
                    const node = el(id);
                    if (node) node.addEventListener('click', pick);
                });
                if (file) file.addEventListener('change', () => uploadAvatar(file));
            }
        });
    }

    function init() {
        const form = el('authForm');
        if (form) form.addEventListener('submit', submit);

        document.querySelectorAll('[data-auth-mode]').forEach((btn) => {
            btn.addEventListener('click', () => setMode(btn.dataset.authMode));
        });

        const toggle = el('loginTypeToggle');
        if (toggle) {
            toggle.addEventListener('click', () => {
                setLoginType(loginType === 'PHONE' ? 'ACCOUNT' : 'PHONE');
                const input = el('loginAccount');
                if (input) input.focus();
            });
        }

        bindPhoneBlur('loginAccount', 'login');
        bindPhoneBlur('registerPhone', 'register');
        bindAccountBlur();

        const captchaBtn = el('loginCaptchaBtn');
        if (captchaBtn) captchaBtn.addEventListener('click', () => refreshCaptcha());

        const smsBtn = el('registerSmsBtn');
        if (smsBtn) smsBtn.addEventListener('click', () => sendRegisterSms());

        const avatar = el('avatarBtn');
        if (avatar) avatar.addEventListener('click', openProfile);
    }

    window.Auth = {
        init,
        guard,
        logout,
        onUnauthorized,
        currentUser: () => user
    };
})();
