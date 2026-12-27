package com.figureerp.module.product.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 新增 / 编辑手办商品。
 * <p>
 * 关键约束：带盒重量必须为正；商品图片必须 3~4 张（容量要求）。
 */
@Data
@Schema(description = "手办商品保存参数")
public class FigureProductSaveRequest {

    @Schema(description = "商品名称（手办全称）", example = "初音未来 雪未来 1/7 手办", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "请填写商品名称")
    private String name;

    @Schema(description = "SKU 编码，系统内唯一；留空时由系统自动生成（FP000001 起）", example = "FP000001")
    private String code;

    @Schema(description = "品类条形码（EAN-13 / UPC-A），可空；同类商品可共用，不做唯一校验", example = "4573346123456")
    @Size(max = 50, message = "条形码不能超过 50 个字符")
    private String barcode;

    @Schema(description = "厂商 ID（来自厂商目录下拉），传了则以厂商名称为品牌")
    private Long manufacturerId;

    @Schema(description = "品牌名称；未传 manufacturerId 时按自由文本保存（兼容老数据）", example = "Good Smile Company")
    private String brand;

    @Schema(description = "系列", example = "Scale")
    private String series;

    @Schema(description = "角色名", example = "初音未来")
    private String characterName;

    @Schema(description = "ACG 作品 ID（来自「作品目录及维护」下拉），传 null 表示不关联作品", example = "1")
    private Long workId;

    @Schema(description = "材质，如 PVC/ABS", example = "PVC/ABS")
    private String material;

    @Schema(description = "长（cm）", example = "28.5")
    private BigDecimal lengthCm;

    @Schema(description = "宽（cm）", example = "18.0")
    private BigDecimal widthCm;

    @Schema(description = "高（cm）", example = "30.0")
    private BigDecimal heightCm;

    @Schema(description = "带盒重量（g），含包装盒", example = "1200", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "请填写带盒重量")
    @Positive(message = "带盒重量必须大于 0")
    private Integer weightWithBox;

    @Schema(description = "商品图片 URL 列表，3~4 张", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotEmpty(message = "请至少上传 3 张商品图片")
    @Size(min = 3, max = 4, message = "商品图片需 3~4 张")
    private List<String> images;

    @Schema(description = "状态：1 启用，0 停用", example = "1")
    private Integer status = 1;

    @Schema(description = "建议零售价（元），可空；录单选择该商品时带出为单价，成交单价低于它需审批",
            example = "899.00")
    @DecimalMin(value = "0.00", message = "建议零售价不能为负数")
    @Digits(integer = 8, fraction = 2, message = "建议零售价最多 8 位整数、2 位小数")
    private BigDecimal retailPrice;

    @Schema(description = "备注")
    private String remark;
}
