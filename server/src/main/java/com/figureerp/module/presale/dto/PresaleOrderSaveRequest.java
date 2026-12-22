package com.figureerp.module.presale.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 新增 / 编辑预售订单入参。
 * <p>
 * 订单总额 = 预售价 × 件数，尾款 = 订单总额 − 定金，均由后端重算（前端传的总额 / 尾款不读）。
 * 定金必须大于 0 且小于订单总额（要付一部分定金、到货后还要付尾款）。
 * 到货说明 {@code arrivalNote} 只是自由文本（可空）——<b>交期不定、不设时效</b>，
 * 这里没有到期时间，也不会按时间做任何自动取消 / 逾期判断。
 * 编辑时忽略 {@code presaleNo}、保留原单号。
 */
@Data
@Schema(description = "预售订单保存参数")
public class PresaleOrderSaveRequest {

    @Schema(description = "预售单号；新增留空自动生成 PS+yyyyMMdd+4 位，编辑忽略", example = "")
    @Size(max = 40, message = "预售单号最多 40 个字符")
    private String presaleNo;

    @Schema(description = "预售下单时间", requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-12-20 18:00:00")
    @NotNull(message = "请选择预售下单时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime presaleTime;

    @Schema(description = "关联手办商品 ID，可空", example = "1")
    private Long productId;

    @Schema(description = "预售商品名称快照", requiredMode = Schema.RequiredMode.REQUIRED,
            example = "初音未来 2027 春季交响乐 1/7 手办")
    @NotBlank(message = "请填写预售商品名称")
    @Size(max = 200, message = "预售商品名称最多 200 个字符")
    private String productName;

    @Schema(description = "SKU / 货号快照，可空", example = "FP000001")
    @Size(max = 50, message = "SKU 最多 50 个字符")
    private String productCode;

    @Schema(description = "件数", requiredMode = Schema.RequiredMode.REQUIRED, example = "1")
    @NotNull(message = "请填写件数")
    @Min(value = 1, message = "件数至少为 1")
    private Integer quantity;

    @Schema(description = "预售价（单价，元）", requiredMode = Schema.RequiredMode.REQUIRED, example = "1099.00")
    @NotNull(message = "请填写预售价")
    @DecimalMin(value = "0.01", message = "预售价必须大于 0")
    @Digits(integer = 10, fraction = 2, message = "预售价最多 10 位整数、2 位小数")
    private BigDecimal unitPrice;

    @Schema(description = "定金（元）；必须大于 0 且小于订单总额（总额 = 预售价 × 件数，后端重算）",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "300.00")
    @NotNull(message = "请填写定金")
    @DecimalMin(value = "0.01", message = "定金必须大于 0")
    @Digits(integer = 10, fraction = 2, message = "定金最多 10 位整数、2 位小数")
    private BigDecimal depositAmount;

    @Schema(description = "到货说明（自由文本，可空；交期不定，不设时效、不作逾期判断）",
            example = "预计 2027 年 3 月到货，以实际到货为准")
    @Size(max = 200, message = "到货说明最多 200 个字符")
    private String arrivalNote;

    @Schema(description = "关联大客户 id（key_customer.id），可空；散客不填", example = "1")
    private Long customerId;

    @Schema(description = "客户姓名 / 昵称；不填但选了关联大客户时用档案姓名补齐", example = "沈亦舟")
    @Size(max = 80, message = "客户姓名最多 80 个字符")
    private String customerName;

    @Schema(description = "客户电话", example = "13800138001")
    @Size(max = 30, message = "客户电话最多 30 个字符")
    @Pattern(regexp = "^$|^[0-9+\\-\\s]{6,30}$", message = "客户电话格式不正确（只接受数字、空格、+ 和 -）")
    private String customerPhone;

    @Schema(description = "发货仓库 id（warehouse.id，即发货地址）。留空：新增默认取首个「使用中 + 正常仓」，编辑保持原值", example = "1")
    private Long warehouseId;

    @Schema(description = "收货地址：省 / 直辖市", example = "上海市")
    @Size(max = 50, message = "省份最多 50 个字符")
    private String province;

    @Schema(description = "收货地址：市", example = "上海市")
    @Size(max = 50, message = "城市最多 50 个字符")
    private String city;

    @Schema(description = "收货地址：区 / 县", example = "浦东新区")
    @Size(max = 50, message = "区县最多 50 个字符")
    private String district;

    @Schema(description = "收货地址：街道 / 路名 + 门牌号", example = "张江路 88 号")
    @Size(max = 200, message = "门牌号最多 200 个字符")
    private String addressDetail;

    @Schema(description = "完整收货地址，可不传：后端按三段 + 门牌号重新拼", example = "上海市 浦东新区 张江路 88 号")
    @Size(max = 500, message = "收货地址最多 500 个字符")
    private String receiverAddress;

    @Schema(description = "备注", example = "客户已加微信，到货后通知补尾款")
    @Size(max = 500, message = "备注最多 500 个字符")
    private String remark;
}
