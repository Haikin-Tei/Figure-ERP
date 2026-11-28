package com.figureerp.module.stock.converter;

import com.figureerp.module.stock.entity.InboundItem;
import com.figureerp.module.stock.entity.InboundOrder;
import com.figureerp.module.stock.entity.Shelf;
import com.figureerp.module.stock.entity.Warehouse;
import com.figureerp.module.stock.vo.InboundItemVO;
import com.figureerp.module.stock.vo.InboundOrderVO;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 出入库单实体 → 出参。
 * <p>
 * 仓库 / 货架的名称与明细由调用方批量查好传进来（列表场景一次查一页，避免逐行查库）。
 * 关联对象为 null 说明主数据已被删，此时只留 id，前端展示「-」。
 * 类型与状态的文案都要看 direction：同一个 C，入库叫「已入库」，出库叫「已出库」。
 * <p>
 * 货架以<b>明细</b>为准：一张单允许明细分布在不同货架（同一款手办也可能拆成两行），
 * 所以主表 shelf_id 只在单货架时有值；多货架时 shelfCode 输出「01-3 等 2 个货架」，
 * 明细为空（理论上只有异常数据）才回退主表的冗余快照。
 */
public final class InboundConverter {

    private InboundConverter() {
    }

    /**
     * @param shelves   涉及到的货架，key = shelf.id；调用方一次批量查好
     * @param withItems 是否带上明细。列表接口传 false 只给汇总，详情接口传 true
     */
    public static InboundOrderVO toVO(InboundOrder o, Warehouse warehouse, Map<Long, Shelf> shelves,
                                      List<InboundItem> items, boolean withItems) {
        InboundOrderVO vo = new InboundOrderVO();
        vo.setId(o.getId());
        vo.setInboundNo(o.getInboundNo());
        vo.setDirection(o.getDirection());
        vo.setDirectionText(StockDirection.labelOf(o.getDirection()));
        vo.setInboundType(o.getInboundType());
        vo.setInboundTypeText(typeTextOf(o.getDirection(), o.getInboundType()));
        vo.setWarehouseId(o.getWarehouseId());
        if (warehouse != null) {
            vo.setWarehouseCode(warehouse.getWarehouseCode());
            vo.setWarehouseName(warehouse.getWarehouseName());
        }
        applyShelfSummary(vo, o, shelves, items);
        vo.setSupplier(o.getSupplier());
        vo.setSupplierId(o.getSupplierId());
        vo.setStatus(o.getStatus());
        vo.setStatusText(InboundStatus.labelOf(o.getStatus(), o.getDirection()));
        vo.setTotalQuantity(o.getTotalQuantity());
        vo.setTotalAmount(o.getTotalAmount());
        vo.setInboundTime(o.getInboundTime());
        vo.setOperator(o.getOperator());
        vo.setTransferId(o.getTransferId());
        vo.setRemark(o.getRemark());
        vo.setCreateTime(o.getCreateTime());
        vo.setUpdateTime(o.getUpdateTime());

        int count = items == null ? 0 : items.size();
        vo.setItemCount(count);
        // 列表里一眼看出这批货是什么，不用点进详情
        if (count > 0) {
            String first = items.get(0).getProductName();
            vo.setProductSummary(count == 1 ? first : first + " 等 " + count + " 款");
        }
        if (withItems) {
            vo.setItems(items == null ? List.of()
                    : items.stream().map(i -> toItemVO(i, shelves)).toList());
        }
        return vo;
    }

    /**
     * 货架汇总：明细里出现过的不同货架数。
     * <p>
     * 单货架 → 直接给 id + 编号；多货架 → id 留空、编号写成「XX 等 N 个货架」，
     * 前端列表 / 详情直接展示文案即可，不用自己再聚合一次。
     */
    private static void applyShelfSummary(InboundOrderVO vo, InboundOrder o,
                                          Map<Long, Shelf> shelves, List<InboundItem> items) {
        Set<Long> shelfIds = new LinkedHashSet<>();
        if (items != null) {
            items.stream().map(InboundItem::getShelfId).filter(Objects::nonNull).forEach(shelfIds::add);
        }
        // 明细没带（历史数据 / 转储生成的老记录）才回退主表
        if (shelfIds.isEmpty() && o.getShelfId() != null) {
            shelfIds.add(o.getShelfId());
        }
        vo.setShelfCount(shelfIds.size());
        if (shelfIds.size() == 1) {
            Long id = shelfIds.iterator().next();
            vo.setShelfId(id);
            vo.setShelfCode(shelfCodeOf(shelves, id));
        } else if (shelfIds.size() > 1) {
            String first = shelfCodeOf(shelves, shelfIds.iterator().next());
            vo.setShelfId(null);
            vo.setShelfCode(first == null ? null : first + " 等 " + shelfIds.size() + " 个货架");
        }
    }

    private static String shelfCodeOf(Map<Long, Shelf> shelves, Long shelfId) {
        if (shelfId == null || shelves == null) {
            return null;
        }
        Shelf shelf = shelves.get(shelfId);
        return shelf == null ? null : shelf.getShelfCode();
    }

    /** 类型文案按方向取：入库读 InboundType，出库读 OutboundType，两套码不重叠 */
    public static String typeTextOf(String direction, String type) {
        return StockDirection.isOut(direction) ? OutboundType.labelOf(type) : InboundType.labelOf(type);
    }

    public static InboundItemVO toItemVO(InboundItem item, Map<Long, Shelf> shelves) {
        InboundItemVO vo = new InboundItemVO();
        vo.setId(item.getId());
        vo.setProductId(item.getProductId());
        vo.setProductName(item.getProductName());
        vo.setProductCode(item.getProductCode());
        vo.setShelfId(item.getShelfId());
        vo.setShelfCode(shelfCodeOf(shelves, item.getShelfId()));
        vo.setQuantity(item.getQuantity());
        vo.setUnitPrice(item.getUnitPrice());
        vo.setAmount(item.getAmount());
        vo.setRemark(item.getRemark());
        vo.setSortNo(item.getSortNo());
        return vo;
    }
}
