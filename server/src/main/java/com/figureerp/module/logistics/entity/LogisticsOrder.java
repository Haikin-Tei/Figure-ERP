package com.figureerp.module.logistics.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 物流单（发货运输单）。
 * <p>
 * 一条记录 = 一次发货。只记录运输事实，不碰库存 ——
 * 库存增减由出入库单负责，物流单管的是「包裹到哪了」。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("logistics_order")
public class LogisticsOrder extends BaseEntity {

    /** 物流单号：LO + yyyyMMdd + 4 位序号 */
    private String orderNo;

    /** 物流供应商编码，见 LogisticsSupplier 枚举 */
    private String supplierCode;

    /** 快递运单号，手填，可空 */
    private String waybillNo;

    /** C 已创建 / T 运输中 / A 已到达 / X 已取消 */
    private String status;

    /** 发货地-省 */
    private String originProvince;

    /** 发货地-市 */
    private String originCity;

    /** 发货地-区/县 */
    private String originDistrict;

    /** 收货地-省 */
    private String destProvince;

    /** 收货地-市 */
    private String destCity;

    /** 收货地-区/县 */
    private String destDistrict;

    /** 详细收货地址（街道、门牌） */
    private String destAddress;

    /** 收件人姓名 */
    private String receiverName;

    /** 收件人电话 */
    private String receiverPhone;

    /** 件数合计，按明细重算 */
    private Integer totalQuantity;

    /** 重量合计（g），按明细「数量 × 带盒重量」重算 */
    private Integer totalWeight;

    /** 运费（元），可空 */
    private BigDecimal freightAmount;

    /** 发货时间：C → T 时写入 */
    private LocalDateTime shipTime;

    /** 到达时间：T → A 时写入 */
    private LocalDateTime arriveTime;

    /** 经办人姓名 */
    private String operator;

    /** 备注 */
    private String remark;
}
