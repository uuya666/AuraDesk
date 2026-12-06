package com.example.csagent.loginlog.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.csagent.loginlog.entity.LoginLog;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

public interface LoginLogMapper extends BaseMapper<LoginLog> {

    /** 某个时间点之后登录成功过的用户数（去重，统计卡片用） */
    @Select("SELECT COUNT(DISTINCT customer_id) FROM login_log "
            + "WHERE customer_id IS NOT NULL AND success = 1 AND action = 'LOGIN' "
            + "AND created_at >= #{start}")
    long countLoginUsersSince(@Param("start") LocalDateTime start);
}
