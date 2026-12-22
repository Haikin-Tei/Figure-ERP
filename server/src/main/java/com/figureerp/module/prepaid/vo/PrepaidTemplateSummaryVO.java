package com.figureerp.module.prepaid.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/** 储值卡模板顶部统计。 */
@Data
@Schema(description = "储值卡模板统计")
public class PrepaidTemplateSummaryVO {

    @Schema(description = "模板总数")
    private Long total;

    @Schema(description = "启用中模板数")
    private Long enabled;

    @Schema(description = "已停用模板数")
    private Long disabled;

    @Schema(description = "长期有效模板数（含停用）")
    private Long longTerm;
}
