package com.figureerp.module.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 销售订单明细（一行 = 一款手办 + 单价 + 件数）。
 * <p>
 * product_id 可空：渠道订单里常有「档案里还没建」的新品或同人周边，
 * 强制关联商品目录会导致录单卡住。能关联就关联（方便以后统计出货量），
 * 关联不上就只留名称快照，历史订单永远显示下单时的名字。
 * <p>
 * product_name / product_code / unit_price 都是下单时快照，
 * 商品后来改名改价不影响历史单据。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sales_order_item")
public class SalesOrderItem extends BaseEntity {

    /** 所属订单，sales_order.id */
    private Long orderId;

    /** 手办商品，figure_product.id；可空，渠道独有款没建档时为 null */
    private Long productId;

    /** 商品名称快照 */
    private String productName;

    /** SKU / 货号快照 */
    private String productCode;

    /** 成交单价（元） */
    private BigDecimal unitPrice;

    /**
     * 下单时商品建议零售价快照（元），可空。
     * <p>
     * 后端保存时按 product_id 回查商品档案写入；成交单价低于它即触发订单审批。
     * 未关联商品或商品未设零售价时为 null（不参与低价判定）。
     */
    private BigDecimal retailPrice;

    /** 件数，必须大于 0 */
    private Integer quantity;

    /** 小计（元）= 单价 × 件数，后端重算 */
    private BigDecimal amount;

    /** 备注 */
    private String remark;

    /** 排序号 */
    private Integer sortNo;
}
