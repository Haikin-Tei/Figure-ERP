package com.figureerp.module.stock.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 新增 / 编辑出入库单。
 * <p>
 * direction 决定这张单是入库还是出库（留空按入库处理）：
 * <ul>
 *   <li>入库：状态为待入库，要再点「确认入库」才动库存；</li>
 *   <li>出库：保存即扣库存，没有草稿态；明细单价由后端按源库位均价带入，不取前端传值。</li>
 * </ul>
 * inboundNo 留空时后端自动生成（入库 RK、出库 CK + yyyyMMdd + 4 位序号），手填则校验未删除记录内唯一。
 * inboundTime 留空时取当前时间。明细至少一条，数量与金额合计由后端按明细重算。
 */
@Data
@Schema(description = "出入库单保存参数")
public class InboundSaveRequest {

    @Schema(description = "单号，留空自动生成", example = "RK202611070001")
    @Size(max = 50, message = "单号不能超过 50 个字符")
    private String inboundNo;

    @Schema(description = "方向：IN 入库 / OUT 出库，留空按 IN 处理")
    @Pattern(regexp = "^$|^(IN|OUT)$", message = "方向只能是 IN 或 OUT")
    private String direction;

    @Schema(description = "类型：入库 P/R/T/O，出库 S/D/U/A（按方向校验，见 Service）")
    @Pattern(regexp = "^[A-Z]$", message = "类型必须是单个大写字母")
    private String inboundType;

    @Schema(description = "仓库 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "请选择仓库")
    private Long warehouseId;

    @Schema(description = "表头货架 ID，可空。整单同货架时的快捷写法：明细没传 shelfId 就回退到这里；"
            + "明细各自带 shelfId 时以明细为准。为空表示未分配货架那一层")
    private Long shelfId;

    @Schema(description = "供应商 ID，从供应商目录选择；传了则以目录里的名称为准，覆盖 supplier 文本")
    private Long supplierId;

    @Schema(description = "供应商 / 来源单位名称（仅入库使用）；不传 supplierId 时直接存该文本")
    @Size(max = 100, message = "供应商不能超过 100 个字符")
    private String supplier;

    @Schema(description = "业务时间，ISO-8601，留空取当前时间", example = "2026-11-07T10:30:00")
    private LocalDateTime inboundTime;

    @Schema(description = "经办人，留空取当前登录用户姓名")
    @Size(max = 50, message = "经办人不能超过 50 个字符")
    private String operator;

    @Schema(description = "备注")
    @Size(max = 500, message = "备注不能超过 500 个字符")
    private String remark;

    @Schema(description = "手办明细，至少一条", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotEmpty(message = "请至少添加一条手办明细")
    @Valid
    private List<InboundItemRequest> items;
}
