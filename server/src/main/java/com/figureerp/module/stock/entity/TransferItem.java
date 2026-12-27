package com.figureerp.module.stock.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 转储单明细：一行 = 一款手办 + 数量 + 结转单位成本。
 * <p>
 * productName / productCode 同样做快照；unitCost 是「转储那一刻源库位的加权均价」，
 * 由后端算好后写死 —— 作废回退必须按这个金额冲销，不能回头去算当前均价
 * （中间又入过货的话，均价早就变了，算回来会和当初转出去的钱对不上）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("transfer_item")
public class TransferItem extends BaseEntity {

    /** 所属转储单 transfer_order.id */
    private Long transferId;

    /** 手办商品 figure_product.id */
    private Long productId;

    /** 手办名称快照 */
    private String productName;

    /** 货号快照 */
    private String productCode;

    /** 转储数量，必须大于 0 */
    private Integer quantity;

    /** 结转单位成本（源库位加权均价） */
    private BigDecimal unitCost;

    /** 小计成本 = 数量 × 单位成本，后端计算 */
    private BigDecimal amount;

    /** 备注 */
    private String remark;

    /** 排序号 */
    private Integer sortNo;

    /**
     * 源库位「最近入库时间」快照。
     * <p>转储只是库内移库，不产生新的入库：完成时把源库位的时间带到目标库存行，
     * 同时存在明细上，作废回滚重建源行时按它还原，库位明细的「最近入库 / 在库时间」不会消失。</p>
     */
    private LocalDateTime lastInboundTime;
}
