package com.example.csagent.common;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 数据字典：把数据库里存的英文编码翻译成中文标签。
 *
 * <p>前端通过 GET /api/dicts 一次拉取全部字典，页面上的下拉框、状态标签
 * 都由它渲染，避免前后端各写一份映射表。
 */
public final class Dicts {

    /** 工单状态 */
    public static final Map<String, String> TICKET_STATUS = new LinkedHashMap<>();
    /** 工单分类 */
    public static final Map<String, String> TICKET_CATEGORY = new LinkedHashMap<>();
    /** 工单优先级 */
    public static final Map<String, String> TICKET_PRIORITY = new LinkedHashMap<>();
    /** 订单状态 */
    public static final Map<String, String> ORDER_STATUS = new LinkedHashMap<>();
    /** 物流状态 */
    public static final Map<String, String> LOGISTICS_STATUS = new LinkedHashMap<>();
    /** 客户等级 */
    public static final Map<String, String> CUSTOMER_LEVEL = new LinkedHashMap<>();
    /** 知识库分类 */
    public static final Map<String, String> KNOWLEDGE_CATEGORY = new LinkedHashMap<>();
    /** 商品状态 */
    public static final Map<String, String> PRODUCT_STATUS = new LinkedHashMap<>();
    /** 客服角色 */
    public static final Map<String, String> STAFF_ROLE = new LinkedHashMap<>();
    /** 管理员角色（与客服共用 cs_staff 表，靠 role 区分） */
    public static final Map<String, String> ADMIN_ROLE = new LinkedHashMap<>();
    /** 意见反馈状态 */
    public static final Map<String, String> FEEDBACK_STATUS = new LinkedHashMap<>();
    /** 操作日志模块 */
    public static final Map<String, String> OP_LOG_MODULE = new LinkedHashMap<>();
    /** 操作日志动作 */
    public static final Map<String, String> OP_LOG_ACTION = new LinkedHashMap<>();
    /** 登录日志动作 */
    public static final Map<String, String> LOGIN_ACTION = new LinkedHashMap<>();
    /** 登录失败分类 */
    public static final Map<String, String> LOGIN_FAIL_REASON = new LinkedHashMap<>();

