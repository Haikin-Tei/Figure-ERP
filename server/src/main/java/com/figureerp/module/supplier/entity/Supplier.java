package com.figureerp.module.supplier.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 供应商 / 进货渠道档案（目录维护 → 供应商目录维护）。
 * <p>
 * 一条记录 = 一个进货渠道：从哪家进的货、谁来对接、货是从平台还是门店买的。
 * <p>
 * 可空字段统一加 {@link FieldStrategy#ALWAYS}：编辑时用户把联系电话、地址清空，
 * MyBatis-Plus 默认会忽略 null（当成「不修改」），导致清空操作不生效。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("supplier")
public class Supplier extends BaseEntity {

    /** 名称：企业全称 / 个体户或店名 / 平台店铺名，未删除记录内唯一 */
    private String name;

    /** 渠道类型：C 企业合作 / I 个人商户 / P 电商平台 / S 线下门店，见 SupplierType */
    private String type;

    /** 电商平台：PDD / DY / TB / TM / XY / OTHER，仅 type=P 时有值 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String platform;

    /** 平台店铺名，仅 type=P */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String shopName;

    /** 购买地点：商场 / 门店 / 展会，type=P 或 S 时填写 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String purchasePlace;

    /** 责任人（实际经手购买的人）sys_user.id */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long buyerId;

    /** 责任人姓名快照，用户改名后历史记录仍显示当时的名字 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String buyerName;

    /** 对方联系人 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String contactName;

    /** 联系电话 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String contactPhone;

    /** 省 / 直辖市 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String province;

    /** 市 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String city;

    /** 区 / 县 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String district;

    /** 详细地址（门牌），对无权限用户隐藏 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String address;

    /** 纳税人识别号，企业合作才可能需要 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String taxNo;

    /** 备注 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;

    /** 1 启用（出现在入库单下拉）/ 0 停用 */
    private Integer status;
}
