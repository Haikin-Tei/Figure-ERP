package com.figureerp.module.customer.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 大客户档案（目录维护 → 大客户目录维护）。
 * <p>
 * 一条记录 = 一位需要长期维护的客户。和 {@code sales_order.customer_name} 的分工：
 * 订单上存的是下单当时的昵称快照（随手填、一人多名），本表才是客户主数据，
 * 订单靠 {@code customer_id} 指过来，才能回答「这位客户以前买过什么」。
 * <p>
 * 可空字段统一加 {@link FieldStrategy#ALWAYS}：编辑时把手机号 / 地址清空，
 * MyBatis-Plus 默认会忽略 null（当成「不修改」），导致清空操作不生效。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("key_customer")
public class KeyCustomer extends BaseEntity {

    /** 姓名 / 称呼，未删除记录内唯一 */
    private String name;

    /** 手机号，用于生日祝福与历史订单匹配 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String phone;

    /** 生日（含年份）：既能算「还有几天过生日」，也能算年龄 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate birthday;

    /** 省 / 直辖市 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String province;

    /** 市 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String city;

    /** 区 / 县 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String district;

    /** 常用收货地址（街道 / 门牌） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String address;

    /** 备注：偏好、送礼习惯等 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;

    /** 1 维护中 / 0 停止维护，见 CustomerStatus */
    private Integer status;
}
