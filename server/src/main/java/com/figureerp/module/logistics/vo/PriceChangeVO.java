package com.figureerp.module.logistics.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 物流价格变更单出参。
 * <p>
 * {@code canApprove} / {@code canCancel} 由后端算好，前端照着渲染按钮，
 * 避免「按钮能点但接口 403」；同时也保证「谁能审」的规则只有一份实现。
 */
@Data
@Schema(description = "物流价格变更单")
public class PriceChangeVO {

    private Long id;

    @Schema(description = "变更单号，如 LPC202611130001")
    private String changeNo;

    private String changeType;

    @Schema(description = "变更类型文案：单条新增 / 单条修改 / 单条删除 / 启停变更 / 批量设置全国价")
    private String changeTypeText;

    @Schema(description = "摘要，如「顺丰速运 · 上海市 → 全国 34 条」")
    private String title;

    private String supplierCode;

    @Schema(description = "物流供应商名称，如「顺丰速运」")
    private String supplierName;

    @Schema(description = "出发地文案，如「上海市 浦东新区」")
    private String originLabel;

    @Schema(description = "明细条数")
    private Integer itemCount;

    @Schema(description = "提交说明 / 变更原因")
    private String reason;

    @Schema(description = "P 待审批 / A 已通过 / R 已驳回 / C 已撤销")
    private String status;

    private String statusText;

    @Schema(description = "需要的审批层级：2 物流主管 / 3 管理级")
    private Integer requiredLevel;

    @Schema(description = "审批层级文案，如「物流主管审批」「总经理审批」")
    private String requiredLevelText;

    private Long applyUserId;

    private String applyUserName;

    private String applyRole;

    @Schema(description = "申请人角色文案，如「物流专员」")
    private String applyRoleLabel;

    private LocalDateTime applyTime;

    private Long approveUserId;

    private String approveUserName;

    private LocalDateTime approveTime;

    @Schema(description = "审批意见 / 驳回原因")
    private String approveRemark;

    @Schema(description = "当前用户能否审批这张单（待审批 + 不是自己提的 + 层级够）")
    private Boolean canApprove;

    @Schema(description = "当前用户能否撤销（自己提的 + 待审批）")
    private Boolean canCancel;

    @Schema(description = "明细，仅详情接口返回")
    private List<PriceChangeItemVO> items;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
