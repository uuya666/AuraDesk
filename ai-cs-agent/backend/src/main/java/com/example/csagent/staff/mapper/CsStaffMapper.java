package com.example.csagent.staff.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.csagent.staff.dto.StaffWorkload;
import com.example.csagent.staff.entity.CsStaff;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface CsStaffMapper extends BaseMapper<CsStaff> {

    /**
     * 每个客服的在办工单数：只算待处理与处理中，已解决 / 已关闭不算负担。
     *
     * <p>用 COUNT(CASE WHEN ...) 而不是 SUM(...)，返回值是 BIGINT，映射到 Long 不会出现
     * DECIMAL 转 Long 的精度坑。
     */
    @Select("""
            SELECT assignee_id                                    AS staffId,
                   COUNT(CASE WHEN status = 'PENDING' THEN 1 END) AS pendingTickets,
                   COUNT(CASE WHEN status = 'PROCESSING' THEN 1 END) AS processingTickets
            FROM ticket
            WHERE assignee_id IS NOT NULL
              AND status IN ('PENDING', 'PROCESSING')
            GROUP BY assignee_id
            """)
    List<StaffWorkload> workload();

    /** 全站在办工单（含未指派） */
    @Select("SELECT COUNT(*) FROM ticket WHERE status IN ('PENDING', 'PROCESSING')")
    long countOpenTickets();

    /** 全站未指派的在办工单：工作台「未指派」入口与账户页的待分配卡片都用它 */
    @Select("SELECT COUNT(*) FROM ticket WHERE status IN ('PENDING', 'PROCESSING') AND assignee_id IS NULL")
    long countUnassignedTickets();

    /** 某个客服被工单引用过多少次（含历史工单）：删除前的拦截依据 */
    @Select("SELECT COUNT(*) FROM ticket WHERE assignee_id = #{staffId}")
    long countTicketsOf(@Param("staffId") Long staffId);
}
