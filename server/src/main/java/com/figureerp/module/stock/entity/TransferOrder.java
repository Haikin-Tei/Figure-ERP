package com.figureerp.module.stock.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 转储单（库存管理 → 转储 页面维护的数据）。
 * <p>
 * 一条记录 = 一次库位之间的库存转移，明细在 {@link TransferItem}。
 * 与出入库单的区别：库存总量不变，只是从「源库位」挪到「目标库位」，
 * 所以主表上同时有 from / to 两组库位字段。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("transfer_order")
public class TransferOrder extends BaseEntity {

    /** 转储单号，如 ZZ202611100001；未删除记录中唯一，留空时后端自动生成 */
    private String transferNo;

    /** 源仓库 warehouse.id */
    private Long fromWarehouseId;

    /** 源货架 shelf.id，可空；填写时须与源仓库一致 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long fromShelfId;

    /** 目标仓库 warehouse.id */
    private Long toWarehouseId;

    /** 目标货架 shelf.id，可空；填写时须与目标仓库一致 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long toShelfId;

    /** 状态：C 已转储 / X 已作废，见 TransferStatus */
    private String status;

    /** 明细件数合计（后端重算） */
    private Integer totalQuantity;

    /** 明细成本合计（后端按源库位均价结转） */
    private BigDecimal totalCost;

    /** 转储时间 */
    private LocalDateTime transferTime;

    /** 经办人姓名，新增时默认取当前登录用户 */
    private String operator;

    /** 备注，如破损原因 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;
}
