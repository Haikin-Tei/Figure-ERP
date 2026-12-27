package com.figureerp.module.recycle.dto;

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

/**
 * 新增 / 编辑回收单入参。
 * <p>
 * 建单时只需要客户姓名 + 回收商品名称 + 件数，其余（电话、成色、期望价、初估报价、
 * 寄回物流）都可以后补 —— 很多客户先在微信上问一句「这个收不收」，销售先建单占位，
 * 等对方寄出后再补快递单号。所以这里不把次要字段设成必填。
 * <p>
 * 编辑时传空表示清空该可选项；{@code recycleNo} 仅在新增时生效（传入则校验唯一），
 * 编辑时忽略、保留原单号。
 */
@Data
@Schema(description = "回收单保存参数")
public class RecycleOrderSaveRequest {

    @Schema(description = "回收单号；新增留空自动生成 RC+yyyyMMdd+4 位，编辑忽略", example = "")
    @Size(max = 40, message = "回收单号最多 40 个字符")
    private String recycleNo;

    @Schema(description = "展示图片 URL（单张，可空；/api/product/upload 返回的 /uploads/... 或外链），传空清空",
            example = "/uploads/products/43b0f93b-38d8-438e-958c-94d12b66e3c1.jpg")
    @Size(max = 500, message = "展示图片地址最多 500 个字符")
    private String imageUrl;

    @Schema(description = "关联大客户 id（key_customer.id），可空；散客不填", example = "1")
    private Long customerId;

    @Schema(description = "客户姓名 / 称呼", requiredMode = Schema.RequiredMode.REQUIRED, example = "沈亦舟")
    @NotBlank(message = "客户姓名不能为空")
    @Size(max = 80, message = "客户姓名最多 80 个字符")
    private String customerName;

    @Schema(description = "客户电话", example = "13800138001")
    @Size(max = 30, message = "客户电话最多 30 个字符")
    @Pattern(regexp = "^$|^[0-9+\\-\\s]{6,30}$", message = "客户电话格式不正确（只接受数字、空格、+ 和 -）")
    private String customerPhone;

    @Schema(description = "回收商品名称 / 描述", requiredMode = Schema.RequiredMode.REQUIRED,
            example = "初音未来 1/7 手办 日版初版")
    @NotBlank(message = "回收商品名称不能为空")
    @Size(max = 200, message = "回收商品名称最多 200 个字符")
    private String itemName;

    @Schema(description = "成色：MISB 全新未拆 / OPENED 已拆未摆 / DISPLAYED 已摆无盒 / DAMAGED 有损缺件，可空",
            example = "MISB")
    @Size(max = 20, message = "成色编码最多 20 个字符")
    private String itemCondition;

    @Schema(description = "回收件数", requiredMode = Schema.RequiredMode.REQUIRED, example = "1")
    @NotNull(message = "请填写回收件数")
    @Min(value = 1, message = "回收件数至少为 1")
    private Integer quantity;

    @Schema(description = "客户期望价（元），可空", example = "680.00")
    @DecimalMin(value = "0.00", message = "客户期望价不能为负数")
    @Digits(integer = 10, fraction = 2, message = "客户期望价最多 10 位整数、2 位小数")
    private BigDecimal expectedAmount;

    @Schema(description = "我方初估报价（元），可空", example = "600.00")
    @DecimalMin(value = "0.00", message = "我方初估报价不能为负数")
    @Digits(integer = 10, fraction = 2, message = "我方初估报价最多 10 位整数、2 位小数")
    private BigDecimal offerAmount;

    @Schema(description = "客户寄回快递公司，可空", example = "顺丰速运")
    @Size(max = 50, message = "快递公司最多 50 个字符")
    private String expressCompany;

    @Schema(description = "客户寄回快递单号，可空", example = "SF1234567890")
    @Size(max = 60, message = "快递单号最多 60 个字符")
    private String trackingNo;

    @Schema(description = "备注", example = "客户说盒角有磕碰，已拍图确认")
    @Size(max = 500, message = "备注最多 500 个字符")
    private String remark;
}
