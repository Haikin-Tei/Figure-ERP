package com.figureerp.module.order.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 订单新增 / 编辑入参。
 * <p>
 * 状态不在这里传：新建固定「待发货」，之后只能走
 * {@code PUT /api/orders/{id}/status} 的流转接口，
 * 避免「编辑一下备注顺手把状态改成已完成」。
 */
@Data
@Schema(description = "订单保存入参")
public class SalesOrderSaveRequest {

    @Schema(description = "订单号；留空自动生成 SO + yyyyMMdd + 4 位", example = "240715-8899001234")
    @Size(max = 40, message = "订单号最多 40 个字符")
    private String orderNo;

    @Schema(description = "销售渠道编码", example = "PDD")
    @NotBlank(message = "请选择销售渠道")
    private String channel;

    @Schema(description = "客户昵称 / 姓名", example = "小林")
    @Size(max = 50, message = "客户名称最多 50 个字符")
    private String customerName;

    @Schema(description = "客户电话", example = "13800138000")
    @Size(max = 30, message = "客户电话最多 30 个字符")
    private String customerPhone;

    @Schema(description = "大客户 id（key_customer.id），可空；散客下单不填，只有从大客户目录选中时才写，"
            + "用于查「这位客户以前买过什么」", example = "1")
    private Long customerId;

    @Schema(description = "发货仓库 id（warehouse.id，即发货地址）。留空：新增默认取首个「使用中 + 正常仓」（上海库），"
            + "编辑保持原值；退货仓不能作为发货地址", example = "1")
    private Long warehouseId;

    @Schema(description = "收货地址：省 / 直辖市（省市区联动的第一级）", example = "广东省")
    @Size(max = 50, message = "省份最多 50 个字符")
    private String province;

    @Schema(description = "收货地址：市。直辖市这一级是「市辖区」，保存原值、拼接时跳过", example = "深圳市")
    @Size(max = 50, message = "城市最多 50 个字符")
    private String city;

    @Schema(description = "收货地址：区 / 县", example = "南山区")
    @Size(max = 50, message = "区县最多 50 个字符")
    private String district;

    @Schema(description = "收货地址：街道 / 路名 + 门牌号", example = "科技园南路 8 号 3 栋 501")
    @Size(max = 200, message = "门牌号最多 200 个字符")
    private String addressDetail;

    @Schema(description = "完整收货地址。新前端不用传：后端按「省 市 区 门牌号」拼；"
            + "老版本前端 / 接口直传整串地址时才读这个字段", example = "广东省 深圳市 南山区 科技园南路 8 号")
    @Size(max = 500, message = "收货地址最多 500 个字符")
    private String receiverAddress;

    @Schema(description = "下单时间", example = "2026-12-01 10:30:00")
    @NotNull(message = "请选择下单时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime orderTime;

    @Schema(description = "运费（元），不传按 0", example = "12.00")
    @DecimalMin(value = "0.00", message = "运费不能为负数")
    @Digits(integer = 8, fraction = 2, message = "运费最多 8 位整数、2 位小数")
    private BigDecimal freightAmount;

    @Schema(description = "优惠金额（元），不传按 0", example = "20.00")
    @DecimalMin(value = "0.00", message = "优惠金额不能为负数")
    @Digits(integer = 8, fraction = 2, message = "优惠金额最多 8 位整数、2 位小数")
    private BigDecimal discountAmount;

    @Schema(description = "备注")
    @Size(max = 500, message = "备注最多 500 个字符")
    private String remark;

    @Schema(description = "商品明细，至少一行")
    @NotEmpty(message = "请至少添加一款商品")
    @Valid
    private List<SalesOrderItemRequest> items;
}
