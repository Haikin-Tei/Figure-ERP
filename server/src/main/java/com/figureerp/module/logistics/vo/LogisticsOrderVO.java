package com.figureerp.module.logistics.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 物流单出参（列表 / 详情共用）。
 * <p>
 * 列表场景只填主表 + 汇总字段（itemCount / productSummary），{@code items} 为空；
 * 详情接口才带完整明细，避免列表一次拉回几百行明细。
 * <p>
 * {@code canEdit / canCancel / canDelete / nextStatus} 是给前端按钮用的开关，
 * 判定规则与 Service 里的写操作同源，前端不用再抄一遍状态机。
 */
@Data
@Schema(description = "物流单")
public class LogisticsOrderVO {

    private Long id;

    @Schema(description = "物流单号", example = "LO202611160001")
    private String orderNo;

    @Schema(description = "物流供应商编码")
    private String supplierCode;

    @Schema(description = "物流供应商名称")
    private String supplierName;

    @Schema(description = "快递运单号")
    private String waybillNo;

    @Schema(description = "来源类型：S 销售订单 / T 转储（预留）/ 空为手工或历史单")
    private String sourceType;

    @Schema(description = "来源类型文案：销售订单 / 转储单 / 手工单")
    private String sourceTypeText;

    @Schema(description = "来源单据 id（如 sales_order.id）")
    private Long sourceId;

    @Schema(description = "来源单号快照，如 SO202612010001")
    private String sourceNo;

    @Schema(description = "状态：C 已创建 / T 运输中 / A 已到达 / X 已取消")
    private String status;

    @Schema(description = "状态文案")
    private String statusText;

    @Schema(description = "发货地-省")
    private String originProvince;

    @Schema(description = "发货地-市")
    private String originCity;

    @Schema(description = "发货地-区/县")
    private String originDistrict;

    @Schema(description = "发货地文案，如「上海市 浦东新区」")
    private String originLabel;

    @Schema(description = "收货地-省")
    private String destProvince;

    @Schema(description = "收货地-市")
    private String destCity;

    @Schema(description = "收货地-区/县")
    private String destDistrict;

    @Schema(description = "详细收货地址")
    private String destAddress;

    @Schema(description = "收货地文案，如「广东省 深圳市 南山区」")
    private String destLabel;

    @Schema(description = "收件人姓名")
    private String receiverName;

    @Schema(description = "收件人电话")
    private String receiverPhone;

    @Schema(description = "件数合计")
    private Integer totalQuantity;

    @Schema(description = "重量合计（g）")
    private Integer totalWeight;

    @Schema(description = "重量展示文案，如「1.25 kg」")
    private String weightLabel;

    @Schema(description = "运费（元）")
    private BigDecimal freightAmount;

    @Schema(description = "发货时间")
    private LocalDateTime shipTime;

    @Schema(description = "到达时间")
    private LocalDateTime arriveTime;

    @Schema(description = "经办人")
    private String operator;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "明细行数（几款手办）")
    private Integer itemCount;

    @Schema(description = "手办摘要，如「初音未来 雪未来 等 3 款」")
    private String productSummary;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @Schema(description = "手办明细，仅详情接口返回")
    private List<LogisticsOrderItemVO> items;

    @Schema(description = "能否编辑：仅「已创建」")
    private Boolean canEdit;

    @Schema(description = "能否取消：已创建 / 运输中")
    private Boolean canCancel;

    @Schema(description = "能否删除：仅「已创建」")
    private Boolean canDelete;

    @Schema(description = "下一站状态：C→T、T→A，终态为空")
    private String nextStatus;

    @Schema(description = "下一站按钮文案：发货 / 确认到达，终态为空")
    private String nextStatusText;
}
