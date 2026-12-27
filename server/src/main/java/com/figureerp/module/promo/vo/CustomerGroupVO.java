package com.figureerp.module.promo.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 预设客群出参（发券时按客群批量选择）。
 */
@Data
@Schema(description = "预设客群")
public class CustomerGroupVO {

    @Schema(description = "客群编码，如 ALL / HAS_ORDER / RECENT_30 / DORMANT / BIRTHDAY / NO_ORDER")
    private String code;

    @Schema(description = "客群名称")
    private String name;

    @Schema(description = "圈定口径说明")
    private String description;

    @Schema(description = "当前命中客户数（实时计算）")
    private Long customerCount;

    @Schema(description = "示例客户姓名（最多 5 个，供发放前预览）")
    private List<String> sampleNames;
}
