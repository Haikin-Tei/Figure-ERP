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
 * 出入库单（库存管理 → 出入库记录 页面维护的数据）。
 * <p>
 * 一条记录 = 一次入库或出库业务，手办明细在 {@link InboundItem}（inbound_item 表）。
 * 表名沿用 inbound_order（历史原因），方向由 {@code direction} 区分：
 * 入库有草稿态（D → C），出库保存即生效（直接 C），两者作废都是 X。
 * <p>
 * 主表上的 totalQuantity / totalAmount 是明细的合计，由服务层按明细重算后写入，
 * 不接受前端传值，避免列表上的数字和明细对不上。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inbound_order")
public class InboundOrder extends BaseEntity {

    /** 单号：入库 RK…/ 出库 CK…；未删除记录中唯一，留空时后端自动生成 */
    private String inboundNo;

    /** 方向：IN 入库 / OUT 出库，见 StockDirection */
    private String direction;

    /** 类型：入库 P/R/T/O，出库 S/D/U/A，见 InboundType 与 OutboundType */
    private String inboundType;

    /** 入库仓库 warehouse.id */
    private Long warehouseId;

    // 下面几个字段可空，编辑时用户可能把它们清空，
    // MyBatis-Plus 默认忽略 null（NOT_NULL 策略），这里改成 ALWAYS，null 才会真正写回库里
    /** 入库货架 shelf.id，可空；填写时须与 warehouseId 同仓库 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long shelfId;

    /** 供应商名称快照（取供应商目录 supplier.name）；也可直接填自由文本，兼容历史单 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String supplier;

    /**
     * 供应商目录 supplier.id，可空。
     * <p>为空表示历史单据只有自由文本名称，或录入时没从目录里选。
     */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long supplierId;

    /** 状态：D 待入库 / C 已入库 / X 已作废，见 InboundStatus */
    private String status;

    /** 明细数量合计（后端重算） */
    private Integer totalQuantity;

    /** 明细金额合计（后端重算） */
    private BigDecimal totalAmount;

    /** 入库时间 */
    private LocalDateTime inboundTime;

    /** 经办人姓名，新增时默认取当前登录用户 */
    private String operator;

    /**
     * 来源转储单 transfer_order.id。
     * <p>转储确认时会自动生成「转储出 / 转储入」两条记录，这两条的该字段有值，
     * 页面据此禁止单独编辑 / 作废（要作废请去转储页操作整张单）。
     */
    private Long transferId;

    /** 备注 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;
}
