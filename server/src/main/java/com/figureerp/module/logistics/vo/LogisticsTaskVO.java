package com.figureerp.module.logistics.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 物流任务行（物流单列表混合列表出参）。
 * <p>
 * 列表统一展示三类来源：
 * <ul>
 *   <li>{@code SALE}：销售订单待发货（虚拟行，尚未生成物流单）—— 操作为「发货物流」；</li>
 *   <li>{@code LOGISTICS}：已生成的物流单（销售来源 / 手工历史单）—— 操作为确认到达、编辑、取消等；</li>
 *   <li>{@code RETURN}：回收单（退货）待接收 / 已接收（虚拟行）—— 操作为「确认接收」。</li>
 * </ul>
 * 按钮开关（canShip / canConfirmReceive / canEdit / canCancel / canDelete / nextStatus）
 * 与后端写接口同源判定，前端照着渲染即可。
 */
@Data
@Schema(description = "物流任务行")
public class LogisticsTaskVO {

    @Schema(description = "行唯一标识（前端 row-key），如 SALE-12 / LOGISTICS-5 / RETURN-3")
    private String key;

    @Schema(description = "行类型：SALE 销售待发货 / LOGISTICS 物流单 / RETURN 回收单")
    private String kind;

    @Schema(description = "来源类型：S 销售订单 / R 回收退货 / M 手工单")
    private String sourceType;

    @Schema(description = "来源类型文案：销售订单 / 回收退货 / 手工单")
    private String sourceTypeText;

    @Schema(description = "来源单据 id（销售订单 id / 回收单 id，物流单行为其来源 id，可空）")
    private Long sourceId;

    @Schema(description = "来源单号快照：销售订单号 / 回收单号 / 物流单的来源单号")
    private String sourceNo;

    @Schema(description = "物流单 id，仅 kind=LOGISTICS 有值")
    private Long logisticsId;

    @Schema(description = "展示单号：销售订单号 / 物流单号 / 回收单号")
    private String orderNo;

    @Schema(description = "统一状态：PENDING_SHIP 待发货 / PENDING_RECEIVE 待接收 / RECEIVED 已接收 / C 已创建 / T 运输中 / A 已到达 / X 已取消")
    private String status;

    @Schema(description = "状态文案")
    private String statusText;

    @Schema(description = "物流供应商编码（物流单行）")
    private String supplierCode;

    @Schema(description = "物流供应商名称（物流单行）")
    private String supplierName;

    @Schema(description = "快递运单号（物流单行）")
    private String waybillNo;

    @Schema(description = "客户寄回快递公司（回收单行）")
    private String expressCompany;

    @Schema(description = "客户寄回快递单号（回收单行）")
    private String trackingNo;

    @Schema(description = "发货地-省（物流单行）")
    private String originProvince;

    @Schema(description = "发货地-市（物流单行）")
    private String originCity;

    @Schema(description = "发货地-区/县（物流单行）")
    private String originDistrict;

    @Schema(description = "发货地文案：物流单按省市区拼装；销售行取发货仓名称；回收行固定「客户寄回」")
    private String originLabel;

    @Schema(description = "发货仓库名称（销售待发货行）")
    private String originWarehouseName;

    @Schema(description = "发货仓库地址（销售待发货行）")
    private String originWarehouseAddress;

    @Schema(description = "收货地-省")
    private String destProvince;

    @Schema(description = "收货地-市")
    private String destCity;

    @Schema(description = "收货地-区/县")
    private String destDistrict;

    @Schema(description = "详细收货地址")
    private String destAddress;

    @Schema(description = "收货地文案：物流单 / 销售行按省市区拼装（跳过直辖市占位层）；回收行固定「工作室」")
    private String destLabel;

    @Schema(description = "收件人 / 客户姓名")
    private String receiverName;

    @Schema(description = "收件人电话：物流单行返回录入号码；销售 / 回收行列表不下发明文，只给掩码")
    private String receiverPhone;

    @Schema(description = "收件人电话掩码（如 138****8001）")
    private String receiverPhoneMasked;

    @Schema(description = "件数合计")
    private Integer totalQuantity;

    @Schema(description = "重量合计（g），销售 / 回收行可能为空")
    private Integer totalWeight;

    @Schema(description = "重量展示文案")
    private String weightLabel;

    @Schema(description = "运费（元），物流单行")
    private BigDecimal freightAmount;

    @Schema(description = "经办人")
    private String operator;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "下单时间 / 建单时间")
    private LocalDateTime orderTime;

    @Schema(description = "发货时间（物流单）")
    private LocalDateTime shipTime;

    @Schema(description = "到达时间（物流单）")
    private LocalDateTime arriveTime;

    @Schema(description = "确认收货时间（回收单）")
    private LocalDateTime receivedTime;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "明细行数（几款手办 / 回收 1 条）")
    private Integer itemCount;

    @Schema(description = "手办摘要，如「初音未来 雪未来 等 3 款」")
    private String productSummary;

    @Schema(description = "能否发货物流：销售待发货行 + 当前用户为物流岗或管理级")
    private Boolean canShip;

    @Schema(description = "能否确认接收：回收待收货行 + 当前用户为物流岗 / 销售岗 / 主管级及以上")
    private Boolean canConfirmReceive;

    @Schema(description = "能否编辑（仅物流单 C 已创建）")
    private Boolean canEdit;

    @Schema(description = "能否取消（仅物流单 C / T）")
    private Boolean canCancel;

    @Schema(description = "能否删除（仅物流单 C）")
    private Boolean canDelete;

    @Schema(description = "物流单下一站状态：C→T、T→A；其他为空")
    private String nextStatus;

    @Schema(description = "物流单下一站按钮文案：发货 / 确认到达")
    private String nextStatusText;
}
