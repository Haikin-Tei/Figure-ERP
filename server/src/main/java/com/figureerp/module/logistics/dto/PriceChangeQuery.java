package com.figureerp.module.logistics.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/**
 * 物流价格变更单查询参数。
 * <p>
 * {@code onlyMine} 与 {@code onlyPendingForMe} 是两个不同的问题：
 * 前者是「我提交过哪些变更」，后者是「有哪些单等我审」。审批人的高频动作是后者，
 * 所以单独给一个开关，而不是让前端自己按 applyUserId 反着筛。
 */
@Data
public class PriceChangeQuery {

    @Min(value = 1, message = "页码从 1 开始")
    private Integer page = 1;

    @Min(value = 1, message = "每页至少 1 条")
    @Max(value = 100, message = "每页最多 100 条")
    private Integer size = 10;

    /** 单号或摘要模糊 */
    private String keyword;

    /** 状态：P 待审批 / A 已通过 / R 已驳回 / C 已撤销 */
    private String status;

    /** 变更类型：S / U / D / T / B */
    private String changeType;

    /** 物流供应商编码 */
    private String supplierCode;

    /** 只看我提交的 */
    private Boolean onlyMine;

    /** 只看等我审批的（待审批 + 不是我提的 + 我够权限审） */
    private Boolean onlyPendingForMe;

    /** 排序：createDesc（默认）/ applyAsc */
    private String sortBy = "createDesc";
}
