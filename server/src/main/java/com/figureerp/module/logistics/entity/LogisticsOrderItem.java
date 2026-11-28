package com.figureerp.module.logistics.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 物流单明细：一行 = 一款手办 + 件数。
 * <p>
 * product_name / product_code / unit_weight 是下单时的快照：
 * 商品后来改名或删除，历史物流单仍显示当时的名称和重量。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("logistics_order_item")
public class LogisticsOrderItem extends BaseEntity {

    /** 所属物流单，logistics_order.id */
    private Long logisticsId;

    /** 手办商品，figure_product.id */
    private Long productId;

    /** 手办名称快照 */
    private String productName;

    /** 货号快照 */
    private String productCode;

    /** 件数，必须大于 0 */
    private Integer quantity;

    /** 单件带盒重量（g）快照 */
    private Integer unitWeight;

    /** 备注 */
    private String remark;

    /** 排序号 */
    private Integer sortNo;
}
