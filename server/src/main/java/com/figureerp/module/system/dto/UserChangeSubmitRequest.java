package com.figureerp.module.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 人事专员提交员工信息变更单。
 * <p>
 * 复用 {@link UserSaveRequest} 的全部可编辑字段（整个编辑表单都能申请改），
 * 额外的 userId 指定改谁、reason 说明为什么改。账号和密码不在范围内：
 * 账号创建后不可改，密码走「重置密码」接口。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "员工信息变更单提交参数")
public class UserChangeSubmitRequest extends UserSaveRequest {

    @Schema(description = "被修改的员工 sys_user.id", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "请选择要修改的员工")
    private Long userId;

    @Schema(description = "申请事由")
    @Size(max = 500, message = "申请事由不能超过 500 个字符")
    private String reason;
}
