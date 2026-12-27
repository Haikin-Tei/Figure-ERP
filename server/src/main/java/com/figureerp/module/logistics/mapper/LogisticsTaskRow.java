package com.figureerp.module.logistics.mapper;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 物流任务混合查询的原始行（UNION ALL 结果映射）。
 * <p>
 * 字段名与 {@code LogisticsTaskMapper.xml} 中第一段 SELECT 的列别名一致（snake_case → camelCase）；
 * 只给 Service 组装 VO 用，不直接出接口。
 */
@Data
public class LogisticsTaskRow {

    private String kind;
    private String sourceType;
    private Long sourceId;
    private String sourceNo;
    private Long logisticsId;
    private String orderNo;
    private String status;
    private String supplierCode;
    private String waybillNo;
    private String expressCompany;
    private String trackingNo;
    private String originProvince;
    private String originCity;
    private String originDistrict;
    private String originWarehouseName;
    private String originWarehouseAddress;
    private String destProvince;
    private String destCity;
    private String destDistrict;
    private String destAddress;
    private String receiverAddress;
    private String receiverName;
    private String receiverPhone;
    private Integer totalQuantity;
    private Integer totalWeight;
    private BigDecimal freightAmount;
    private String operatorName;
    private String remark;
    private LocalDateTime orderTime;
    private LocalDateTime shipTime;
    private LocalDateTime arriveTime;
    private LocalDateTime receivedTime;
    private LocalDateTime createTime;
    private String itemName;
}
