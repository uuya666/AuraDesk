package com.example.csagent.auth.controller;

import com.example.csagent.auth.dto.LoginRequest;
import com.example.csagent.auth.dto.ProfileUpdateRequest;
import com.example.csagent.auth.dto.RegisterRequest;
import com.example.csagent.auth.dto.SmsSendRequest;
import com.example.csagent.auth.service.AuthService;
import com.example.csagent.auth.sms.SmsCodeService;
import com.example.csagent.auth.sms.SmsScene;
import com.example.csagent.auth.support.CaptchaSupport;
import com.example.csagent.auth.support.LoginSession;
import com.example.csagent.auth.vo.CaptchaVO;
import com.example.csagent.auth.vo.LoginUserVO;
import com.example.csagent.auth.vo.SmsSendVO;
import com.example.csagent.common.BizException;
import com.example.csagent.common.ErrorCode;
import com.example.csagent.common.R;
import com.example.csagent.loginlog.entity.LoginLog;
import com.example.csagent.loginlog.service.LoginLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/** 登录与注册：手机号 + 口令换会话，之后所有接口靠 JSESSIONID 识别身份。 */
@Tag(name = "00. 登录与注册", description = "注册、登录、退出、当前登录用户")
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final LoginSession loginSession;
    private final CaptchaSupport captchaSupport;
    private final SmsCodeService smsCodeService;
    private final LoginLogService loginLogService;

    public AuthController(AuthService authService,
                          LoginSession loginSession,
                          CaptchaSupport captchaSupport,
                          SmsCodeService smsCodeService,
                          LoginLogService loginLogService) {
        this.authService = authService;
        this.loginSession = loginSession;
        this.captchaSupport = captchaSupport;
        this.smsCodeService = smsCodeService;
        this.loginLogService = loginLogService;
    }

    @Operation(summary = "获取登录图形验证码", description = "返回 Base64 PNG；答案写入当前会话，约 5 分钟有效，刷新即作废旧码。需带 cookie 以便登录时校验。")
    @GetMapping("/captcha")
    public R<CaptchaVO> captcha(HttpSession session) {
        return R.ok(captchaSupport.refresh(session));
    }

    @Operation(summary = "发送手机短信验证码",
            description = "scene=REGISTER（手机号未注册）或 LOGIN（已注册）。60 秒内不可重发，每小时有上限。"
                    + "开发模式 provider=log 时验证码打日志，且 expose-code=true 时响应里带 debugCode。")
    @PostMapping("/sms/send")
    public R<SmsSendVO> sendSms(@Valid @RequestBody SmsSendRequest request) {
        SmsScene scene = SmsScene.from(request.scene());
        return R.ok(smsCodeService.send(request.phone(), scene));
    }

    @Operation(summary = "注册", description = "需先发短信验证码；手机号必填；账号选填；短信码错误 400，手机号已注册 409。注册成功直接建立会话。")
    @PostMapping("/register")
    public R<LoginUserVO> register(@Valid @RequestBody RegisterRequest request, HttpSession session) {
        LoginUserVO user = authService.register(request);
        loginSession.bind(session, user.id());
        return R.ok(user);
    }

    @Operation(summary = "登录", description = "需先取验证码；account + password + captcha；验证码错误 400，口令错误 401（含剩余次数），冷静期 429，账号停用 403")
    @PostMapping("/login")
    public R<LoginUserVO> login(@Valid @RequestBody LoginRequest request, HttpSession session,
                                HttpServletRequest http) {
        long start = System.currentTimeMillis();
        // 验证码先过：失败不计入口令冷静期
        try {
            captchaSupport.verifyAndConsume(session, request.captcha());
        } catch (BizException e) {
            loginLogService.record(failureRow(request, http, start, STAGE_CAPTCHA, e));
            throw e;
        }
        try {
            LoginUserVO user = authService.login(request.account(), request.password(), request.loginType());
            loginSession.bind(session, user.id());
            loginLogService.record(successRow(user, request, http, start));
            return R.ok(user);
        } catch (BizException e) {
            loginLogService.record(failureRow(request, http, start, STAGE_PASSWORD, e));
            throw e;
        }
    }

    @Operation(summary = "退出登录", description = "清掉会话里的登录人；重复调用不报错")
    @PostMapping("/logout")
    public R<Void> logout(HttpSession session, HttpServletRequest http) {
        // 先取身份再清会话：clear 之后就取不到了
        Long customerId = loginSession.customerId(session);
        loginSession.clear(session);
        if (customerId != null) {
            LoginLog row = baseRow(http, System.currentTimeMillis());
            row.setAction(ACTION_LOGOUT);
            row.setCustomerId(customerId);
            row.setCostMs(null);
            loginLogService.record(row);
        }
        return R.ok();
    }

    @Operation(summary = "当前登录用户", description = "页面刷新后用它恢复身份；未登录 401，账号停用 403")
    @GetMapping("/me")
    public R<LoginUserVO> me(HttpSession session) {
        return R.ok(authService.currentUser(loginSession.customerId(session)));
    }

    @Operation(summary = "修改个人资料", description = "只改姓名与账号；账号全表唯一，重复 409。手机号与等级不在此开放")
    @PutMapping("/profile")
    public R<LoginUserVO> updateProfile(@Valid @RequestBody ProfileUpdateRequest request, HttpSession session) {
        return R.ok(authService.updateProfile(loginSession.customerId(session), request));
    }

    @Operation(summary = "上传头像", description = "multipart 上传 JPG / PNG / WebP，单张 ≤ 2MB；返回更新后的登录人资料")
    @PostMapping(value = "/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<LoginUserVO> uploadAvatar(@RequestParam("file") MultipartFile file, HttpSession session)
            throws IOException {
        return R.ok(authService.updateAvatar(
                loginSession.customerId(session),
                file.getOriginalFilename(),
                file.getContentType(),
                file.getBytes()));
    }

    /* ---------------- 登录日志 ----------------
       在这里埋而不是在 AuthService 里埋：验证码校验发生在控制器层，
       只有在这里才能把「验证码错」与「口令错」区分开记。 */

    private static final String ACTION_LOGIN = "LOGIN";
    private static final String ACTION_LOGOUT = "LOGOUT";
    /** 失败发生在哪一段：验证码 / 口令与账号状态 */
    private static final String STAGE_CAPTCHA = "CAPTCHA";
    private static final String STAGE_PASSWORD = "PASSWORD";

    private LoginLog baseRow(HttpServletRequest http, long start) {
        LoginLog row = new LoginLog();
        row.setAction(ACTION_LOGIN);
        row.setSuccess(1);
        row.setCostMs((int) Math.min(Integer.MAX_VALUE, System.currentTimeMillis() - start));
        if (http != null) {
            row.setIp(clientIp(http));
            row.setUserAgent(trim(http.getHeader("User-Agent"), 255));
        }
        return row;
    }

    private LoginLog successRow(LoginUserVO user, LoginRequest request, HttpServletRequest http, long start) {
        LoginLog row = baseRow(http, start);
        row.setAccount(request.account());
        row.setLoginType(request.loginType());
        row.setCustomerId(user.id());
        row.setCustomerName(user.name());
        row.setCustomerLevel(user.level());
        return row;
    }

    private LoginLog failureRow(LoginRequest request, HttpServletRequest http, long start,
                                String stage, BizException e) {
        LoginLog row = baseRow(http, start);
        row.setAccount(request.account());
        row.setLoginType(request.loginType());
        row.setSuccess(0);
        row.setReasonCode(reasonCode(stage, e));
        row.setReason(e.getMessage());
        return row;
    }

    /**
     * 失败分类。
     *
     * <p>验证码阶段单独一类（用户还没验证到口令，不算撞库）；其余按业务码分流：
     * 401 口令错、429 冷静期、403 停用、400 账号格式不合法。
     */
    private String reasonCode(String stage, BizException e) {
        if (STAGE_CAPTCHA.equals(stage)) {
            return "CAPTCHA";
        }
        int code = e.getCode();
        if (code == ErrorCode.UNAUTHORIZED.getCode()) {
            return "CREDENTIALS";
        }
        if (code == ErrorCode.TOO_MANY_REQUESTS.getCode()) {
            return "LOCKED";
        }
        if (code == ErrorCode.FORBIDDEN.getCode()) {
            return "DISABLED";
        }
        if (code == ErrorCode.BAD_REQUEST.getCode()) {
            return "BAD_REQUEST";
        }
        return "ERROR";
    }

    /** 反向代理后面 remoteAddr 是网关地址，优先取 X-Forwarded-For 首段 */
    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return trim(forwarded.split(",")[0].trim(), 64);
        }
        return trim(request.getRemoteAddr(), 64);
    }

    private String trim(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max - 3) + "...";
    }
}
