package com.example.csagent.auth.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.csagent.auth.dto.ProfileUpdateRequest;
import com.example.csagent.auth.dto.RegisterRequest;
import com.example.csagent.auth.service.AuthService;
import com.example.csagent.auth.sms.SmsCodeService;
import com.example.csagent.auth.sms.SmsScene;
import com.example.csagent.auth.support.LoginLockGuard;
import com.example.csagent.auth.vo.LoginUserVO;
import com.example.csagent.common.BizException;
import com.example.csagent.common.ErrorCode;
import com.example.csagent.common.security.PasswordHash;
import com.example.csagent.common.storage.AvatarStorage;
import com.example.csagent.customer.entity.Customer;
import com.example.csagent.customer.mapper.CustomerMapper;
import com.example.csagent.customer.service.CustomerService;
import com.example.csagent.customer.vo.CustomerVO;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.regex.Pattern;

/**
 * 登录 / 注册实现：手机号与自定义账号都能登录，口令按 {@link PasswordHash} 校验。
 *
 * <p>登录失败统一提示「账号或密码错误」，不区分「查无此人」与「口令错」，
 * 避免被用来枚举手机号或账号是否存在。连续口令错误由 {@link LoginLockGuard} 计次，
 * 达到上限进入冷静期。
 */
@Service
public class AuthServiceImpl implements AuthService {

    private static final int DISABLED = 0;
    /** 新注册的一律是普通客户，VIP 由运营在用户管理页调整 */
    private static final String LEVEL_NORMAL = "NORMAL";

    /** 登录方式 */
    private static final String LOGIN_PHONE = "PHONE";
    private static final String LOGIN_ACCOUNT = "ACCOUNT";

    /** 大陆手机号：11 位、1 开头、第二位 3~9 */
    private static final Pattern PHONE_PATTERN = Pattern.compile("^1[3-9]\\d{9}$");

    private final CustomerMapper customerMapper;
    private final CustomerService customerService;
    private final AvatarStorage avatarStorage;
    private final LoginLockGuard loginLockGuard;
    private final SmsCodeService smsCodeService;

    public AuthServiceImpl(CustomerMapper customerMapper,
                           CustomerService customerService,
                           AvatarStorage avatarStorage,
                           LoginLockGuard loginLockGuard,
                           SmsCodeService smsCodeService) {
        this.customerMapper = customerMapper;
        this.customerService = customerService;
        this.avatarStorage = avatarStorage;
        this.loginLockGuard = loginLockGuard;
        this.smsCodeService = smsCodeService;
    }

    @Override
    public LoginUserVO login(String account, String password, String loginType) {
        String value = account == null ? "" : account.trim();
        String type = normalizeLoginType(loginType);

        Customer customer;
        if (LOGIN_PHONE.equals(type)) {
            // 选了「手机号登录」就按手机号规则校验，格式不对直接说清哪里不对
            if (!PHONE_PATTERN.matcher(value).matches()) {
                throw new BizException(ErrorCode.BAD_REQUEST, phoneProblem(value));
            }
            customer = findByPhone(value);
        } else if (LOGIN_ACCOUNT.equals(type)) {
            customer = findByAccount(value);
        } else {
            // 老调用方 / 脚本不传 loginType：合规手机号按手机号查，其余当账号查
            customer = PHONE_PATTERN.matcher(value).matches() ? findByPhone(value) : findByAccount(value);
        }

        // 有档案按用户 ID 计次（手机号 / 账号登录共用冷静期）；查无此人按输入计次
        String lockKey = lockKey(customer, value, type);
        loginLockGuard.assertNotLocked(lockKey);

        if (customer == null || !PasswordHash.matches(password, customer.getPassword())) {
            // recordFailure 必定抛 401（还可重试）或 429（进入冷静期）
            loginLockGuard.recordFailure(lockKey);
            // 让编译器知道此分支不会落到下方（避免 customer 空指针告警）
            throw new BizException(ErrorCode.UNAUTHORIZED, "账号或密码错误");
        }
        if (customer.getEnabled() != null && customer.getEnabled() == DISABLED) {
            throw new BizException(ErrorCode.FORBIDDEN, "账号已停用，请联系管理员");
        }

        loginLockGuard.clear(lockKey);

        LocalDateTime previous = customer.getLastLoginAt();
        LocalDateTime now = LocalDateTime.now();

        Customer patch = new Customer();
        patch.setId(customer.getId());
        patch.setLastLoginAt(now);
        customerMapper.updateById(patch);

        CustomerVO user = customerService.detail(customer.getId());
        return toVO(user, previous, now);
    }

