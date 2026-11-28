package com.figureerp.module.logistics.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 变更明细出参：一条价格的「改前 / 改后」对比。
 * <p>
 * {@code changes} 是后端拼好的中文差异行，如「首重价 12.00 → 15.00」。
 * 让前端拼差异会有个问题：五种动作（新增 / 修改 / 删除 / 启停）该显示哪几行不一样，
 * 逻辑散在页面里很容易和实际落库结果对不上，所以统一在后端算。
 */
@Data
@Schema(description = "变更明细（改前 / 改后）")
public class PriceChangeItemVO {

    private Long id;

    @Schema(description = "目标价格 id，新增时为空")
    private Long priceId;

    @Schema(description = "CREATE / UPDATE / DELETE / STATUS")
    private String action;

    @Schema(description = "动作文案：新增 / 修改 / 删除 / 启停")
    private String actionText;

    @Schema(description = "更贴合场景的动作文案，如「删价」「停用」「启用」")
    private String sceneText;

    private String supplierCode;

    private String supplierName;

    @Schema(description = "出发地文案")
    private String originLabel;

    private String destProvince;

    private String destCity;

    @Schema(description = "目的地文案")
    private String destLabel;

    @Schema(description = "所属运费区域，如「华东」")
    private String zoneLabel;

    /* ---------- 变更后 ---------- */

    private BigDecimal firstWeight;

    private BigDecimal firstPrice;

    private BigDecimal additionalWeight;

    private BigDecimal additionalPrice;

    private Integer estimatedDays;

    private Integer status;

    private String statusText;

    @Schema(description = "变更后计价说明")
    private String priceLabel;

    private String remark;

    /* ---------- 变更前（新增时全为 null） ---------- */

    private BigDecimal beforeFirstWeight;

    private BigDecimal beforeFirstPrice;

    private BigDecimal beforeAdditionalWeight;

    private BigDecimal beforeAdditionalPrice;

    private Integer beforeEstimatedDays;

    private Integer beforeStatus;

    private String beforeStatusText;

    @Schema(description = "变更前计价说明，新增时为 null")
    private String beforePriceLabel;

    private String beforeRemark;

    @Schema(description = "差异行，如 [\"首重价 12.00 → 15.00\", \"时效 2 天 → 3 天\"]")
    private List<String> changes;
}
