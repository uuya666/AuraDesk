package com.example.csagent.staff.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 客服账户新增 / 修改。
 *
 * @param staffNo 工号，选填；留空时由后端按 CS-#### 顺延生成
 * @param name    姓名，必填且全表唯一，下拉展示为「客服-小林」
 * @param phone   手机号，选填
 * @param role    AGENT 客服 / LEAD 组长，非法值降级为 AGENT
 * @param enabled 1 在岗 / 0 停用，不传默认 1
 * @param remark  备注，选填
 */
public record StaffSaveRequest(

        @Size(max = 20, message = "staffNo 长度不能超过 20 个字符")
        String staffNo,

        @NotBlank(message = "name 不能为空")
        @Size(max = 50, message = "name 长度不能超过 50 个字符")
        String name,

        @Size(max = 20, message = "phone 长度不能超过 20 个字符")
        String phone,

        String role,

        Integer enabled,

        @Size(max = 255, message = "remark 长度不能超过 255 个字符")
        String remark
) {
}
