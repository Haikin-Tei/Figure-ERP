package com.figureerp.module.logistics.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 新增 / 编辑物流单。
 * <p>
 * orderNo 留空时后端自动生成（LO + yyyyMMdd + 4 位序号），手填则校验未删除记录内唯一。
 * 件数与重量合计由后端按明细重算，不接受前端传值。
 * 单号、状态、发货/到达时间都不在这里改：状态走独立的状态流转接口，避免编辑时顺手把状态改乱。
 */
@Data
@Schema(description = "物流单保存参数")
public class LogisticsOrderSaveRequest {

    @Schema(description = "物流单号，留空自动生成", example = "LO202611160001")
    @Size(max = 30, message = "单号不能超过 30 个字符")
    private String orderNo;

    @Schema(description = "物流供应商编码，见供应商枚举；留空表示暂未确定")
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

    @Schema(description = "经办人，留空取当前登录用户姓名")
    @Size(max = 50, message = "经办人不能超过 50 个字符")
    private String operator;

    @Schema(description = "备注")
    @Size(max = 500, message = "备注不能超过 500 个字符")
    private String remark;

    @Schema(description = "手办明细，至少一条", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotEmpty(message = "请至少添加一条手办明细")
    @Valid
    private List<LogisticsOrderItemRequest> items;
}
