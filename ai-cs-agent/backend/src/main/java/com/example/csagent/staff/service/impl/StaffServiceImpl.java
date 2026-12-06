package com.example.csagent.staff.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.csagent.common.BizException;
import com.example.csagent.common.Dicts;
import com.example.csagent.common.ErrorCode;
import com.example.csagent.staff.dto.StaffSaveRequest;
import com.example.csagent.staff.dto.StaffWorkload;
import com.example.csagent.staff.entity.CsStaff;
import com.example.csagent.staff.mapper.CsStaffMapper;
import com.example.csagent.staff.service.StaffService;
import com.example.csagent.staff.vo.StaffStatsVO;
import com.example.csagent.staff.vo.StaffVO;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 客服账户实现。
 *
 * <p>团队规模是几十人级别，列表一次查全量再在内存里挂工作量，比给每个人单独查一次简单得多。
 */
@Service
public class StaffServiceImpl implements StaffService {

    private static final String ROLE_AGENT = "AGENT";
    private static final String ROLE_ADMIN = "ADMIN";
    private static final int ENABLED = 1;
    private static final int DISABLED = 0;

    private final CsStaffMapper staffMapper;

    public StaffServiceImpl(CsStaffMapper staffMapper) {
        this.staffMapper = staffMapper;
    }

    @Override
    public List<StaffVO> list(String keyword, Integer enabled, String role) {
        var wrapper = Wrappers.lambdaQuery(CsStaff.class)
                .orderByDesc(CsStaff::getEnabled)
                .orderByAsc(CsStaff::getId);
        applyRole(wrapper, role);

        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(q -> q.like(CsStaff::getName, kw)
                    .or().like(CsStaff::getStaffNo, kw)
                    .or().like(CsStaff::getPhone, kw));
        }
        if (enabled != null) {
            wrapper.eq(CsStaff::getEnabled, enabled == 1 ? ENABLED : DISABLED);
        }

