package com.figureerp.module.system.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.Map;

/** 员工信息变更单出参 */
@Data
@Schema(description = "员工信息变更单")
public class UserChangeVO {

    private Long id;

    @Schema(description = "变更单号：UPC+yyyyMMdd+4位")
    private String changeNo;

    private Long targetUserId;

    @Schema(description = "被修改员工姓名快照")
    private String targetName;

    private Long applicantId;

    @Schema(description = "提交人姓名快照")
    private String applicantName;

    @Schema(description = "状态：P待审批 A已通过 R已驳回 C已撤销")
    private String status;

    @Schema(description = "状态文案")
    private String statusText;

    @Schema(description = "申请事由")
    private String reason;

    @Schema(description = "修改前字段快照；人事岗的 idCard 已掩码")
    private Map<String, String> beforeData;

    @Schema(description = "申请修改后字段快照；人事岗的 idCard 已掩码")
    private Map<String, String> afterData;

    @Schema(description = "审批人姓名快照")
    private String approverName;

    @Schema(description = "审批意见")
    private String approveRemark;

    private LocalDateTime applyTime;

    private LocalDateTime approveTime;

    @Schema(description = "当前登录人能否审批（人事主管 + 待审批 + 非本人提交）")
    private Boolean canApprove;

    @Schema(description = "当前登录人能否撤销（申请人本人 + 待审批）")
    private Boolean canCancel;
}
