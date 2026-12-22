package com.figureerp.module.prepaid.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/** 模板被售卡订单引用的数量（批量统计用，避免列表 N+1 查询）。 */
@Data
@Schema(description = "模板引用统计")
public class PrepaidTemplateUsedVO {

    @Schema(description = "模板 id")
    private Long templateId;

    @Schema(description = "未删除售卡订单数")
    private Long usedCount;
}
