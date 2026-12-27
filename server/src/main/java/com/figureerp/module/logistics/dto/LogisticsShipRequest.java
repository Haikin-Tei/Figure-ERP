package com.figureerp.module.logistics.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 销售订单发货物流参数（物流单列表 → 销售待发货行 → 「发货物流」）。
 * <p>
 * 和手工「新增物流单」的区别：这里不传商品明细 —— 明细由后端按销售订单明细快照生成，
 * 防止前端少传 / 漏传导致物流单和订单对不上。收货地址 / 收件人允许微调（客户临时改地址），
 * 不传时按销售订单上的内容兜底由前端预填。
 */
@Data
@Schema(description = "销售订单发货物流参数")
public class LogisticsShipRequest {

    @Schema(description = "销售订单 id", requiredMode = Schema.RequiredMode.REQUIRED, example = "12")
    @NotNull(message = "请选择要发货的销售订单")
    private Long orderId;

    @Schema(description = "物流供应商编码，留空表示暂未确定")
    @Pattern(regexp = "^$|^[A-Z]{2,5}$", message = "物流供应商编码格式不正确")
    private String supplierCode;

    @Schema(description = "快递运单号，可空（下单时可能还没出号）")
    @Size(max = 50, message = "运单号不能超过 50 个字符")
    private String waybillNo;

    @Schema(description = "发货地-省，留空按上海市")
    @Size(max = 30, message = "发货省份不能超过 30 个字符")
    private String originProvince;

    @Schema(description = "发货地-市，留空与省份相同")
    @Size(max = 30, message = "发货城市不能超过 30 个字符")
    private String originCity;

    @Schema(description = "发货地-区/县")
    @Size(max = 30, message = "发货区县不能超过 30 个字符")
    private String originDistrict;

    @Schema(description = "收货地-省", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "请选择收货省份")
    @Size(max = 30, message = "收货省份不能超过 30 个字符")
    private String destProvince;

    @Schema(description = "收货地-市")
    @Size(max = 30, message = "收货城市不能超过 30 个字符")
    private String destCity;

    @Schema(description = "收货地-区/县")
    @Size(max = 30, message = "收货区县不能超过 30 个字符")
    private String destDistrict;

    @Schema(description = "详细收货地址（街道、门牌）")
    @Size(max = 255, message = "详细地址不能超过 255 个字符")
    private String destAddress;

    @Schema(description = "收件人姓名")
    @Size(max = 50, message = "收件人姓名不能超过 50 个字符")
    private String receiverName;

    @Schema(description = "收件人电话")
    @Size(max = 30, message = "收件人电话不能超过 30 个字符")
    private String receiverPhone;

    @Schema(description = "运费（元），可空")
    @DecimalMin(value = "0", message = "运费不能为负数")
    @Digits(integer = 8, fraction = 2, message = "运费最多 8 位整数、2 位小数")
    private BigDecimal freightAmount;

    @Schema(description = "备注")
    @Size(max = 500, message = "备注不能超过 500 个字符")
    private String remark;

    /** 转成现有物流单表头入参，复用 LogisticsOrderService#applyHeader 的校验与默认值 */
    public LogisticsOrderSaveRequest toHeaderRequest() {
        LogisticsOrderSaveRequest req = new LogisticsOrderSaveRequest();
        req.setSupplierCode(supplierCode);
        req.setWaybillNo(waybillNo);
        req.setOriginProvince(originProvince);
        req.setOriginCity(originCity);
        req.setOriginDistrict(originDistrict);
        req.setDestProvince(destProvince);
        req.setDestCity(destCity);
        req.setDestDistrict(destDistrict);
        req.setDestAddress(destAddress);
        req.setReceiverName(receiverName);
        req.setReceiverPhone(receiverPhone);
        req.setFreightAmount(freightAmount);
        req.setRemark(remark);
        return req;
    }
}
