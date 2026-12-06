package com.example.csagent.oplog.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.csagent.oplog.entity.OperationLog;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

public interface OperationLogMapper extends BaseMapper<OperationLog> {

    /** 某个时间点之后出现过的操作人数量（去重，统计卡片用） */
    @Select("SELECT COUNT(DISTINCT operator_id) FROM operation_log "
            + "WHERE operator_id IS NOT NULL AND created_at >= #{start}")
    long countOperatorsSince(@Param("start") LocalDateTime start);
}
