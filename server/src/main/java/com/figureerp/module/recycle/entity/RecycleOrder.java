package com.figureerp.module.recycle.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 二手商品回收单（回收系统 → 二手商品回收）。
 * <p>
 * 一条记录 = 一位客户把一件 / 一批闲置手办卖回工作室的回收单据：
 * 建单（待收货）→ 客户寄货 → 工作室确认收货（待验货）→ 验货通过则收购打款（已收购）
 * 或验货不通过退回（已退回）。详见 {@code RecycleStatus}。
 * <p>
 * customer_name / customer_phone 是建单时的快照：客户档案（key_customer）后来改名字 / 换号，
 * 不影响历史单据；customer_id 可空，散客也能收。
 * <p>
 * 可空字段统一加 {@link FieldStrategy#ALWAYS}：编辑时把某个可选项清空（例如删掉填错的
 * 快递单号 / 期望价），MyBatis-Plus 默认会忽略 null（当成「不修改」），导致清空不生效。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("recycle_order")
public class RecycleOrder extends BaseEntity {

    /** 回收单号：留空自动生成 RC + yyyyMMdd + 4 位 */
    private String recycleNo;

    /** 展示图片 URL（单张，可空）：/uploads/products/... 或外链，列表「展示图片」列使用 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String imageUrl;

    /** 关联大客户 key_customer.id，可空：散客不挂档案 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long customerId;

    /** 客户姓名 / 称呼（建单时快照） */
    private String customerName;

    /** 客户电话（建单时快照） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String customerPhone;

    /** 回收商品名称 / 描述 */
    private String itemName;

    /** 成色编码，见 RecycleItemCondition */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String itemCondition;

    /** 回收件数 */
    private Integer quantity;

    /** 客户期望价（元） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal expectedAmount;

    /** 我方初估报价（元） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal offerAmount;

    /** 最终收购价 / 打款给客户的金额（元）：验货通过时写入 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal payAmount;

    /** 客户寄回快递公司 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String expressCompany;

    /** 客户寄回快递单号 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String trackingNo;

    /** 状态：P 待收货 / R 待验货 / D 已收购 / J 已退回 / X 已取消 */
    private String status;

    /** 工作室确认收货时间（P → R） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime receivedTime;

    /** 验货通过 / 收购时间（R → D） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime purchasedTime;

    /** 打款给客户时间（R → D，与收购同时写入） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime payTime;

    /** 验货未通过 / 退回原因（R → J） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String rejectReason;

    /** 备注 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;

    /** 创建人（经办人）姓名 */
    private String operator;
}