    static {
        TICKET_STATUS.put("PENDING", "待处理");
        TICKET_STATUS.put("PROCESSING", "处理中");
        TICKET_STATUS.put("RESOLVED", "已解决");
        TICKET_STATUS.put("CLOSED", "已关闭");

        TICKET_CATEGORY.put("ORDER", "订单问题");
        TICKET_CATEGORY.put("LOGISTICS", "物流问题");
        TICKET_CATEGORY.put("REFUND", "退款售后");
        TICKET_CATEGORY.put("PRODUCT", "商品问题");
        TICKET_CATEGORY.put("OTHER", "其他");

        TICKET_PRIORITY.put("LOW", "低");
        TICKET_PRIORITY.put("MEDIUM", "中");
        TICKET_PRIORITY.put("HIGH", "高");
        TICKET_PRIORITY.put("URGENT", "紧急");

        ORDER_STATUS.put("PAID", "已付款");
        ORDER_STATUS.put("SHIPPED", "已发货");
        ORDER_STATUS.put("DELIVERED", "已签收");
        ORDER_STATUS.put("COMPLETED", "已完成");
        ORDER_STATUS.put("REFUNDING", "退款中");

        LOGISTICS_STATUS.put("PENDING", "待发货");
        LOGISTICS_STATUS.put("IN_TRANSIT", "运输中");
        LOGISTICS_STATUS.put("DELIVERED", "已签收");
        LOGISTICS_STATUS.put("RETURNING", "退回中");

        CUSTOMER_LEVEL.put("NORMAL", "普通客户");
        CUSTOMER_LEVEL.put("VIP", "VIP 会员");

        KNOWLEDGE_CATEGORY.put("AFTER_SALE", "售后政策");
        KNOWLEDGE_CATEGORY.put("LOGISTICS", "物流规则");
        KNOWLEDGE_CATEGORY.put("INVOICE", "发票财务");
        KNOWLEDGE_CATEGORY.put("MEMBER", "会员权益");
        KNOWLEDGE_CATEGORY.put("PRODUCT", "产品说明");

        PRODUCT_STATUS.put("ON_SALE", "在售");
        PRODUCT_STATUS.put("OFF_SHELF", "已下架");

        STAFF_ROLE.put("AGENT", "客服");
        STAFF_ROLE.put("LEAD", "组长");

        ADMIN_ROLE.put("ADMIN", "管理员");

        FEEDBACK_STATUS.put("PENDING", "待处理");
        FEEDBACK_STATUS.put("PROCESSING", "处理中");
        FEEDBACK_STATUS.put("RESOLVED", "已解决");
        FEEDBACK_STATUS.put("CLOSED", "已关闭");

        // 操作日志：模块与动作分开存，前端可以「先筛模块再看动作」
        OP_LOG_MODULE.put("TICKET", "工单");
        OP_LOG_MODULE.put("CUSTOMER", "客户");
        OP_LOG_MODULE.put("STAFF", "客服账户");
        OP_LOG_MODULE.put("KNOWLEDGE", "知识库");
        OP_LOG_MODULE.put("FEEDBACK", "意见反馈");

        OP_LOG_ACTION.put("CREATE", "新增");
        OP_LOG_ACTION.put("UPDATE", "修改");
        OP_LOG_ACTION.put("DELETE", "删除");
        OP_LOG_ACTION.put("ASSIGN", "转派");
        OP_LOG_ACTION.put("STATUS", "状态变更");
        OP_LOG_ACTION.put("HANDLE", "处理");

        LOGIN_ACTION.put("LOGIN", "登录");
        LOGIN_ACTION.put("LOGOUT", "退出");

        LOGIN_FAIL_REASON.put("CAPTCHA", "验证码错误");
        LOGIN_FAIL_REASON.put("CREDENTIALS", "账号或口令错误");
        LOGIN_FAIL_REASON.put("LOCKED", "冷静期内拒绝");
        LOGIN_FAIL_REASON.put("DISABLED", "账号已停用");
        LOGIN_FAIL_REASON.put("BAD_REQUEST", "账号格式不合法");
        LOGIN_FAIL_REASON.put("ERROR", "其他异常");
    }

    private Dicts() {
    }

    /** 全部字典，前端一次性获取 */
    public static Map<String, Map<String, String>> all() {
        Map<String, Map<String, String>> all = new LinkedHashMap<>();
        all.put("ticketStatus", TICKET_STATUS);
        all.put("ticketCategory", TICKET_CATEGORY);
        all.put("ticketPriority", TICKET_PRIORITY);
        all.put("orderStatus", ORDER_STATUS);
        all.put("logisticsStatus", LOGISTICS_STATUS);
        all.put("customerLevel", CUSTOMER_LEVEL);
        all.put("knowledgeCategory", KNOWLEDGE_CATEGORY);
        all.put("productStatus", PRODUCT_STATUS);
        all.put("staffRole", STAFF_ROLE);
        all.put("adminRole", ADMIN_ROLE);
        all.put("feedbackStatus", FEEDBACK_STATUS);
        all.put("opLogModule", OP_LOG_MODULE);
        all.put("opLogAction", OP_LOG_ACTION);
        all.put("loginAction", LOGIN_ACTION);
        all.put("loginFailReason", LOGIN_FAIL_REASON);
        return all;
    }

    /** 编码是否合法（空值返回 false） */
    public static boolean contains(Map<String, String> dict, String code) {
        return code != null && dict.containsKey(code);
    }

    /** 取中文标签，找不到时原样返回 */
    public static String label(Map<String, String> dict, String code) {
        return dict.getOrDefault(code, code);
    }
}
