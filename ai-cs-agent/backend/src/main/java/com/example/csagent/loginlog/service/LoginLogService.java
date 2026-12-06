package com.example.csagent.loginlog.service;

import com.example.csagent.common.PageResult;
import com.example.csagent.loginlog.entity.LoginLog;
import com.example.csagent.loginlog.vo.LoginLogStatsVO;
import com.example.csagent.loginlog.vo.LoginLogVO;

/**
 * 登录日志：写入（登录/退出流程调用）与查询（日志页调用）。
 *
 * <p>写入是「尽力而为」：日志失败绝不能让登录失败，也不回滚任何业务。
 */
public interface LoginLogService {

    /** 落一条日志；内部吞掉异常，只打 warn。customerId 为空时按 account 反查用户补快照 */
    void record(LoginLog row);

    /**
     * 分页查询。
     *
     * @param action  动作编码 LOGIN / LOGOUT，空表示不筛
     * @param success 1 只看成功 / 0 只看失败 / null 全部
     * @param keyword 同时匹配账号、姓名、IP、失败原因
     * @param from    起始日期 yyyy-MM-dd（含），空表示不限
     * @param to      结束日期 yyyy-MM-dd（含），空表示不限
     */
    PageResult<LoginLogVO> page(int pageNum, int pageSize, String action,
                                Integer success, String keyword, String from, String to);

    LoginLogStatsVO stats();
}
