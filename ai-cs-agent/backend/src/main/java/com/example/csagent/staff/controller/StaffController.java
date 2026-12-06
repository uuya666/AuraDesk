package com.example.csagent.staff.controller;

import com.example.csagent.common.R;
import com.example.csagent.staff.dto.StaffSaveRequest;
import com.example.csagent.staff.dto.StaffStatusRequest;
import com.example.csagent.staff.service.StaffService;
import com.example.csagent.staff.vo.StaffStatsVO;
import com.example.csagent.staff.vo.StaffVO;
import com.example.csagent.oplog.support.OpLog;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 账户接口：工单指派的下拉数据源、客服工作台的「当前客服」名单、管理员账户列表。
 *
 * <p>客服账户与管理员账户共用 cs_staff 表，用 role 区分：客服页传 role=STAFF（默认），
 * 管理员页传 role=ADMIN。账户不参与登录，只解决「指派给谁 / 谁在处理 / 谁有后台权限」。
 */
@Tag(name = "10. 客服", description = "客服账户列表、指派下拉、统计、增改、启停用、删除；role 区分客服与管理员")
@RestController
@RequestMapping("/api/staff")
public class StaffController {

    private final StaffService staffService;

    public StaffController(StaffService staffService) {
        this.staffService = staffService;
    }

    @Operation(summary = "账户列表", description = "role=STAFF 客服（默认）/ ADMIN 管理员；支持姓名/工号/手机号关键词与状态过滤")
    @GetMapping
    public R<List<StaffVO>> list(@RequestParam(name = "keyword", required = false) String keyword,
                                 @RequestParam(name = "enabled", required = false) Integer enabled,
                                 @RequestParam(name = "role", required = false) String role) {
        return R.ok(staffService.list(keyword, enabled, role));
    }

    @Operation(summary = "指派下拉", description = "只有在岗客服，按在办工单数升序，展示名形如「客服-小林」")
    @GetMapping("/options")
    public R<List<StaffVO>> options() {
        return R.ok(staffService.options());
    }

    @Operation(summary = "账户统计", description = "role=STAFF 客服 / ADMIN 管理员；管理员口径不含工单数")
    @GetMapping("/stats")
    public R<StaffStatsVO> stats(@RequestParam(name = "role", required = false) String role) {
        return R.ok(staffService.stats(role));
    }

    @Operation(summary = "客服详情")
    @GetMapping("/{id}")
    public R<StaffVO> detail(@PathVariable("id") Long id) {
        return R.ok(staffService.detail(id));
    }

    @Operation(summary = "新增客服", description = "姓名全表唯一（409）；工号留空自动顺延 CS-####")
    @OpLog(module = "STAFF", action = "CREATE")
    @PostMapping
    public R<StaffVO> create(@Valid @RequestBody StaffSaveRequest request) {
        return R.ok(staffService.create(request));
    }

    @Operation(summary = "修改客服", description = "姓名 / 工号唯一，重复 409；停用后不再出现在指派下拉")
    @PutMapping("/{id}")
    @OpLog(module = "STAFF", action = "UPDATE")
    public R<StaffVO> update(@PathVariable("id") Long id,
                             @Valid @RequestBody StaffSaveRequest request) {
        return R.ok(staffService.update(id, request));
    }

    @Operation(summary = "客服启停用", description = "1 在岗 / 0 停用；停用不影响已指派的历史工单")
    @PutMapping("/{id}/status")
    @OpLog(module = "STAFF", action = "STATUS")
    public R<StaffVO> updateStatus(@PathVariable("id") Long id,
                                   @Valid @RequestBody StaffStatusRequest request) {
        return R.ok(staffService.updateStatus(id, request.enabled()));
    }

    @Operation(summary = "删除客服", description = "被工单引用过一律拒绝（409），请改为停用")
    @DeleteMapping("/{id}")
    @OpLog(module = "STAFF", action = "DELETE")
    public R<Void> delete(@PathVariable("id") Long id) {
        staffService.delete(id);
        return R.ok();
    }
}
