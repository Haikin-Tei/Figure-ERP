package com.figureerp.module.stock.converter;

import com.figureerp.module.stock.entity.Shelf;
import com.figureerp.module.stock.entity.TransferItem;
import com.figureerp.module.stock.entity.TransferOrder;
import com.figureerp.module.stock.entity.Warehouse;
import com.figureerp.module.stock.vo.TransferItemVO;
import com.figureerp.module.stock.vo.TransferOrderVO;

import java.util.List;

/**
 * 转储单实体 → 出参。
 * <p>
 * 源 / 目标两侧的仓库与货架由调用方批量查好传进来；关联对象为 null
 * 说明主数据已被删，此时只留 id，前端展示「-」。
 */
public final class TransferConverter {

    private TransferConverter() {
    }

    /**
     * @param withItems 是否带上明细；列表传 false 只给汇总
     */
    public static TransferOrderVO toVO(TransferOrder o,
                                       Warehouse fromWarehouse, Shelf fromShelf,
                                       Warehouse toWarehouse, Shelf toShelf,
                                       List<TransferItem> items, boolean withItems) {
        TransferOrderVO vo = new TransferOrderVO();
        vo.setId(o.getId());
        vo.setTransferNo(o.getTransferNo());

        vo.setFromWarehouseId(o.getFromWarehouseId());
        if (fromWarehouse != null) {
            vo.setFromWarehouseCode(fromWarehouse.getWarehouseCode());
            vo.setFromWarehouseName(fromWarehouse.getWarehouseName());
        }
        vo.setFromShelfId(o.getFromShelfId());
        if (fromShelf != null) {
            vo.setFromShelfCode(fromShelf.getShelfCode());
        }

        vo.setToWarehouseId(o.getToWarehouseId());
        if (toWarehouse != null) {
            vo.setToWarehouseCode(toWarehouse.getWarehouseCode());
            vo.setToWarehouseName(toWarehouse.getWarehouseName());
        }
        vo.setToShelfId(o.getToShelfId());
        if (toShelf != null) {
            vo.setToShelfCode(toShelf.getShelfCode());
        }

        vo.setStatus(o.getStatus());
        vo.setStatusText(TransferStatus.labelOf(o.getStatus()));
        vo.setTotalQuantity(o.getTotalQuantity());
        vo.setTotalCost(o.getTotalCost());
        vo.setTransferTime(o.getTransferTime());
        vo.setOperator(o.getOperator());
        vo.setRemark(o.getRemark());
        vo.setApproveUserId(o.getApproveUserId());
        vo.setApproveUserName(o.getApproveUserName());
        vo.setApproveTime(o.getApproveTime());
        vo.setApproveRemark(o.getApproveRemark());
        vo.setCompleteUserId(o.getCompleteUserId());
        vo.setCompleteUserName(o.getCompleteUserName());
        vo.setCompleteTime(o.getCompleteTime());
        vo.setCreateTime(o.getCreateTime());
        vo.setUpdateTime(o.getUpdateTime());

        int count = items == null ? 0 : items.size();
        vo.setItemCount(count);
        if (count > 0) {
            String first = items.get(0).getProductName();
            vo.setProductSummary(count == 1 ? first : first + " 等 " + count + " 款");
        }
        if (withItems) {
            vo.setItems(items == null ? List.of() : items.stream().map(TransferConverter::toItemVO).toList());
        }
        return vo;
    }

    public static TransferItemVO toItemVO(TransferItem item) {
        TransferItemVO vo = new TransferItemVO();
        vo.setId(item.getId());
        vo.setProductId(item.getProductId());
        vo.setProductName(item.getProductName());
        vo.setProductCode(item.getProductCode());
        vo.setQuantity(item.getQuantity());
        vo.setUnitCost(item.getUnitCost());
        vo.setAmount(item.getAmount());
        vo.setRemark(item.getRemark());
        vo.setSortNo(item.getSortNo());
        return vo;
    }
}
