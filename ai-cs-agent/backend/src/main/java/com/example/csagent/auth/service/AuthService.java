package com.example.csagent.auth.service;

import com.example.csagent.auth.dto.ProfileUpdateRequest;
import com.example.csagent.auth.dto.RegisterRequest;
import com.example.csagent.auth.vo.LoginUserVO;

/**
 * 登录服务：校验账号口令，把「当前登录人」的资料整理成一份出参。
 *
 * <p>会话读写不在这里——{@link com.example.csagent.auth.support.LoginSession} 负责，
 * 由 controller 串起来，服务层保持与 Web 无关。
 */
public interface AuthService {

    /**
     * 校验账号口令并记录本次登录时间。
     *
     * @param account   手机号或登录账号
     * @param password  明文口令
     * @param loginType {@code PHONE} 按手机号查（格式不对抛 400）、{@code ACCOUNT} 按账号查、
     *                  为空则按内容自动判断（兼容老调用方）
     * @throws com.example.csagent.common.BizException 400 手机号格式不对 / 401 账号或密码错误 / 403 账号已停用
     */
    LoginUserVO login(String account, String password, String loginType);

    /**
     * 注册：手机号唯一，口令二次确认一致，等级固定 NORMAL。
     * 用户名由服务端按登录账号自动生成，前端不再传。
     * 账号选填：留空则自动生成唯一账号（{@code u + 手机号后 8 位}，冲突则追加序号），
     * 手动填写则校验是否已被占用，重复时抛 409。
     * 登记成功后直接返回登录人资料，由 controller 建会话（等于注册即登录）。
     *
     * @throws com.example.csagent.common.BizException 400 短信验证码错误或两次密码不一致 /
     *                                                  409 手机号已注册 / 409 账号已被占用
     */
    LoginUserVO register(RegisterRequest request);

    /**
     * 按登录态里的用户 ID 取当前登录人；登录态失效抛 401，账号被停用抛 403。
     */
    LoginUserVO currentUser(Long customerId);

    /**
     * 修改自己的资料（姓名 / 账号），手机号与等级不在开放范围内。
     *
     * @throws com.example.csagent.common.BizException 401 未登录 / 409 账号已被别人占用
     */
    LoginUserVO updateProfile(Long customerId, ProfileUpdateRequest request);

    /**
     * 上传并替换自己的头像，返回带新头像地址的登录人资料。
     *
     * @throws com.example.csagent.common.BizException 400 文件为空 / 格式不支持 / 超过 2MB
     */
    LoginUserVO updateAvatar(Long customerId, String originalFilename, String contentType, byte[] data);
}
