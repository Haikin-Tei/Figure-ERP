package com.figureerp.module.prepaid.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 储值卡售后流水出参。 */
@Data
@Schema(description = "储值卡售后流水")
public class PrepaidCardFlowVO {

    private Long id;

    @Schema(description = "储值卡订单 id")
    private Long cardId;

    @Schema(description = "卡号")
    private String cardNo;

    @Schema(description = "流水类型：C 消费扣款 / T 退货回退 / F 退卡结算")
    private String type;

    @Schema(description = "流水类型中文：消费扣款 / 退货回退 / 退卡结算")
    private String typeText;

    @Schema(description = "金额（元，正数；消费扣款减少余额、退货回退回补余额、退卡结算为实际退款）")
    private BigDecimal amount;

    @Schema(description = "业务发生时间")
    private LocalDateTime flowTime;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "经办人")
    private String operator;

    private LocalDateTime createTime;
}
