package com.figureerp.module.logistics.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 物流价格变更明细（一行 = 一条价格的改动）。
 * <p>
 * 同时存「变更前」与「变更后」两套值：
 * <ul>
 *   <li>{@code before*} —— 提交那一刻从 {@code logistics_price} 抄下来的旧值。
 *       驳回 / 撤销时按它还原，详情页也用它显示「12.00 → 15.00」；</li>
 *   <li>正式字段（首重 / 续重 / 时效 / 状态 / 备注）—— 审批通过后要写进价格表的新值。</li>
 * </ul>
 * 只存新值是不够的：提交后旧价会被立即停用，若没有 before 快照，驳回时无法知道原来该不该启用。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("logistics_price_change_item")
public class LogisticsPriceChangeItem extends BaseEntity {

    /** 所属变更单 */
    private Long changeId;

    /** 目标价格 id；新增（CREATE）时为空 */
    private Long priceId;

    /** 动作：CREATE / UPDATE / DELETE / STATUS，见 PriceChangeAction */
    private String action;

    private String supplierCode;

    private String originProvince;

    private String originCity;

    private String originDistrict;

    private String destProvince;

    private String destCity;

    /** 变更后：首重重量 kg */
    private BigDecimal firstWeight;

    /** 变更后：首重价格 */
    private BigDecimal firstPrice;

    /** 变更后：续重单位 kg */
    private BigDecimal additionalWeight;

    /** 变更后：续重单价 */
    private BigDecimal additionalPrice;

    /** 变更后：预计时效（天） */
    private Integer estimatedDays;

    /** 变更后：状态 1 启用 / 0 停用 */
    private Integer status;

    /** 变更后：备注 */
    private String remark;

    /** 变更前：首重重量 kg */
    private BigDecimal beforeFirstWeight;

    /** 变更前：首重价格 */
    private BigDecimal beforeFirstPrice;

    /** 变更前：续重单位 kg */
    private BigDecimal beforeAdditionalWeight;

    /** 变更前：续重单价 */
    private BigDecimal beforeAdditionalPrice;

    /** 变更前：预计时效（天） */
    private Integer beforeEstimatedDays;

    /** 变更前：状态，驳回 / 撤销时据此还原 */
    private Integer beforeStatus;

    /** 变更前：备注 */
    private String beforeRemark;

    /** 变更前：目的地-省，用于判断「只改了目的地」也算有效变更 */
    private String beforeDestProvince;

    /** 变更前：目的地-市 */
    private String beforeDestCity;
}
