package com.figureerp.module.auction.dto;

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
import java.util.List;

/**
 * 新增 / 编辑拍卖订单入参。
 * <p>
 * 一件拍品一条记录：拍品名称必填；拍品类型默认二手（{@code secondHand = true}），
 * 产品状态 {@code productStatuses} 可多选（MISB / OPENED / DISPLAYED / DAMAGED），
 * 二手 / 全新均可选、可空；{@code imageUrl} 为拍品展示图片（单张，可空）。
 * 一口价 {@code price > 0}、件数 {@code >= 1}，成交金额由后端按 {@code price × quantity} 重算。
 * 买家姓名可由关联大客户带出（两者至少填一个）；编辑时忽略 {@code auctionNo}、保留原单号。
 */
@Data
@Schema(description = "拍卖订单保存参数")
public class AuctionOrderSaveRequest {

    @Schema(description = "拍卖单号；新增留空自动生成 AU+yyyyMMdd+4 位，编辑忽略", example = "")
    @Size(max = 40, message = "拍卖单号最多 40 个字符")
    private String auctionNo;

    @Schema(description = "拍品展示图片 URL（单张；上传接口返回的 /uploads/... 或外链），可空", example = "/uploads/products/xxx.jpg")
    @Size(max = 500, message = "展示图片地址最多 500 个字符")
    private String imageUrl;

    @Schema(description = "直播场次 / 直播间名称，可空", example = "抖音直播 · 12月20日晚场")
    @Size(max = 100, message = "直播场次最多 100 个字符")
    private String auctionSession;

    @Schema(description = "拍卖成交时间", requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-12-20 20:30:00")
    @NotNull(message = "请选择拍卖成交时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime auctionTime;

    @Schema(description = "关联手办商品 ID，可空（二手 / 未建档拍品）", example = "1")
    private Long productId;

    @Schema(description = "拍品名称快照", requiredMode = Schema.RequiredMode.REQUIRED, example = "初音未来 雪未来 1/7 手办")
    @NotBlank(message = "请填写拍品名称")
    @Size(max = 200, message = "拍品名称最多 200 个字符")
    private String productName;

    @Schema(description = "SKU / 货号快照，可空", example = "FP000001")
    @Size(max = 50, message = "SKU 最多 50 个字符")
    private String productCode;

    @Schema(description = "是否二手：true 二手（默认）/ false 全新；传 null 按二手处理", example = "true")
    private Boolean secondHand;

    @Schema(description = "产品状态（多选，可空）：MISB 全新未拆 / OPENED 已拆未摆 / DISPLAYED 已摆无盒 / DAMAGED 有损缺件；二手 / 全新均可选",
            example = "[\"OPENED\", \"DAMAGED\"]")
    @Size(max = 10, message = "产品状态最多选择 10 项")
    private List<String> productStatuses;

    @Schema(description = "一口价（成交单价，元）", requiredMode = Schema.RequiredMode.REQUIRED, example = "680.00")
    @NotNull(message = "请填写一口价")
    @DecimalMin(value = "0.01", message = "一口价必须大于 0")
    @Digits(integer = 10, fraction = 2, message = "一口价最多 10 位整数、2 位小数")
    private BigDecimal price;

    @Schema(description = "件数", requiredMode = Schema.RequiredMode.REQUIRED, example = "1")
    @NotNull(message = "请填写件数")
    @Min(value = 1, message = "件数至少为 1")
    private Integer quantity;

    @Schema(description = "关联大客户 id（key_customer.id），可空；散客不填", example = "1")
    private Long customerId;

    @Schema(description = "买家昵称 / 姓名；不填但选了关联大客户时用档案姓名补齐", example = "沈亦舟")
    @Size(max = 80, message = "客户姓名最多 80 个字符")
    private String customerName;

    @Schema(description = "买家电话", example = "13800138001")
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

    @Schema(description = "备注", example = "盒说齐，直播间已展示瑕疵")
    @Size(max = 500, message = "备注最多 500 个字符")
    private String remark;
}
