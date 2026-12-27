package com.figureerp.module.stock.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 转储单出参（列表 / 详情共用）。
 * <p>
 * 列表只带汇总（itemCount / productSummary / totalQuantity / totalCost），
 * 详情才带 {@code items}。
 */
@Data
@Schema(description = "转储单")
public class TransferOrderVO {

    private Long id;

    @Schema(description = "转储单号，如 ZZ202611100001")
    private String transferNo;

    @Schema(description = "源仓库 ID")
    private Long fromWarehouseId;

    @Schema(description = "源仓库名称")
    private String fromWarehouseName;

    @Schema(description = "源仓库代码")
    private String fromWarehouseCode;

    @Schema(description = "源货架 ID")
    private Long fromShelfId;

    @Schema(description = "源货架编号")
    private String fromShelfCode;

    @Schema(description = "目标仓库 ID")
    private Long toWarehouseId;

    @Schema(description = "目标仓库名称")
    private String toWarehouseName;

    @Schema(description = "目标仓库代码")
    private String toWarehouseCode;

    @Schema(description = "目标货架 ID")
    private Long toShelfId;

    @Schema(description = "目标货架编号")
    private String toShelfCode;

    @Schema(description = "状态：W 待审核 / A 转储中 / C 已转储 / R 已驳回 / X 已作废")
    private String status;

    @Schema(description = "状态文案")
    private String statusText;

    @Schema(description = "明细件数合计")
    private Integer totalQuantity;

    @Schema(description = "明细成本合计（按源库位均价结转；完成前为预估，完成后为实际）")
    private BigDecimal totalCost;

    @Schema(description = "明细行数（几款手办）")
    private Integer itemCount;

    @Schema(description = "手办摘要，如「初音未来 雪未来 等 3 款」")
    private String productSummary;

    @Schema(description = "转储时间（申请时填写）")
    private LocalDateTime transferTime;

    @Schema(description = "经办人")
    private String operator;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "审核人 ID，未审核为空")
    private Long approveUserId;

    @Schema(description = "审核人姓名，未审核为空")
    private String approveUserName;

    @Schema(description = "审核时间，未审核为空")
    private LocalDateTime approveTime;

    @Schema(description = "审核意见 / 驳回原因，可空")
    private String approveRemark;

    @Schema(description = "转储完成操作人 ID，未完成或非新流程完成时为空")
    private Long completeUserId;

    @Schema(description = "转储完成操作人姓名")
    private String completeUserName;

    @Schema(description = "转储完成时间（此时才真正变动库存）")
    private LocalDateTime completeTime;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @Schema(description = "手办明细，仅详情接口返回")
    private List<TransferItemVO> items;
}
