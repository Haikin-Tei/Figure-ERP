package com.figureerp.module.prepaid.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 储值卡购买记录（售卡订单）出参。
 * <p>
 * 展示状态不是数据库原值：{@code displayStatus} 由「status + expire_time + 当前时间」推导，
 * 取值为 A 生效中 / E 已过期 / L 长期有效 / C 已作废；操作标识
 * （canExtend / canCancel / canDelete）由后端按权限与状态算好，前端照着渲染按钮。
 */
@Data
@Schema(description = "储值卡购买记录")
public class PrepaidOrderVO {

    private Long id;

    @Schema(description = "售卡订单号：PC + yyyyMMdd + 4 位")
    private String orderNo;

    @Schema(description = "卡号：CD + yyyyMMdd + 4 位")
    private String cardNo;

    @Schema(description = "储值卡模板 id")
    private Long templateId;

    @Schema(description = "模板名称快照（售卡时）")
    private String templateName;

    @Schema(description = "实付（充值）金额快照（元）")
    private BigDecimal payAmount;

    @Schema(description = "赠送金额快照（元）")
    private BigDecimal bonusAmount;

    @Schema(description = "到账金额（= 实付 + 赠送，元）")
    private BigDecimal totalAmount;

    @Schema(description = "有效期（月）快照；null = 长期有效")
    private Integer validityMonths;

    @Schema(description = "有效期文案：如「24 个月」/「长期有效」")
    private String validityText;

    @Schema(description = "是否长期有效（无到期日）")
    private Boolean longTerm;

    @Schema(description = "一次延期可延长月数快照；0 = 不支持延期")
    private Integer extendMonths;

    @Schema(description = "是否支持一次延期（非长期有效且 extendMonths > 0）")
    private Boolean extendable;

    @Schema(description = "是否已申请过一次延期")
    private Boolean extended;

    @Schema(description = "延期办理时间")
    private LocalDateTime extendTime;

    @Schema(description = "关联大客户 id；散客为空")
    private Long customerId;

    @Schema(description = "客户姓名快照")
    private String customerName;

    @Schema(description = "客户电话快照")
    private String customerPhone;

    @Schema(description = "购买时间（有效期起算点）")
    private LocalDateTime buyTime;

    @Schema(description = "到期时间；null = 长期有效")
    private LocalDateTime expireTime;

    @Schema(description = "累计消费金额（储值扣款，含赠送部分）")
    private BigDecimal consumedAmount;

    @Schema(description = "累计退货回退金额（退货把消费退回卡内）")
    private BigDecimal returnedAmount;

    @Schema(description = "净消费 = 已消费 − 退货回退（不小于 0）")
    private BigDecimal netConsumedAmount;

    @Schema(description = "剩余余额 = 到账 − 已消费 + 退货回退")
    private BigDecimal balanceAmount;

    @Schema(description = "折扣率 = 实付 ÷ 到账（4 位小数）")
    private BigDecimal discountRate;

    @Schema(description = "折扣文案，如「8 折」")
    private String discountText;

    @Schema(description = "按当前消费情况判定的退卡方式：FULL 全额退 / PROPORTIONAL 按比例退")
    private String refundMode;

    @Schema(description = "退卡方式中文：全额退（未消费）/ 按比例退（已消费）")
    private String refundModeText;

    @Schema(description = "按规则当前应退金额（元）")
    private BigDecimal refundableAmount;

    @Schema(description = "退卡计算过程文案")
    private String refundRuleText;

    @Schema(description = "数据库状态原值：A 生效 / C 已作废 / R 已退卡")
    private String status;

    @Schema(description = "显示状态：A 生效中 / E 已过期 / L 长期有效 / C 已作废 / R 已退卡")
    private String displayStatus;

    @Schema(description = "状态中文名：生效中 / 已过期 / 长期有效 / 已作废 / 已退卡")
    private String statusText;

    @Schema(description = "是否已过期（等价于 displayStatus = E）")
    private Boolean expired;

    @Schema(description = "距到期天数（负数表示已过期天数）；长期有效为 null")
    private Long daysLeft;

    @Schema(description = "作废原因")
    private String cancelReason;

    @Schema(description = "作废时间")
    private LocalDateTime cancelTime;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "售卡经办人姓名")
    private String operator;

    /* ---- 退卡记录（退卡后才有值） ---- */

    @Schema(description = "已记录的退卡方式：FULL 全额退 / PROPORTIONAL 按比例退；未退卡为 null")
    private String refundType;

    @Schema(description = "已记录的退卡方式中文")
    private String refundTypeText;

    @Schema(description = "已记录的退卡退款金额（元）；未退卡为 null")
    private BigDecimal refundAmount;

    @Schema(description = "退卡时间")
    private LocalDateTime refundTime;

    @Schema(description = "退卡原因")
    private String refundReason;

    @Schema(description = "退卡经办人")
    private String refundOperator;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    @Schema(description = "当前用户能否申请一次延期（有写权限、未作废、非长期、可延期且未延期过）")
    private Boolean canExtend;

    @Schema(description = "当前用户能否作废（有写权限且未作废）")
    private Boolean canCancel;

    @Schema(description = "当前用户能否删除（有写权限且已作废）")
    private Boolean canDelete;

    @Schema(description = "当前用户能否登记消费（有写权限、生效可用且余额大于 0）")
    private Boolean canConsume;

    @Schema(description = "当前用户能否登记退货回退（有写权限、生效可用且有已消费未回退金额）")
    private Boolean canRollback;

    @Schema(description = "当前用户能否办理退卡（有写权限、业务上可退）")
    private Boolean canRefund;

    @Schema(description = "不可退卡原因；可退时为 null")
    private String refundBlockReason;
}
