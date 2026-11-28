package com.figureerp.module.stock.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 出入库单出参（列表 / 详情共用）。
 * <p>
 * 列表场景只填主表 + 汇总字段（itemCount / productSummary），{@code items} 为空；
 * 详情接口才会带完整明细，避免列表接口一次拉回几百行明细。
 * 仓库、货架的名称由后端按 id 关联查出，前端不用再查一遍。
 * direction 区分入库 / 出库；transferId 有值时说明这条是转储自动生成的只读记录。
 */
@Data
@Schema(description = "出入库单")
public class InboundOrderVO {

    private Long id;

    @Schema(description = "单号，入库 RK…/ 出库 CK…", example = "RK202611070001")
    private String inboundNo;

    @Schema(description = "方向：IN 入库 / OUT 出库")
    private String direction;

    @Schema(description = "方向文案：入库 / 出库")
    private String directionText;

    @Schema(description = "类型：入库 P/R/T/O，出库 S/D/U/A")
    private String inboundType;

    @Schema(description = "类型文案，如「采购入库」「报损出库」")
    private String inboundTypeText;

    @Schema(description = "仓库 ID")
    private Long warehouseId;

    @Schema(description = "仓库代码")
    private String warehouseCode;

    @Schema(description = "仓库名称")
    private String warehouseName;

    @Schema(description = "货架 ID：整单只涉及一个货架时才有值，多货架为 null（看明细的 shelfId）")
    private Long shelfId;

    @Schema(description = "货架编号：单货架给编号，多货架给「01-3 等 2 个货架」")
    private String shelfCode;

    @Schema(description = "本单涉及的货架数量（明细里不同货架的个数）")
    private Integer shelfCount;

    @Schema(description = "供应商名称快照（取供应商目录当前名称）")
    private String supplier;

    @Schema(description = "供应商目录 ID，为空表示历史自由文本或未关联")
    private Long supplierId;

    @Schema(description = "状态：D 待入库 / C 已入库或已出库 / X 已作废")
    private String status;

    @Schema(description = "状态文案，按方向取「已入库」或「已出库」")
    private String statusText;

    @Schema(description = "明细数量合计")
    private Integer totalQuantity;

    @Schema(description = "明细金额合计")
    private BigDecimal totalAmount;

    @Schema(description = "明细行数（几款手办）")
    private Integer itemCount;

    @Schema(description = "手办摘要，如「初音未来 雪未来 等 3 款」")
    private String productSummary;

    @Schema(description = "入库时间")
    private LocalDateTime inboundTime;

    @Schema(description = "经办人")
    private String operator;

    @Schema(description = "来源转储单 ID，有值表示这条是转储自动生成的只读记录")
    private Long transferId;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @Schema(description = "手办明细，仅详情接口返回")
    private List<InboundItemVO> items;
}
