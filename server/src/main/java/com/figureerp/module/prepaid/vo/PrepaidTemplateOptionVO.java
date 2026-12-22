package com.figureerp.module.prepaid.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 储值卡模板下拉选项（售卡表单 / 购买记录筛选共用）。
 * <p>
 * 售卡表单只拉启用中的（{@code includeDisabled=false}），筛选下拉传
 * {@code includeDisabled=true} 以覆盖已停用的历史模板。
 */
@Data
@Schema(description = "储值卡模板下拉选项")
public class PrepaidTemplateOptionVO {

    @Schema(description = "模板 id")
    private Long id;

    @Schema(description = "模板名称")
    private String name;

    @Schema(description = "充值金额（客户实付，元）")
    private BigDecimal payAmount;

    @Schema(description = "赠送金额（元）")
    private BigDecimal bonusAmount;

    @Schema(description = "到账金额（= 充值 + 赠送，元）")
    private BigDecimal totalAmount;

    @Schema(description = "有效期（月）；null = 长期有效")
    private Integer validityMonths;

    @Schema(description = "有效期文案")
    private String validityText;

    @Schema(description = "是否长期有效")
    private Boolean longTerm;

    @Schema(description = "一次延期可延长月数；0 = 不支持延期")
    private Integer extendMonths;

    @Schema(description = "是否支持一次延期")
    private Boolean extendable;
}
