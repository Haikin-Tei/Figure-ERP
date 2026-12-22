package com.figureerp.module.prepaid.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 储值卡售后流水（消费扣款 / 退货回退 / 退卡结算）。
 * <p>
 * 一条流水 = 一次储值资金变动；金额统一存正数，方向由 type 决定。
 * 卡上的 consumed_amount / returned_amount 是流水汇总，计算退卡金额时按净消费口径。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prepaid_card_flow")
public class PrepaidCardFlow extends BaseEntity {

    /** 储值卡订单 prepaid_card_order.id */
    private Long cardId;

    /** 卡号快照 */
    private String cardNo;

    /** 流水类型：C 消费扣款 / T 退货回退 / F 退卡结算 */
    private String type;

    /** 金额（元，正数） */
    private BigDecimal amount;

    /** 业务发生时间 */
    private LocalDateTime flowTime;

    /** 备注 */
    private String remark;

    /** 经办人姓名 */
    private String operator;
}
