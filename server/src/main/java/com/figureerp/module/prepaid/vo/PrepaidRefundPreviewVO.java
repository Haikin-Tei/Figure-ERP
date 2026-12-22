package com.figureerp.module.prepaid.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 储值卡退卡试算出参（退卡弹窗的明细）。
 * <p>
 * 口径：
 * <ul>
 *   <li>未消费（或消费已全部退货回退，净消费 = 0）：全额退实付金额；</li>
 *   <li>已消费：折扣率 = 实付 ÷ 到账（储值卡本身相当于打了这个折扣），
 *       应退 = 剩余余额（到账 − 已消费 + 退货回退）× 折扣率，四舍五入保留 2 位。</li>
 * </ul>
 * 该计算不改变数据，只用于展示与确认；真正退卡时后端按同一口径重新计算并落库。
 */
@Data
@Schema(description = "储值卡退卡试算结果")
public class PrepaidRefundPreviewVO {

    private Long cardId;
    private String orderNo;
    private String cardNo;
    private Long templateId;
    private String templateName;
    private String customerName;
    private String customerPhone;

    @Schema(description = "数据库状态：A 生效 / C 已作废 / R 已退卡")
    private String status;

    @Schema(description = "显示状态：A 生效中 / E 已过期 / L 长期有效 / C 已作废 / R 已退卡")
    private String displayStatus;

    private String statusText;

    private BigDecimal payAmount;
    private BigDecimal bonusAmount;
    private BigDecimal totalAmount;

    @Schema(description = "累计消费金额（含赠送部分）")
    private BigDecimal consumedAmount;

    @Schema(description = "累计退货回退金额（退货退回卡内）")
    private BigDecimal returnedAmount;

    @Schema(description = "净消费 = 已消费 − 退货回退（不小于 0）")
    private BigDecimal netConsumedAmount;

    @Schema(description = "剩余余额 = 到账 − 已消费 + 退货回退")
    private BigDecimal balanceAmount;

    @Schema(description = "折扣率 = 实付 ÷ 到账（4 位小数），如 0.8000")
    private BigDecimal discountRate;

    @Schema(description = "折扣文案，如「8 折」")
    private String discountText;

    @Schema(description = "退卡方式（按当前消费情况判定）：FULL 全额退 / PROPORTIONAL 按比例退")
    private String refundMode;

    @Schema(description = "退卡方式中文：全额退（未消费）/ 按比例退（已消费）")
    private String refundModeText;

    @Schema(description = "按规则试算的应退金额（元）")
    private BigDecimal refundableAmount;

    @Schema(description = "计算过程文案")
    private String refundRuleText;

    @Schema(description = "业务上是否可以退卡（不区分当前用户权限；权限在列表 canRefund 里带上）")
    private Boolean canRefund;

    @Schema(description = "不可退卡原因；可退时为 null")
    private String blockReason;

    /* ---- 已退卡记录（未退卡时为 null） ---- */

    @Schema(description = "已记录的退卡方式（退卡后）：FULL / PROPORTIONAL")
    private String refundType;

    @Schema(description = "已记录的退卡方式中文")
    private String refundTypeText;

    @Schema(description = "已记录的退卡金额（元）")
    private BigDecimal refundAmount;

    private LocalDateTime refundTime;
    private String refundReason;
    private String refundOperator;
}
