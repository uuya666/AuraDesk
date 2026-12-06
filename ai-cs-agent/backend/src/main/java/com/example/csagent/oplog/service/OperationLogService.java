package com.example.csagent.oplog.service;

import com.example.csagent.common.PageResult;
import com.example.csagent.oplog.entity.OperationLog;
import com.example.csagent.oplog.vo.OperationLogStatsVO;
import com.example.csagent.oplog.vo.OperationLogVO;

/**
 * 操作日志：写入（切面调用）与查询（日志页调用）。
 *
 * <p>写入是「尽力而为」：日志失败绝不能让业务失败，也不回滚业务事务。
 */
public interface OperationLogService {

    /** 落一条日志；内部吞掉异常，只打 warn */
    void record(OperationLog row);

    /**
     * 分页查询。
     *
     * @param module  模块编码，空表示不筛
     * @param action  动作编码，空表示不筛
     * @param success 1 只看成功 / 0 只看失败 / null 全部
     * @param keyword 同时匹配操作人、参数摘要、路径、IP
     * @param from    起始日期 yyyy-MM-dd（含），空表示不限
     * @param to      结束日期 yyyy-MM-dd（含），空表示不限
     */
    PageResult<OperationLogVO> page(int pageNum, int pageSize, String module, String action,
                                    Integer success, String keyword, String from, String to);

    OperationLogStatsVO stats();
}