    /**
     * 冷静期计数键：已识别到用户用 ID（同一人换登录方式不重置次数）；
     * 未识别到用户则按「方式 + 输入」计，避免被用来探测账号是否存在。
     */
    private String lockKey(Customer customer, String account, String loginType) {
        if (customer != null && customer.getId() != null) {
            return "id:" + customer.getId();
        }
        String kind = loginType != null ? loginType : "AUTO";
        return "acct:" + kind + ":" + account.toLowerCase();
    }

    @Override
    public LoginUserVO register(RegisterRequest request) {
        String phone = request.phone().trim();
        String loginAccount = trimToNull(request.account());

        // 二次确认放在服务层：前端校验能被绕过，接口契约要自己守住
        if (!PHONE_PATTERN.matcher(phone).matches()) {
            throw new BizException(ErrorCode.BAD_REQUEST, phoneProblem(phone));
        }
        if (!request.password().equals(request.confirmPassword())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "两次输入的密码不一致");
        }

        // 短信验证码：证明手机号归属；校验通过即消费，不能重复用
        smsCodeService.verifyAndConsume(phone, SmsScene.REGISTER, request.smsCode());

        // 先查一次给出「已注册，请直接登录」的友好提示；真正防并发靠两张唯一索引
        if (findByPhone(phone) != null) {
            throw registered(phone);
        }
        if (loginAccount != null) {
            // 手动填了账号：占用直接报错，让用户换一个
            if (findByAccount(loginAccount) != null) {
                throw accountTaken(loginAccount);
            }
        } else {
            // 没填账号：自动生成一个，重复就换一个直到唯一
            loginAccount = generateUniqueAccount(phone);
        }
        // 用户名不再由前端填写：与登录账号一致，保证顶栏有可展示名称
        String name = loginAccount;

        LocalDateTime now = LocalDateTime.now();
        Customer customer = new Customer();
        customer.setName(name);
        customer.setPhone(phone);
        customer.setAccount(loginAccount);
        customer.setLevel(LEVEL_NORMAL);
        customer.setEnabled(1);
        customer.setPassword(PasswordHash.encode(request.password()));
        customer.setLastLoginAt(now);
        try {
            customerMapper.insert(customer);
        } catch (DuplicateKeyException e) {
            // 同一手机号 / 账号在两个请求里同时注册，谁先落库谁赢
            throw findByPhone(phone) != null ? registered(phone) : accountTaken(loginAccount);
        }

