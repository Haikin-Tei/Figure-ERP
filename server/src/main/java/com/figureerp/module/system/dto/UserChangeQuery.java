package com.figureerp.module.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/** 员工信息变更单查询条件 */
@Data
@Schema(description = "员工信息变更单查询条件")
public class UserChangeQuery {

    @Schema(description = "页码，从 1 开始", example = "1")
    @Min(value = 1, message = "页码不能小于 1")
    private Integer page = 1;

    @Schema(description = "每页条数", example = "10")
    @Min(value = 1, message = "每页条数不能小于 1")
    @Max(value = 100, message = "每页条数不能超过 100")
    private Integer size = 10;

    @Schema(description = "状态：P待审批 A已通过 R已驳回 C已撤销")
    private String status;

    @Schema(description = "关键字：单号 / 被修改员工姓名 / 提交人姓名")
    private String keyword;

    @Schema(description = "被修改员工 ID")
    private Long targetUserId;

    @Schema(description = "提交人 ID（人事专员看自己的单时由后端强制加上）")
    private Long applicantId;

    /** 只看等我审批的：待审批 + 不是我提交的 */
    private Boolean onlyPendingForMe;
}
