package com.figureerp.module.prepaid.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 客户购买储值卡记录（储值卡充值 → 客户购买储值卡 / 储值卡购买记录）。
 * <p>
 * 客户买一张卡 = 一条记录（售卡订单与卡号 1:1）。template_name / pay_amount / bonus_amount /
 * validity_months / extend_months 都是售卡时的快照：模板后来改名、改档位、改有效期，
 * 已经卖出去的卡按快照执行，不跟着变。
 * <p>
 * expire_time 由后端按「购买时间 + 有效期月数」算好（长期有效为 null），
 * 不依赖前端计算，避免有人改系统时间绕过有效期。
 * <p>
 * 可空字段统一 {@link FieldStrategy#ALWAYS}：作废 / 延期时显式 set，编辑快照以外
 * 的字段也可能清空（如无）。这里保留是为了以后扩展编辑备注时不踩「传 null 不更新」的坑。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prepaid_card_order")
public class PrepaidCardOrder extends BaseEntity {

    /** 售卡订单号：PC + yyyyMMdd + 4 位流水 */
    private String orderNo;

    /** 卡号：CD + yyyyMMdd + 4 位流水 */
    private String cardNo;

    /** 储值卡模板 id */
    private Long templateId;

    /** 模板名称快照 */
    private String templateName;

    /** 实付（充值）金额快照（元） */
    private BigDecimal payAmount;

    /** 赠送金额快照（元） */
    private BigDecimal bonusAmount;

    /** 有效期（月）快照；null = 长期有效 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer validityMonths;

    /** 一次延期可延长月数快照；0 = 不支持延期 */
    private Integer extendMonths;

    /** 关联大客户 id；散客为空 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long customerId;

    /** 客户姓名 / 称呼快照 */
    private String customerName;

    /** 客户电话快照 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String customerPhone;

    /** 购买时间（有效期起算点） */
    private LocalDateTime buyTime;

    /** 到期时间；null = 长期有效 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime expireTime;

    /** 是否已申请一次延期：0 否 / 1 是 */
    private Integer extended;

    /** 延期办理时间 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime extendTime;

    /** 累计消费金额（储值扣款，含赠送部分）；余额 = 到账 − 消费 + 退货回退 */
    private BigDecimal consumedAmount;

    /** 累计退货回退金额（退货把消费退回卡内） */
    private BigDecimal returnedAmount;

    /** 退卡方式：FULL 全额退（未消费）/ PROPORTIONAL 按比例退（已消费） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String refundType;

    /** 退卡退款金额（元） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal refundAmount;

    /** 退卡时间 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime refundTime;

    /** 退卡原因 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String refundReason;

    /** 退卡经办人 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String refundOperator;

    /** 数据库状态：A 生效 / C 已作废 / R 已退卡 */
    private String status;

    /** 作废原因 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String cancelReason;

    /** 作废时间 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime cancelTime;

    /** 备注 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;

    /** 售卡经办人姓名 */
    private String operator;
}
