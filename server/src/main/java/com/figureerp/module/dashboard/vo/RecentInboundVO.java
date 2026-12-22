package com.figureerp.module.dashboard.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 最新入库记录（数据概览底部表格的一行）。
 * <p>
 * 只取入库方向（IN）且已入库（C）的单，按入库时间倒序；商品摘要与入库记录列表同口径
 * （第一款名称，多款时追加「等 N 款」）。
 */
@Data
@Schema(description = "最新入库记录")
public class RecentInboundVO {

    @Schema(description = "入库单 ID")
    private Long id;

    @Schema(description = "入库单号", example = "RK202611210001")
    private String inboundNo;

    @Schema(description = "入库类型：P 采购 / R 退货 / T 调拨 / O 其他")
    private String inboundType;

    @Schema(description = "入库类型文案")
    private String inboundTypeText;

    @Schema(description = "仓库名称")
    private String warehouseName;

    @Schema(description = "入库件数合计")
    private Integer totalQuantity;

    @Schema(description = "入库金额合计（元）")
    private BigDecimal totalAmount;

    @Schema(description = "明细款数")
    private Integer itemCount;

    @Schema(description = "商品摘要，如「初音未来 胡桃夹子 景品手办 等 2 款」")
    private String productSummary;

    @Schema(description = "入库时间")
    private LocalDateTime inboundTime;

    @Schema(description = "经办人")
    private String operator;
}
