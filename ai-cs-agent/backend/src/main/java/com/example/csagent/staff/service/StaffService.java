package com.example.csagent.staff.service;

import com.example.csagent.staff.dto.StaffSaveRequest;
import com.example.csagent.staff.entity.CsStaff;
import com.example.csagent.staff.vo.StaffStatsVO;
import com.example.csagent.staff.vo.StaffVO;

import java.util.List;

/**
 * 客服账户服务：列表、指派下拉、统计、增改、启停用、删除。
 *
 * <p>停用的客服不出现在指派下拉里，但历史工单仍显示当时的姓名快照。
 * 管理员账户与客服共用一张表，用 {@code role} 区分：客服页传 STAFF，
 * 管理员页传 ADMIN，不传则两者都返回。
 */
public interface StaffService {

    /** 角色过滤值：客服（AGENT + LEAD） */
    String SCOPE_STAFF = "STAFF";
    /** 角色过滤值：管理员（ADMIN） */
    String SCOPE_ADMIN = "ADMIN";

    /** 列表；keyword 匹配姓名/工号/手机号，enabled 传 1 / 0 过滤状态，role 传 STAFF / ADMIN */
    List<StaffVO> list(String keyword, Integer enabled, String role);

    /** 指派下拉：只有在岗客服（不含管理员），按在办工单数升序，顺手把「谁比较闲」摆出来 */
    List<StaffVO> options();

    StaffVO detail(Long id);

    /** 取实体，不存在抛 404 */
    CsStaff require(Long id);

    /** 取在岗客服，停用 / 不存在抛 409、404，指派时用 */
    CsStaff requireEnabled(Long id);

    StaffVO create(StaffSaveRequest request);

    StaffVO update(Long id, StaffSaveRequest request);

    StaffVO updateStatus(Long id, Integer enabled);

    /** 删除；被工单引用过一律拒绝（409），引导改为停用 */
    void delete(Long id);

    StaffStatsVO stats(String role);
}