        Map<Long, StaffWorkload> workload = workloadByStaff();
        return staffMapper.selectList(wrapper).stream()
                .map(staff -> toVO(staff, workload.get(staff.getId())))
                .collect(Collectors.toList());
    }

    /**
     * 指派下拉：只有在岗客服，管理员不参与派单。
     *
     * <p>按在办工单数升序，手头空的人排前面；数量一样按工号，顺序稳定不跳动。
     */
    @Override
    public List<StaffVO> options() {
        return list(null, ENABLED, SCOPE_STAFF).stream()
                .sorted((a, b) -> {
                    long loadA = a.pendingTickets() + a.processingTickets();
                    long loadB = b.pendingTickets() + b.processingTickets();
                    if (loadA != loadB) {
                        return Long.compare(loadA, loadB);
                    }
                    return a.staffNo().compareTo(b.staffNo());
                })
                .collect(Collectors.toList());
    }

    @Override
    public StaffVO detail(Long id) {
        CsStaff staff = require(id);
        return toVO(staff, workloadByStaff().get(id));
    }

    @Override
    public CsStaff require(Long id) {
        CsStaff staff = id == null ? null : staffMapper.selectById(id);
        if (staff == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "客服不存在: " + id);
        }
        return staff;
    }

    @Override
    public CsStaff requireEnabled(Long id) {
        CsStaff staff = require(id);
        if (staff.getEnabled() == null || staff.getEnabled() != ENABLED) {
            throw new BizException(ErrorCode.CONFLICT, "客服「" + staff.getName() + "」已停用，不能指派");
        }
        return staff;
    }

    @Override
    public StaffVO create(StaffSaveRequest request) {
        String name = request.name().trim();
        if (nameExists(name, null)) {
            throw new BizException(ErrorCode.CONFLICT, "已有同名客服「" + name + "」，请加上区分（如 小林A）");
        }

        String role = normalizeRole(request.role());
        String staffNo = trimToNull(request.staffNo());
        if (staffNo == null) {
            staffNo = nextStaffNo(role);
        } else if (staffNoExists(staffNo, null)) {
            throw new BizException(ErrorCode.CONFLICT, "工号 " + staffNo + " 已被占用");
        }

        CsStaff staff = new CsStaff();
        staff.setStaffNo(staffNo);
        staff.setName(name);
        staff.setPhone(trimToNull(request.phone()));
        staff.setRole(role);
        staff.setEnabled(request.enabled() == null ? ENABLED : (request.enabled() == ENABLED ? ENABLED : DISABLED));
        staff.setRemark(trimToNull(request.remark()));

        try {
            staffMapper.insert(staff);
        } catch (DuplicateKeyException e) {
            // 并发新增：同工号 / 同名谁先落库谁赢，后到的给出同样的提示
            throw nameExists(name, null)
                    ? new BizException(ErrorCode.CONFLICT, "已有同名客服「" + name + "」")
                    : new BizException(ErrorCode.CONFLICT, "工号 " + staffNo + " 已被占用");
        }
        return detail(staff.getId());
    }

    @Override
    public StaffVO update(Long id, StaffSaveRequest request) {
        CsStaff exists = require(id);
        String name = request.name().trim();
        if (nameExists(name, id)) {
            throw new BizException(ErrorCode.CONFLICT, "已有同名客服「" + name + "」，请加上区分（如 小林A）");
        }

        // 内置账户是后台的兜底账号，编辑表单里不给「停用」选项，这里再拦一道防止绕过前端
        if (isBuiltIn(exists) && request.enabled() != null && request.enabled() != ENABLED) {
            throw new BizException(ErrorCode.CONFLICT, builtInMessage(exists));
        }

        String staffNo = trimToNull(request.staffNo());
        if (staffNo == null) {
            // 编辑时清空工号没有意义，保留原值
            staffNo = exists.getStaffNo();
        } else if (staffNoExists(staffNo, id)) {
            throw new BizException(ErrorCode.CONFLICT, "工号 " + staffNo + " 已被占用");
        }

        CsStaff patch = new CsStaff();
        patch.setId(id);
        patch.setStaffNo(staffNo);
        patch.setName(name);
        patch.setPhone(trimToNull(request.phone()));
        // 内置账户的角色也锁死，避免被改成客服后从管理员列表里「消失」
        patch.setRole(isBuiltIn(exists) ? ROLE_ADMIN : normalizeRole(request.role()));
        if (request.enabled() != null) {
            patch.setEnabled(request.enabled() == ENABLED ? ENABLED : DISABLED);
        }
        patch.setRemark(trimToNull(request.remark()));

        try {
            staffMapper.updateById(patch);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.CONFLICT, "姓名或工号已被占用");
        }
        return detail(id);
    }

    @Override
    public StaffVO updateStatus(Long id, Integer enabled) {
        CsStaff staff = require(id);
        int target = enabled != null && enabled == ENABLED ? ENABLED : DISABLED;
        if (target == DISABLED && isBuiltIn(staff)) {
            throw new BizException(ErrorCode.CONFLICT, builtInMessage(staff));
        }
        CsStaff patch = new CsStaff();
        patch.setId(id);
        patch.setEnabled(target);
        staffMapper.updateById(patch);
        return detail(id);
    }

    @Override
    public void delete(Long id) {
        CsStaff staff = require(id);
        if (isBuiltIn(staff)) {
            throw new BizException(ErrorCode.CONFLICT, builtInMessage(staff));
        }
        long used = staffMapper.countTicketsOf(id);
        if (used > 0) {
            throw new BizException(ErrorCode.CONFLICT,
                    "客服「" + staff.getName() + "」名下还有 " + used + " 张工单，删除后历史记录会失去归属，请改为停用");
        }
        staffMapper.deleteById(id);
    }

    @Override
    public StaffStatsVO stats(String role) {
        long total = countStaff(null, role);
        long enabled = countStaff(ENABLED, role);
        long disabled = countStaff(DISABLED, role);
        // 管理员不接工单，工单口径只对客服有意义
        if (SCOPE_ADMIN.equalsIgnoreCase(role)) {
            return new StaffStatsVO(total, enabled, disabled, 0L, 0L);
        }
        return new StaffStatsVO(total, enabled, disabled,
                staffMapper.countOpenTickets(), staffMapper.countUnassignedTickets());
    }

    /* ---------------- 内部工具 ---------------- */

    /** 角色口径：ADMIN 只看管理员，其余（含不传）只看客服，避免两种账户混在一张列表里 */
    private void applyRole(com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<CsStaff> wrapper,
                           String role) {
        if (SCOPE_ADMIN.equalsIgnoreCase(role)) {
            wrapper.eq(CsStaff::getRole, ROLE_ADMIN);
        } else {
            wrapper.ne(CsStaff::getRole, ROLE_ADMIN);
        }
    }

    private long countStaff(Integer enabled, String role) {
        var wrapper = Wrappers.lambdaQuery(CsStaff.class);
        applyRole(wrapper, role);
        if (enabled != null) {
            wrapper.eq(CsStaff::getEnabled, enabled);
        }
        Long value = staffMapper.selectCount(wrapper);
        return value == null ? 0L : value;
    }

    private Map<Long, StaffWorkload> workloadByStaff() {
        Map<Long, StaffWorkload> map = new HashMap<>();
        for (StaffWorkload row : staffMapper.workload()) {
            map.put(row.getStaffId(), row);
        }
        return map;
    }

    private StaffVO toVO(CsStaff staff, StaffWorkload workload) {
        String role = normalizeRole(staff.getRole());
        boolean admin = ROLE_ADMIN.equals(role);
        String displayName = Dicts.label(admin ? Dicts.ADMIN_ROLE : Dicts.STAFF_ROLE, role) + "-" + staff.getName();
        long pending = workload == null || workload.getPendingTickets() == null ? 0L : workload.getPendingTickets();
        long processing = workload == null || workload.getProcessingTickets() == null ? 0L : workload.getProcessingTickets();
        return new StaffVO(
                staff.getId(),
                staff.getStaffNo(),
                staff.getName(),
                displayName,
                staff.getPhone(),
                role,
                staff.getEnabled(),
                isBuiltIn(staff) ? 1 : 0,
                staff.getRemark(),
                pending,
                processing,
                staff.getCreatedAt());
    }

    /** 系统内置账户：seed 出来的兜底管理员，不允许停用 / 删除 */
    private boolean isBuiltIn(CsStaff staff) {
        return staff.getBuiltIn() != null && staff.getBuiltIn() == 1;
    }

    private String builtInMessage(CsStaff staff) {
        String who = ROLE_ADMIN.equalsIgnoreCase(staff.getRole())
                ? Dicts.label(Dicts.ADMIN_ROLE, ROLE_ADMIN) + "-" + staff.getName()
                : staff.getName();
        return "「" + who + "」是系统内置的兜底账户，不能停用或删除；如需更换，请新增其他管理员";
    }

    /** 合法角色：AGENT / LEAD / ADMIN；非法值一律按客服处理 */
    private String normalizeRole(String role) {
        if (Dicts.contains(Dicts.STAFF_ROLE, role)) {
            return role;
        }
        return Dicts.contains(Dicts.ADMIN_ROLE, role) ? ROLE_ADMIN : ROLE_AGENT;
    }

    /** 姓名全表唯一：下拉展示成「客服-小林」，重名就分不清谁是谁 */
    private boolean nameExists(String name, Long excludeId) {
        var wrapper = Wrappers.lambdaQuery(CsStaff.class).eq(CsStaff::getName, name);
        if (excludeId != null) {
            wrapper.ne(CsStaff::getId, excludeId);
        }
        return staffMapper.selectCount(wrapper) > 0;
    }

    private boolean staffNoExists(String staffNo, Long excludeId) {
        var wrapper = Wrappers.lambdaQuery(CsStaff.class).eq(CsStaff::getStaffNo, staffNo);
        if (excludeId != null) {
            wrapper.ne(CsStaff::getId, excludeId);
        }
        return staffMapper.selectCount(wrapper) > 0;
    }

    /** 工号顺延：客服 CS-####、管理员 AD-####，各自取已用最大号 +1；没有历史就从 ####1001 开始 */
    private String nextStaffNo(String role) {
        String prefix = ROLE_ADMIN.equals(role) ? "AD-" : "CS-";
        long max = 1000L;
        for (CsStaff staff : staffMapper.selectList(Wrappers.lambdaQuery(CsStaff.class))) {
            String no = staff.getStaffNo();
            if (no == null || !no.startsWith(prefix)) {
                continue;
            }
            String digits = no.substring(prefix.length());
            if (!digits.isEmpty() && digits.chars().allMatch(Character::isDigit)) {
                max = Math.max(max, Long.parseLong(digits));
            }
        }
        return String.format("%s%04d", prefix, max + 1);
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
