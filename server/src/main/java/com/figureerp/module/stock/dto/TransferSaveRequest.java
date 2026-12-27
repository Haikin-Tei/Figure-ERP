package com.figureerp.module.stock.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 新建转储申请（v2.38 起走审批流）。
 * <p>
 * 保存后落「待审核（W）」，只校验源库位库存并预估成本，不动库存也不写台账；
 * 主管级及以上审核通过 →「转储中（A）」，物流人员或管理员点击「转储完成」才真正扣减源库位、
 * 增加目标库位并生成两条台账。审核驳回 →「已驳回（R）」。
 * <p>
 * 源与目标不能是同一个库位（同仓库 + 同货架会被后端拦下），
 * 源 / 目标货架可空，空表示该仓库下「未指定货架」的那一层库存。
 */
@Data
@Schema(description = "转储单保存参数")
public class TransferSaveRequest {

    @Schema(description = "转储单号，留空自动生成", example = "ZZ202611100001")
    @Size(max = 50, message = "转储单号不能超过 50 个字符")
    private String transferNo;

    @Schema(description = "源仓库 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "请选择源仓库")
    private Long fromWarehouseId;

    @Schema(description = "源货架 ID，可空；须与源仓库一致")
    private Long fromShelfId;

    @Schema(description = "目标仓库 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "请选择目标仓库")
    private Long toWarehouseId;

    @Schema(description = "目标货架 ID，可空；须与目标仓库一致")
    private Long toShelfId;

    @Schema(description = "转储时间（申请时间，ISO-8601），留空取当前时间", example = "2026-11-10T10:30:00")
    private LocalDateTime transferTime;

    @Schema(description = "经办人，留空取当前登录用户姓名")
    @Size(max = 50, message = "经办人不能超过 50 个字符")
    private String operator;

    @Schema(description = "备注，建议写清原因，如「外箱破损转退货库」")
    @Size(max = 500, message = "备注不能超过 500 个字符")
    private String remark;

    @Schema(description = "手办明细，至少一条", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotEmpty(message = "请至少添加一条手办明细")
    @Valid
    private List<TransferItemRequest> items;
}