        return toVO(customerService.detail(customer.getId()), null, now);
    }

    /**
     * 未填账号时自动生成一个唯一账号。
     *
     * <p>默认取 {@code u + 手机号后 8 位}（字母开头、9 位，符合账号规则；手机号全表唯一，
     * 所以这个候选大概率不撞）。若已被人占用，则追加递增序号（{@code _1}、{@code _2}…），
     * 每轮都重新查库，直到拿到一个没人用的为止——极端情况下仍可能被并发抢注，
     * 最终由 {@code customer.account} 的唯一索引兜底，落库冲突会走 DuplicateKeyException。
     */
    private String generateUniqueAccount(String phone) {
        String base = "u" + phone.substring(phone.length() - 8);
        String candidate = base;
        for (int i = 1; findByAccount(candidate) != null && i <= 99; i++) {
            candidate = base + "_" + i;
        }
        return candidate;
    }

    /** 逐项判断手机号哪里不对，和前端提示保持同一套措辞 */
    private String phoneProblem(String value) {
        if (value.isEmpty()) {
            return "请输入手机号";
        }
        if (!value.chars().allMatch(Character::isDigit)) {
            return "手机号只能包含数字，请去掉空格、字母或符号";
        }
        if (value.length() != 11) {
            return "手机号应为 11 位数字，当前输入了 " + value.length() + " 位";
        }
        if (value.charAt(0) != '1') {
            return "手机号应以 1 开头（大陆手机号不带区号）";
        }
        return "手机号第二位应为 3~9，请检查号码是否正确";
    }

    private Customer findByPhone(String phone) {
        return customerMapper.selectOne(Wrappers.lambdaQuery(Customer.class)
                .eq(Customer::getPhone, phone)
                .last("limit 1"));
    }

    private Customer findByAccount(String account) {
        return customerMapper.selectOne(Wrappers.lambdaQuery(Customer.class)
                .eq(Customer::getAccount, account)
                .last("limit 1"));
    }

    /** 只认 PHONE / ACCOUNT（大小写不敏感），其余一律当作「不指定」 */
    private String normalizeLoginType(String loginType) {
        if (!StringUtils.hasText(loginType)) {
            return null;
        }
        String value = loginType.trim().toUpperCase();
        return LOGIN_PHONE.equals(value) || LOGIN_ACCOUNT.equals(value) ? value : null;
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private BizException registered(String phone) {
        return new BizException(ErrorCode.CONFLICT, "手机号 " + phone + " 已注册，请直接登录");
    }

    private BizException accountTaken(String account) {
        return new BizException(ErrorCode.CONFLICT, "账号 " + account + " 已被占用，请换一个");
    }

    @Override
    public LoginUserVO currentUser(Long customerId) {
        Customer customer = requireLogin(customerId);
        return toVO(customerService.detail(customerId), customer.getLastLoginAt(), null);
    }

    @Override
    public LoginUserVO updateProfile(Long customerId, ProfileUpdateRequest request) {
        Customer customer = requireLogin(customerId);
        String name = request.name().trim();
        String account = trimToNull(request.account());

        // 只有真的改了账号才查重，避免「只改姓名」时被自己的账号挡住
        if (account != null && !account.equals(customer.getAccount())) {
            Customer exists = findByAccount(account);
            if (exists != null && !exists.getId().equals(customerId)) {
                throw accountTaken(account);
            }
        }

        try {
            customerMapper.update(null, Wrappers.lambdaUpdate(Customer.class)
                    .eq(Customer::getId, customerId)
                    .set(Customer::getName, name)
                    // 传空串表示清掉账号，之后只能用手机号登录
                    .set(Customer::getAccount, account));
        } catch (DuplicateKeyException e) {
            throw accountTaken(account);
        }
        return currentUser(customerId);
    }

    @Override
    public LoginUserVO updateAvatar(Long customerId, String originalFilename, String contentType, byte[] data) {
        requireLogin(customerId);
        String url = avatarStorage.store(customerId, originalFilename, contentType, data);

        // 用 UpdateWrapper 显式 set：updateById 会跳过 null，万一以后要清头像就清不掉了
        customerMapper.update(null, Wrappers.lambdaUpdate(Customer.class)
                .eq(Customer::getId, customerId)
                .set(Customer::getAvatar, url));
        return currentUser(customerId);
    }

    /** 取登录人，顺带把「会话失效」「账号停用」两种异常翻译成对应状态码 */
    private Customer requireLogin(Long customerId) {
        if (customerId == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "请先登录");
        }
        Customer customer = customerMapper.selectById(customerId);
        if (customer == null) {
            // 会话还活着但用户被删了：当作登录失效，让前端回登录页
            throw new BizException(ErrorCode.UNAUTHORIZED, "登录已失效，请重新登录");
        }
        if (customer.getEnabled() != null && customer.getEnabled() == DISABLED) {
            throw new BizException(ErrorCode.FORBIDDEN, "账号已停用，请联系管理员");
        }
        return customer;
    }

    private LoginUserVO toVO(CustomerVO user, LocalDateTime lastLoginAt, LocalDateTime loginAt) {
        return new LoginUserVO(
                user.id(),
                user.name(),
                user.phone(),
                // account / avatar 一并回给前端：顶栏悬停与个人资料弹窗都要用
                user.account(),
                user.avatar(),
                user.level(),
                user.enabled(),
                user.orderCount(),
                user.totalAmount(),
                lastLoginAt,
                loginAt);
    }
}
