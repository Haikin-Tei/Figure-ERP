package com.figureerp.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 员工信息变更单（单头）。
 * <p>
 * 一个员工同一时间只允许一张待审批单；审批通过后把 after_data 整份写回 sys_user，
 * 驳回 / 撤销都不动员工档案。before_data 用于在审批时检测并发修改。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user_change")
public class SysUserChange extends BaseEntity {

    /** 变更单号：UPC + yyyyMMdd + 4 位序号 */
    private String changeNo;

    /** 被修改的员工 sys_user.id */
    private Long targetUserId;

    /** 被修改员工姓名快照 */
    private String targetName;

    /** 提交人 sys_user.id */
    private Long applicantId;

    /** 提交人姓名快照 */
    private String applicantName;

    /** P 待审批 / A 已通过 / R 已驳回 / C 已撤销 */
    private String status;

    /** 提交前员工可编辑字段快照（JSON） */
    private String beforeData;

    /** 申请修改后的字段快照（JSON） */
    private String afterData;

    /** 申请事由 */
    private String reason;

    /** 审批人 sys_user.id */
    private Long approverId;

    /** 审批人姓名快照 */
    private String approverName;

    /** 审批意见 */
    private String approveRemark;

    private LocalDateTime applyTime;

    private LocalDateTime approveTime;
}
