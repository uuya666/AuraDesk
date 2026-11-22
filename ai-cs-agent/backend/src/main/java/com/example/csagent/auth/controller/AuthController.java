package com.example.csagent.auth.controller;

import com.example.csagent.auth.dto.LoginRequest;
import com.example.csagent.auth.dto.ProfileUpdateRequest;
import com.example.csagent.auth.dto.RegisterRequest;
import com.example.csagent.auth.service.AuthService;
import com.example.csagent.auth.support.LoginSession;
import com.example.csagent.auth.vo.LoginUserVO;
import com.example.csagent.common.R;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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

    public AuthController(AuthService authService, LoginSession loginSession) {
        this.authService = authService;
        this.loginSession = loginSession;
    }

    @Operation(summary = "注册", description = "手机号必填；账号选填（留空自动生成唯一账号，手动填写则校验占用，重复 409）。注册成功直接建立会话，不用再登录一次。")
    @PostMapping("/register")
    public R<LoginUserVO> register(@Valid @RequestBody RegisterRequest request, HttpSession session) {
        LoginUserVO user = authService.register(request);
        loginSession.bind(session, user.id());
        return R.ok(user);
    }

    @Operation(summary = "登录", description = "account 传手机号或账号，loginType=PHONE/ACCOUNT 指定方式（不传自动判断）；口令错误 401，账号停用 403")
    @PostMapping("/login")
    public R<LoginUserVO> login(@Valid @RequestBody LoginRequest request, HttpSession session) {
        LoginUserVO user = authService.login(request.account(), request.password(), request.loginType());
        loginSession.bind(session, user.id());
        return R.ok(user);
    }

    @Operation(summary = "退出登录", description = "清掉会话里的登录人；重复调用不报错")
    @PostMapping("/logout")
    public R<Void> logout(HttpSession session) {
        loginSession.clear(session);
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
}
