package com.figureerp.module.prepaid.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 储值卡充值模板（储值卡充值 → 储值卡模板列表 / 新增储值卡模板）。
 * <p>
 * 一种充值档位规则：例如「充 500 送 100」= pay_amount 500、bonus_amount 100，到账 600。
 * <p>
 * validity_months 为 NULL 表示长期有效（无到期日）；extend_months 为每张售出的卡
 * 可申请一次延期时顺延的月数（0 = 不支持延期）。长期有效卡不需要延期，固定为 0，
 * 所以两个可空字段在更新时用 {@link FieldStrategy#ALWAYS} —— MyBatis-Plus 默认忽略 null，
 * 否则「从 24 个月改成长期有效」清不掉原有效期。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prepaid_card_template")
public class PrepaidCardTemplate extends BaseEntity {

    /** 模板名称，如「充500送100」；未删除记录内唯一 */
    private String name;

    /** 充值金额（客户实付，元） */
    private BigDecimal payAmount;

    /** 赠送金额（元），可为 0 */
    private BigDecimal bonusAmount;

    /** 有效期（月）；null = 长期有效 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer validityMonths;

    /** 一次延期可延长的月数；0 = 不支持延期 */
    private Integer extendMonths;

    /** 状态：1 启用 / 0 停用 */
    private Integer status;

    /** 备注 / 使用说明 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;

    /** 创建人姓名 */
    private String operator;
}
